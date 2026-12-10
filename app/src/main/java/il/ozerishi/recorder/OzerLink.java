package il.ozerishi.recorder;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

/**
 * הכיוון ההפוך של ה-Link: המקליט שואל את "עוזר אישי" (il.ozerishi) על שירותים שהוא מציע.
 * docs/ecosystem.md בעוזר, 2.3 שלב ב': Provider בשם il.ozerishi.link עם transcribe(path) - עוד לא קיים.
 *
 * ממתין (pending): החוזה של התמלול בעוזר עוד לא נקבע. לכן canTranscribe מחזיר false תמיד, וכפתור "תמלל"
 * לא מוצג. כשהעוזר יפרסם את החוזה - לממש כאן לפי ה-info שלו (2.1: api, version), בלי לנחש שמות.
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

    /** האם העוזר מציע תמלול. ממתין לחוזה בעוזר - כרגע תמיד false (ראו למעלה). */
    static boolean canTranscribe(Context c) {
        Bundle info = info(c);
        if (info == null) return false;
        // TODO: לפי החוזה שהעוזר יפרסם ל-transcribe (ecosystem 2.3 שלב ב')
        return false;
    }
}
