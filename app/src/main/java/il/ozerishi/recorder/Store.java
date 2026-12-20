package il.ozerishi.recorder;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;

/**
 * איפה ההקלטות נשמרות ואיך מנהלים אותן.
 * <ul>
 * <li>עד אנדרואיד 9: קבצים ב-Ozer/recordings (התיקייה של "עוזר אישי" - "ההקלטות שלי" שם רואה אותן בלי קוד נוסף),
 *     ונרשמות ב-MediaStore דרך הסורק.</li>
 * <li>אנדרואיד 10 ומעלה (scoped storage): MediaStore בלבד, בתיקייה Recordings/Ozer (אנדרואיד 12+) או Music/Ozer.
 *     העוזר רואה אותן דרך ה-Link (list).</li>
 * <li>המקליט המקורי (com.android.soundrecorder): /sdcard/recordings, AMR 8kHz בשם yyyy-MM-dd-HH-mm-ss.amr - קריאה בלבד.</li>
 * </ul>
 */
final class Store {
    private Store() {}

    private static final Handler main = new Handler(Looper.getMainLooper());

    /** אנדרואיד 10+: כתיבה דרך MediaStore. */
    static boolean scoped() {
        return Build.VERSION.SDK_INT >= 29;
    }

    /** התיקייה לשמירת הקלטות חדשות (עד אנדרואיד 9): לפי הבחירה בהגדרות, אחרת הזיכרון הפנימי (משותף עם העוזר). */
    static File dir(Context c) {
        String root = Prefs.saveRoot(c);
        if (root.length() > 0 && !scoped()) {
            File d = dirOn(c, new File(root));
            if (d != null) return d;
        }
        return defaultDir(c);
    }

    private static File defaultDir(Context c) {
        File d = new File(Files.dataDir(c), "recordings");
        d.mkdirs();
        return d;
    }

    /**
     * תיקיית ההקלטות באחסון נתון: Ozer/recordings אם אפשר לכתוב שם, אחרת התיקייה הפרטית של האפליקציה בכרטיס
     * (אנדרואיד 4.4 ומעלה מרשה רק אותה בכרטיס זיכרון). null אם אין כתיבה בכלל.
     */
    static File dirOn(Context c, File root) {
        File primary = Environment.getExternalStorageDirectory();
        if (root.equals(primary)) return defaultDir(c);
        if (!root.isDirectory()) return null;
        File d = new File(new File(root, "Ozer"), "recordings");
        if ((d.isDirectory() || d.mkdirs()) && d.canWrite()) return d;
        try {
            File[] ext = c.getExternalFilesDirs(null);
            if (ext != null) {
                for (File e : ext) {
                    if (e == null || !e.getAbsolutePath().startsWith(root.getAbsolutePath() + "/")) continue;
                    File r = new File(e, "recordings");
                    if ((r.isDirectory() || r.mkdirs()) && r.canWrite()) return r;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** אחסונים שאפשר לשמור בהם (עד אנדרואיד 9): הפנימי ראשון, אחריו כרטיסי זיכרון שאפשר לכתוב בהם. */
    static List<File> volumes(Context c) {
        List<File> out = new ArrayList<>();
        for (File r : roots(c)) if (dirOn(c, r) != null) out.add(r);
        return out;
    }

    static String volumeName(Context c, File root, int index) {
        return root.equals(Environment.getExternalStorageDirectory()) ? "זיכרון פנימי" : "כרטיס זיכרון" + (index > 1 ? " " + index : "");
    }

    /** כל התיקיות שבהן יש הקלטות שלנו (הנוכחית וגם של אחסונים אחרים, כדי שהרשימה תהיה שלמה אחרי החלפת מקום). */
    private static List<File> allDirs(Context c) {
        List<File> out = new ArrayList<>();
        out.add(dir(c));
        for (File r : roots(c)) {
            File d = dirOn(c, r);
            if (d != null && !out.contains(d)) out.add(d);
        }
        return out;
    }

    /** התיקייה היחסית ב-MediaStore (אנדרואיד 10+). Recordings קיים כתיקיית שמע רק מאנדרואיד 12. */
    static String relPath() {
        return Build.VERSION.SDK_INT >= 31 ? "Recordings/Ozer/" : "Music/Ozer/";
    }

    /** תיאור המיקום למסכים. */
    static String where(Context c) {
        return scoped() ? relPath() : dir(c).getAbsolutePath();
    }

    static long freeBytes(Context c) {
        try {
            File d = scoped() ? Environment.getExternalStorageDirectory() : dir(c);
            return d.getUsableSpace();
        } catch (Throwable t) {
            return Long.MAX_VALUE;
        }
    }

    // ---------- יצירת קובץ להקלטה ----------

    /** יעד הקלטה: קובץ (עד אנדרואיד 9) או רשומה ממתינה ב-MediaStore עם fd לכתיבה. */
    static final class Target {
        String name;
        File file;
        Uri uri;
        ParcelFileDescriptor pfd;
    }

    /** יוצר יעד חדש בשם ייחודי. base = שם בלי סיומת. */
    static Target create(Context c, String base, String ext) throws IOException {
        Target t = new Target();
        if (!scoped()) {
            File d = dir(c);
            File f = new File(d, base + "." + ext);
            for (int i = 2; f.exists(); i++) f = new File(d, base + " (" + i + ")." + ext);
            t.file = f;
            t.name = f.getName();
            return t;
        }
        ContentResolver cr = c.getContentResolver();
        String name = base + "." + ext;
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, ext.equals("wav") ? "audio/x-wav" : Fmt.mime(name));
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, relPath());
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri u = cr.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
        if (u == null) throw new IOException("MediaStore לא יצר קובץ");
        t.uri = u;
        t.name = name;
        try {
            t.pfd = cr.openFileDescriptor(u, "rw");
        } catch (Throwable e) {
            cr.delete(u, null, null);
            throw new IOException("לא נפתח קובץ לכתיבה: " + e);
        }
        if (t.pfd == null) {
            cr.delete(u, null, null);
            throw new IOException("לא נפתח קובץ לכתיבה");
        }
        String shown = queryName(c, u);
        if (shown != null) t.name = shown;
        return t;
    }

    /** סוגר את היעד: keep = שמירה (וחשיפה לאפליקציות אחרות), אחרת מחיקה. מחזיר את ההקלטה, או null. */
    static Rec finish(Context c, Target t, boolean keep, long durationMs) {
        if (t.pfd != null) {
            try {
                t.pfd.close();
            } catch (Throwable ignored) {
            }
            t.pfd = null;
        }
        if (t.uri != null) {
            ContentResolver cr = c.getContentResolver();
            try {
                if (!keep) {
                    cr.delete(t.uri, null, null);
                    return null;
                }
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(t.uri, v, null, null);
            } catch (Throwable e) {
                Files.log("סיום רשומה ב-MediaStore: " + e);
                if (!keep) return null;
            }
            Rec r = new Rec();
            r.uri = t.uri;
            r.name = t.name;
            r.id = t.name;
            r.date = System.currentTimeMillis();
            r.durationMs = durationMs;
            r.size = querySize(c, t.uri);
            String path = queryPath(c, t.uri);
            if (path != null) r.file = new File(path);
            return r;
        }
        if (!keep) {
            t.file.delete();
            return null;
        }
        scan(c, t.file);
        return fromFile(t.file, false);
    }

    static void scan(Context c, File f) {
        try {
            MediaScannerConnection.scanFile(c.getApplicationContext(), new String[]{f.getAbsolutePath()}, new String[]{Fmt.mime(f.getName())}, null);
        } catch (Throwable ignored) {
        }
    }

    // ---------- רשימות ----------

    static Rec fromFile(File f, boolean stock) {
        Rec r = new Rec();
        r.file = f;
        r.name = f.getName();
        r.id = stock ? "stock/" + f.getName() : f.getName();
        r.size = f.length();
        r.date = f.lastModified();
        r.stock = stock;
        return r;
    }

    static final Comparator<Rec> NEWEST = new Comparator<Rec>() {
        @Override public int compare(Rec a, Rec b) { return Long.compare(b.date, a.date); }
    };

    /** ההקלטות שלנו, מהחדשה לישנה. */
    static List<Rec> own(Context c) {
        List<Rec> out = new ArrayList<>();
        if (scoped()) {
            out.addAll(queryOwn(c));
        } else {
            recoverSegments(c);
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (File d : allDirs(c)) {
                File[] all = d.listFiles();
                if (all == null) continue;
                for (File f : all) if (f.isFile() && Fmt.isAudio(f.getName()) && seen.add(f.getName())) out.add(fromFile(f, false));
            }
        }
        for (Rec r : out) if (r.durationMs < 0) r.durationMs = Meta.duration(c, r.id);
        Collections.sort(out, NEWEST);
        return out;
    }

    /** ההקלטות של המקליט המקורי: <אחסון>/recordings בזיכרון ובכרטיס. בלי .tmp (הקלטה שעדיין רצה שם). */
    static List<Rec> stock(Context c) {
        List<Rec> out = new ArrayList<>();
        for (File root : roots(c)) {
            File[] all = new File(root, "recordings").listFiles();
            if (all == null) continue;
            for (File f : all) {
                if (f.isFile() && Fmt.isAudio(f.getName()) && f.length() > 0) {
                    Rec r = fromFile(f, true);
                    r.durationMs = Meta.duration(c, r.id);
                    out.add(r);
                }
            }
        }
        Collections.sort(out, NEWEST);
        return out;
    }

    static List<File> roots(Context c) {
        List<File> out = new ArrayList<>();
        File root = Environment.getExternalStorageDirectory();
        out.add(root);
        try {
            File[] ext = c.getExternalFilesDirs(null);
            if (ext != null) {
                for (File e : ext) {
                    if (e == null) continue;
                    String p = e.getAbsolutePath();
                    int i = p.indexOf("/Android/");
                    if (i <= 0) continue;
                    File r = new File(p.substring(0, i));
                    if (!r.equals(root) && !out.contains(r)) out.add(r);
                }
            }
        } catch (Throwable ignored) {
        }
        for (String p : new String[]{"/storage/sdcard1", "/storage/extSdCard", "/mnt/extSdCard", "/mnt/sdcard2"}) {
            File f = new File(p);
            if (f.isDirectory() && f.canRead() && !out.contains(f)) out.add(f);
        }
        return out;
    }

    /** הקלטה לפי מזהה (גם של המקליט המקורי), או null. */
    static Rec find(Context c, String id) {
        if (id == null) return null;
        for (Rec r : id.startsWith("stock/") ? stock(c) : own(c)) if (r.id.equals(id)) return r;
        // הקלטות שיחה (שלנו בתת-התיקייה calls, ושל החייגן)
        for (Rec r : CallRec.all(c)) if (r.id.equals(id)) return r;
        return null;
    }

    private static List<Rec> queryOwn(Context c) {
        List<Rec> out = new ArrayList<>();
        Uri base = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.Audio.Media.DURATION, MediaStore.MediaColumns.DATA};
        Cursor q = null;
        try {
            q = c.getContentResolver().query(base, proj, MediaStore.MediaColumns.RELATIVE_PATH + "=?", new String[]{relPath()}, null);
            while (q != null && q.moveToNext()) {
                Rec r = new Rec();
                r.uri = android.content.ContentUris.withAppendedId(base, q.getLong(0));
                r.name = q.getString(1);
                if (r.name == null) continue;
                r.id = r.name;
                r.size = q.getLong(2);
                r.date = q.getLong(3) * 1000;
                long d = q.getLong(4);
                r.durationMs = d > 0 ? d : -1;
                String p = q.getString(5);
                if (p != null) r.file = new File(p);
                out.add(r);
            }
        } catch (Throwable t) {
            Files.log("רשימת MediaStore: " + t);
        } finally {
            if (q != null) q.close();
        }
        return out;
    }

    private static String queryString(Context c, Uri u, String col) {
        Cursor q = null;
        try {
            q = c.getContentResolver().query(u, new String[]{col}, null, null, null);
            if (q != null && q.moveToFirst()) return q.getString(0);
        } catch (Throwable ignored) {
        } finally {
            if (q != null) q.close();
        }
        return null;
    }

    private static String queryName(Context c, Uri u) {
        return queryString(c, u, MediaStore.MediaColumns.DISPLAY_NAME);
    }

    private static String queryPath(Context c, Uri u) {
        return queryString(c, u, MediaStore.MediaColumns.DATA);
    }

    private static long querySize(Context c, Uri u) {
        String s = queryString(c, u, MediaStore.MediaColumns.SIZE);
        try {
            return s == null ? 0 : Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---------- פעולות ----------

    /** שינוי שם. מחזיר null בהצלחה או הודעת שגיאה. */
    static String rename(Context c, Rec r, String newTitle) {
        if (r.stock) return "אי אפשר לשנות שם להקלטה של המקליט המקורי. אפשר לייבא אותה קודם.";
        String t = Fmt.cleanName(newTitle);
        if (t.length() == 0) return "השם ריק.";
        String name = t + "." + r.ext();
        if (name.equals(r.name)) return null;
        if (r.uri != null) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            try {
                c.getContentResolver().update(r.uri, v, null, null);
            } catch (Throwable e) {
                Files.log("שינוי שם: " + e);
                return "שינוי השם נכשל.";
            }
            String shown = queryName(c, r.uri);
            Meta.rename(c, r.id, shown != null ? shown : name);
            return null;
        }
        File to = new File(r.file.getParentFile(), name);
        if (to.exists()) return "כבר יש הקלטה בשם הזה.";
        if (!r.file.renameTo(to)) return "שינוי השם נכשל.";
        forget(c, r.file);
        scan(c, to);
        Meta.rename(c, r.id, name);
        return null;
    }

    /** מחיקה. מחזיר null בהצלחה או הודעת שגיאה. */
    static String delete(Context c, Rec r) {
        if (r.stock) return "הקלטות של המקליט המקורי לא נמחקות מכאן.";
        if (r.uri != null) {
            try {
                c.getContentResolver().delete(r.uri, null, null);
            } catch (Throwable e) {
                Files.log("מחיקה: " + e);
                return "המחיקה נכשלה.";
            }
        } else {
            if (r.file.exists() && !r.file.delete()) return "המחיקה נכשלה.";
            forget(c, r.file);
        }
        Meta.remove(c, r.id);
        return null;
    }

    /** מוריד קובץ שנמחק/שונה שמו מ-MediaStore (עד אנדרואיד 9). */
    private static void forget(Context c, File f) {
        try {
            c.getContentResolver().delete(MediaStore.Files.getContentUri("external"),
                    MediaStore.MediaColumns.DATA + "=?", new String[]{f.getAbsolutePath()});
        } catch (Throwable ignored) {
        }
    }

    /** מעתיק הקלטה של המקליט המקורי להקלטות שלנו (באותו פורמט). מחזיר את ההקלטה החדשה. */
    static Rec importStock(Context c, Rec r) throws IOException {
        if (!r.stock || r.file == null) throw new IOException("זו לא הקלטה של המקליט המקורי");
        Target t = create(c, r.title(), r.ext());
        InputStream in = new FileInputStream(r.file);
        OutputStream out = t.pfd != null ? new FileOutputStream(t.pfd.getFileDescriptor()) : new FileOutputStream(t.file);
        boolean ok = false;
        try {
            byte[] b = new byte[64 * 1024];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            ok = true;
        } finally {
            try { in.close(); } catch (IOException ignored) { }
            try { out.close(); } catch (IOException ignored) { }
            if (!ok) finish(c, t, false, -1);
        }
        long dur = Meta.duration(c, r.id);
        Rec made = finish(c, t, true, dur);
        if (made == null) throw new IOException("השמירה נכשלה");
        if (t.file != null) t.file.setLastModified(r.date);
        Meta.put(c, made.id, dur, Meta.marks(c, r.id));
        return made;
    }

    interface OnUri {
        void uri(Uri u);
    }

    /** כתובת content:// לשיתוף (נקראת בתהליכון הראשי; null אם לא הצליח). */
    static void shareUri(Context c, Rec r, final OnUri cb) {
        if (r.uri != null) {
            cb.uri(r.uri);
            return;
        }
        try {
            MediaScannerConnection.scanFile(c.getApplicationContext(), new String[]{r.file.getAbsolutePath()}, new String[]{r.mime()},
                    new MediaScannerConnection.OnScanCompletedListener() {
                        @Override public void onScanCompleted(String path, final Uri uri) {
                            main.post(new Runnable() {
                                @Override public void run() { cb.uri(uri); }
                            });
                        }
                    });
        } catch (Throwable t) {
            cb.uri(null);
        }
    }

    // ---------- קטעים שנשארו (השהיה מתחת לאנדרואיד 7) ----------


    /** שם קובץ קטע: נסתר ובלי סיומת שמע, כדי שהעוזר ורשימות אחרות לא יציגו אותו. */
    static File segment(File finalFile, int n) {
        return new File(finalFile.getParentFile(), "." + Fmt.title(finalFile.getName()) + ".seg" + n);
    }

    /**
     * אחרי קריסה באמצע הקלטה עם השהיות: מחבר את הקטעים שנשארו להקלטה אחת (הקטע האחרון, שלא נסגר, בדרך כלל
     * לא קריא - מדלגים עליו). רק כשלא מקליטים עכשיו.
     */
    static void recoverSegments(Context c) {
        if (Engine.get().state() != Engine.IDLE) return;
        for (File d : allDirs(c)) recoverSegments(c, d);
    }

    private static void recoverSegments(Context c, File dir) {
        File[] all = dir.listFiles();
        if (all == null) return;
        Map<String, TreeMap<Integer, File>> groups = new TreeMap<>();
        for (File f : all) {
            Matcher m = Fmt.SEGMENT.matcher(f.getName());
            if (!m.matches()) continue;
            TreeMap<Integer, File> g = groups.get(m.group(1));
            if (g == null) groups.put(m.group(1), g = new TreeMap<>());
            g.put(Integer.parseInt(m.group(2)), f);
        }
        for (Map.Entry<String, TreeMap<Integer, File>> e : groups.entrySet()) {
            File out = new File(dir, e.getKey() + ".m4a");
            for (int i = 2; out.exists(); i++) out = new File(dir, e.getKey() + " (" + i + ").m4a");
            List<File> parts = new ArrayList<>(e.getValue().values());
            long us = Mp4Join.join(parts, out);
            if (us > 0) {
                scan(c, out);
                Meta.put(c, out.getName(), us / 1000, null);
                Files.log("שוחזרה הקלטה מקטעים: " + out.getName());
            }
            for (File p : parts) p.delete();
        }
    }
}
