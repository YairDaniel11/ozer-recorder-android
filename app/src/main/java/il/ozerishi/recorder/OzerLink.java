package il.ozerishi.recorder;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

/**
 * הכיוון ההפוך של ה-Link: המקליט שואל את "עוזר אישי" (il.ozerishi) על שירותים שהוא מציע.
 * החוזה בעוזר: docs/ecosystem.md 2.3 שלב ב', ‏LinkProvider.java. פירוט: docs/link.md, "העוזר כשירות למקליט".
 * כל הקריאות חוסמות (binder) - לא מהתהליכון הראשי.
 */
final class OzerLink {
    private OzerLink() {}

    static final String PACKAGE = "il.ozerishi";
    static final Uri URI = Uri.parse("content://il.ozerishi.link");

    static boolean installed(Context c) {
        try {
            c.getPackageManager().getPackageInfo(PACKAGE, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** תשובת info של העוזר (api, version...), או null אם אין Provider / אין הרשאה / העוזר ישן. לא מהתהליכון הראשי. */
    static Bundle info(Context c) {
        if (!installed(c)) return null;
        try {
            Bundle b = c.getContentResolver().call(URI, "info", null, null);
            return b != null && b.getBoolean("ok", false) ? b : null;
        } catch (Throwable t) {
            return null; // אין Provider (עוזר בלי Link), SecurityException (מפתח שונה)
        }
    }

    /** האם העוזר מציע תמלול: info.transcribe=true (עוזר ישן בלי תמלול - false). */
    static boolean canTranscribe(Context c) {
        Bundle info = info(c);
        return info != null && info.getBoolean("transcribe", false);
    }

    /** שליחה לתמלול: ok, queued (כמה לפניו בתור), out (נתיב ה-txt). בכישלון ok=false ו-error בעברית. אף פעם null. */
    static Bundle transcribe(Context c, String path) {
        return call(c, "transcribe", path);
    }

    /** בדיקה בלי broadcast: ok, ready (boolean), text (כשמוכן), out. */
    static Bundle transcript(Context c, String path) {
        return call(c, "transcript", path);
    }

    private static Bundle call(Context c, String method, String path) {
        Bundle fail = new Bundle();
        fail.putBoolean("ok", false);
        try {
            Bundle extras = new Bundle();
            extras.putString("path", path);
            Bundle b = c.getContentResolver().call(URI, method, null, extras);
            if (b != null) return b;
            fail.putString("error", "העוזר לא ענה.");
        } catch (SecurityException e) {
            fail.putString("error", "אין הרשאה לדבר עם \"עוזר אישי\" (חתימה שונה).");
        } catch (Throwable t) {
            Files.log("OzerLink " + method + ": " + t);
            fail.putString("error", "אי אפשר להתחבר ל\"עוזר אישי\". כדאי לעדכן אותו.");
        }
        return fail;
    }

    /** broadcast שהעוזר שולח בסיום תמלול (receiverPermission=il.ozerishi.permission.LINK): path, out, ok, text, error. */
    static final String ACTION_TRANSCRIBED = "il.ozerishi.action.TRANSCRIBED";
    static final String PERMISSION = "il.ozerishi.permission.LINK";
}
