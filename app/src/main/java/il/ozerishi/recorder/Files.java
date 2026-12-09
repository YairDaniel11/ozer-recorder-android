package il.ozerishi.recorder;

import android.content.Context;
import android.os.Environment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * תיקיות וקבצים: תיקיית העבודה Ozer (משותפת עם "עוזר אישי"), לוג, וקריאה/כתיבה של טקסט.
 * מועתק מ-ozer-ishi-android (commit 9f4977b), בלי חיפוש קובצי ZIM.
 */
final class Files {
    private Files() {}

    /** תיקיית העבודה: /sdcard/Ozer אם אפשר לכתוב אליה, אחרת התיקייה הפרטית של האפליקציה (אנדרואיד חדש). */
    static File dataDir(Context c) {
        File d = new File(Environment.getExternalStorageDirectory(), "Ozer");
        if ((d.isDirectory() || d.mkdirs()) && d.canWrite()) return d;
        File ext = c.getExternalFilesDir(null);
        return ext != null ? ext : c.getFilesDir();
    }

    static String readUtf8(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            return readUtf8(in);
        } finally {
            in.close();
        }
    }

    static String readUtf8(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        String s = out.toString("UTF-8");
        if (s.length() > 0 && s.charAt(0) == '﻿') s = s.substring(1);
        return s;
    }

    static void writeUtf8(File f, String s, boolean append) throws IOException {
        FileOutputStream out = new FileOutputStream(f, append);
        try {
            out.write(s.getBytes("UTF-8"));
        } finally {
            out.close();
        }
    }

    /** כתיבה דרך קובץ זמני, כך שקובץ קודם לא נהרס באמצע. */
    static void writeAtomic(File f, String s) throws IOException {
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        writeUtf8(tmp, s, false);
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) {
                tmp.delete();
                throw new IOException("לא הצלחתי לשמור את " + f.getAbsolutePath());
            }
        }
    }

    // ---------- לוג ----------

    private static File logFile;

    /** לוג פרטי (בתיקיית האפליקציה): Ozer/log.txt שייך לעוזר. */
    static synchronized void initLog(Context c) {
        if (logFile != null) return;
        File dir = c.getExternalFilesDir(null);
        logFile = new File(dir != null ? dir : c.getFilesDir(), "log.txt");
        if (logFile.length() > 256 * 1024) {
            try {
                String s = readUtf8(logFile);
                writeUtf8(logFile, s.substring(s.length() - 64 * 1024), false);
            } catch (Throwable ignored) {
            }
        }
    }

    static synchronized void log(String s) {
        android.util.Log.i("OzerRecorder", s);
        if (logFile == null) return;
        try {
            String line = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT).format(new java.util.Date())
                    + " " + s + "\n";
            writeUtf8(logFile, line, true);
        } catch (Throwable ignored) {
        }
    }

    static synchronized File logFile() {
        return logFile;
    }
}
