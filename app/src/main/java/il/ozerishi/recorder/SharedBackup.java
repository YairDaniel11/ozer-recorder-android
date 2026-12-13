package il.ozerishi.recorder;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * עותק ציבורי של קובץ הגיבוי, שנשאר גם אחרי הסרת האפליקציה, ושחזור מקובץ שהמשתמש בוחר.
 *
 * עד אנדרואיד 9 (ובאנדרואיד 10 עם requestLegacyExternalStorage) Files.dataDir היא /sdcard/Ozer, והגיבוי
 * כבר שם. מאנדרואיד 10, בלי הרשאת "כל הקבצים", dataDir נופלת לתיקייה הפרטית של האפליקציה, שנמחקת עם
 * ההסרה. אז כותבים עותק נוסף ל-Documents/Ozer דרך MediaStore: לא דורש שום הרשאה, ונשאר אחרי הסרה.
 *
 * המגבלה: אחרי התקנה מחדש האפליקציה כבר לא "הבעלים" של הקובץ, ואנדרואיד לא נותן לקרוא אותו ישירות.
 * לכן השחזור משם הוא דרך בוחר הקבצים של המערכת (pickIntent / readPicked) - המשתמש בוחר את הקובץ פעם אחת.
 * אחרי התקנה מחדש, הגיבוי הבא ייצור עותק חדש לצד הישן ("clock-backup (1).json"), כי הישן כבר לא שלנו.
 * מקור: ozer-common.
 */
final class SharedBackup {
    private SharedBackup() { }

    /** התיקייה היחסית ב-MediaStore. */
    static final String REL = "Documents/Ozer/";
    /** גבול לגודל קובץ שחזור שנבחר (גיבוי אמיתי קטן בהרבה). */
    static final int MAX_BYTES = 20 * 1024 * 1024;

    /** האם הגיבוי כבר בתיקייה המשותפת /sdcard/Ozer (ואז אין צורך בעותק). */
    static boolean inSharedDir(Context c) {
        File shared = new File(Environment.getExternalStorageDirectory(), "Ozer");
        return Files.dataDir(c).getAbsolutePath().equals(shared.getAbsolutePath());
    }

    /**
     * כותב עותק של הגיבוי ל-Documents/Ozer/name (אנדרואיד 10+, כשהגיבוי עצמו בתיקייה הפרטית).
     * מחזיר תיאור המיקום להצגה, או null אם לא נכתב עותק. לא זורק: כשל נרשם בלוג בלבד.
     */
    static String saveCopy(Context c, String name, String text) {
        if (Build.VERSION.SDK_INT < 29 || inSharedDir(c)) return null;
        try {
            ContentResolver cr = c.getContentResolver();
            Uri base = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            Uri u = find(cr, base, name);
            if (u == null) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, REL);
                u = cr.insert(base, v);
                if (u == null) throw new IOException("MediaStore לא יצר קובץ");
            }
            OutputStream out = cr.openOutputStream(u, "wt");
            if (out == null) throw new IOException("אין גישה לקובץ");
            try {
                out.write(text.getBytes("UTF-8"));
            } finally {
                out.close();
            }
            return REL + name;
        } catch (Throwable t) {
            Files.log("עותק גיבוי ב-" + REL + ": " + t);
            return null;
        }
    }

    /** הקובץ שלנו בתיקייה (MediaStore מחזיר רק קבצים שהאפליקציה הזו יצרה). */
    private static Uri find(ContentResolver cr, Uri base, String name) {
        Cursor cur = null;
        try {
            cur = cr.query(base, new String[]{MediaStore.MediaColumns._ID},
                    MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                    new String[]{REL, name}, null);
            if (cur != null && cur.moveToFirst()) return android.content.ContentUris.withAppendedId(base, cur.getLong(0));
        } catch (Throwable t) {
            Files.log("חיפוש עותק גיבוי: " + t);
        } finally {
            if (cur != null) cur.close();
        }
        return null;
    }

    /** בוחר קבצים של המערכת (אנדרואיד 4.4+) לשחזור מקובץ גיבוי כלשהו. null אם אין בוחר. */
    static Intent pickIntent() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
        if (Build.VERSION.SDK_INT >= 26) {
            // פתיחה ישר ב-Documents/Ozer (אם הבוחר תומך; אחרת מתעלמים)
            i.putExtra("android.provider.extra.INITIAL_URI",
                    Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADocuments%2FOzer"));
        }
        return i;
    }

    /** פותח את הבוחר. מחזיר false אם אין במכשיר אפליקציה שמטפלת בזה. */
    static boolean pick(Activity a, int requestCode) {
        try {
            a.startActivityForResult(pickIntent(), requestCode);
            return true;
        } catch (Throwable t) {
            Files.log("בוחר קבצים: " + t);
            return false;
        }
    }

    /** קורא את הקובץ שנבחר כטקסט UTF-8. */
    static String readPicked(Context c, Uri u) throws IOException {
        InputStream in = c.getContentResolver().openInputStream(u);
        if (in == null) throw new IOException("לא הצלחתי לפתוח את הקובץ");
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("הקובץ גדול מדי לגיבוי");
            }
            String s = out.toString("UTF-8");
            if (s.length() > 0 && s.charAt(0) == '﻿') s = s.substring(1);
            return s;
        } finally {
            in.close();
        }
    }
}
