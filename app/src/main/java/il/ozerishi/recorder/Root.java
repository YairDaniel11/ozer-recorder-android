package il.ozerishi.recorder;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * root אופציונלי (ecosystem 0.2): השבתה והחזרה של המקליט המקורי, אחרי גיבוי ההגדרות שלו ל-Ozer/originals.
 * בלי root כל זה מוסתר. כל פעולה נרשמת ביומן Ozer/originals/log.txt. לא מהתהליכון הראשי.
 */
final class Root {
    private Root() {}

    static final String STOCK = "com.android.soundrecorder";
    private static final String[] SU = {"/system/xbin/su", "/system/bin/su", "/sbin/su", "/su/bin/su", "/system/sbin/su", "/vendor/bin/su"};

    /** יש קובץ su (בדיקה זולה, בלי לבקש הרשאה). */
    static boolean available() {
        for (String p : SU) if (new File(p).exists()) return true;
        return false;
    }

    /** המקליט המקורי מותקן. */
    static boolean stockInstalled(Context c) {
        try {
            c.getPackageManager().getApplicationInfo(STOCK, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** המקליט המקורי פעיל (לא מושבת). */
    static boolean stockEnabled(Context c) {
        try {
            PackageManager pm = c.getPackageManager();
            int s = pm.getApplicationEnabledSetting(STOCK);
            if (s == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                ApplicationInfo ai = pm.getApplicationInfo(STOCK, 0);
                return ai.enabled;
            }
            return s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        } catch (Throwable t) {
            return false;
        }
    }

    static File originals(Context c) {
        return new File(Files.dataDir(c), "originals");
    }

    /** השבתה: קודם גיבוי ההגדרות של המקליט המקורי, אחר כך pm disable-user. מחזיר הודעת שגיאה או null. */
    static String disableStock(Context c) {
        File dir = new File(originals(c), "soundrecorder-" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()));
        String r = su("mkdir -p '" + dir.getAbsolutePath() + "' && cp -r /data/data/" + STOCK + "/shared_prefs '"
                + dir.getAbsolutePath() + "/' 2>/dev/null; pm disable-user " + STOCK);
        log(c, "השבתה, גיבוי ל-" + dir.getAbsolutePath() + ": " + (r == null ? "הצליח" : r));
        return r;
    }

    static String enableStock(Context c) {
        String r = su("pm enable " + STOCK);
        log(c, "החזרה: " + (r == null ? "הצליח" : r));
        return r;
    }

    /** מריץ פקודה ב-su עם הגבלת זמן. null = הצליח, אחרת הודעה בעברית. */
    static String su(String cmd) {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec("su");
            OutputStream out = p.getOutputStream();
            out.write((cmd + "\nexit\n").getBytes("UTF-8"));
            out.flush();
            out.close();
            int code = waitFor(p, 20000);
            if (code == 0) return null;
            String err = read(p.getErrorStream());
            Files.log("su: " + code + " " + err);
            return code == -2 ? "הפקודה לא הסתיימה בזמן (אולי root לא אושר)." : "root סירב או שהפקודה נכשלה (" + code + ").";
        } catch (Throwable t) {
            Files.log("su: " + t);
            return "אין גישת root.";
        } finally {
            if (p != null) try { p.destroy(); } catch (Throwable ignored) { }
        }
    }

    /** Process.waitFor עם זמן קיים רק מ-API 26. -2 = נגמר הזמן. */
    private static int waitFor(Process p, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (true) {
            try {
                return p.exitValue();
            } catch (IllegalThreadStateException running) {
                if (System.currentTimeMillis() > end) return -2;
                TimeUnit.MILLISECONDS.sleep(100);
            }
        }
    }

    private static String read(InputStream in) {
        try {
            StringBuilder sb = new StringBuilder();
            byte[] b = new byte[1024];
            int n;
            while (in.available() > 0 && (n = in.read(b)) > 0 && sb.length() < 2000) sb.append(new String(b, 0, n, "UTF-8"));
            return sb.toString().trim();
        } catch (Throwable t) {
            return "";
        }
    }

    private static void log(Context c, String line) {
        try {
            File f = new File(originals(c), "log.txt");
            f.getParentFile().mkdirs();
            String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
            Files.writeUtf8(f, stamp + " " + line + "\n", true);
        } catch (Throwable t) {
            Files.log("originals log: " + t);
        }
    }
}
