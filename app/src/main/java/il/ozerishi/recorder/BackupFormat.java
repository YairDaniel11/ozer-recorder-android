package il.ozerishi.recorder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/**
 * כללים משותפים לקובצי הגיבוי של כל האפליקציות (שעון, לוח, פנקס, מקליט):
 * <ul>
 * <li>כותרת זהה: "app" (שם החבילה), "format" (גרסת המבנה), "version" (גרסת האפליקציה),
 *     "date" (yyyy-MM-dd HH:mm, לקריאה) ו-"time" (מילישניות).</li>
 * <li>קובץ אחר, או גיבוי שנוצר בגרסת מבנה חדשה יותר - נדחים עם הודעה בעברית, בלי לגעת בנתונים.</li>
 * <li>הגיבוי הקודם נשמר לצד הקובץ כ-"שם.prev.json". הוא לא נדרס בגיבוי עם פחות פריטים
 *     (כך מחיקה גורפת בטעות, ואחריה כמה גיבויים אוטומטיים, לא מוחקת את העותק הטוב).</li>
 * </ul>
 * טהור (בלי Context ובלי org.json), נבדק ב-BackupFormatTest. מקור: ozer-common.
 */
final class BackupFormat {
    private BackupFormat() { }

    static final String PREV_SUFFIX = ".prev.json";

    /** "clock-backup.json" -> "clock-backup.prev.json". */
    static String prevName(String file) {
        String base = file.endsWith(".json") ? file.substring(0, file.length() - 5) : file;
        return base + PREV_SUFFIX;
    }

    static String dateText(long t) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new Date(t));
    }

    /**
     * האם להעביר את הגיבוי הנוכחי ל-prev לפני שכותבים חדש. currentItems = פריטים בגיבוי הנוכחי (-1 = אין),
     * prevItems = בגיבוי הקודם (-1 = אין). לא מחליפים prev גדול יותר בגיבוי קטן ממנו.
     */
    static boolean rotate(int currentItems, int prevItems) {
        if (currentItems < 0) return false;
        return prevItems <= currentItems;
    }

    /**
     * בדיקת הכותרת. app/format = הערכים מהקובץ (null אם חסרים). appName = שם האפליקציה בעברית להודעות.
     * allowMissingApp = קובץ ישן בלי "app" (רק במקום שהיה כזה). זורק IllegalArgumentException עם הודעה בעברית.
     */
    static void check(Object app, Object format, String expectedApp, int maxFormat, String appName, boolean allowMissingApp) {
        if (app == null) {
            if (!allowMissingApp) throw new IllegalArgumentException("זה לא קובץ גיבוי של " + appName + ".");
        } else if (!expectedApp.equals(app)) {
            throw new IllegalArgumentException(app instanceof String && ((String) app).startsWith("il.ozerishi")
                    ? "זה קובץ גיבוי של אפליקציה אחרת, לא של " + appName + "."
                    : "זה לא קובץ גיבוי של " + appName + ".");
        }
        if (format instanceof Number && ((Number) format).doubleValue() > maxFormat) {
            throw new IllegalArgumentException("הגיבוי נוצר בגרסה חדשה יותר של " + appName
                    + ". כדאי לעדכן את האפליקציה ולנסות שוב.");
        }
    }

    /** זמן הגיבוי מהכותרת: "time", או השמות הישנים "saved" (לוח) ו-"exported" (פנקס). 0 אם אין. */
    static long time(Map<?, ?> root) {
        for (String k : new String[]{"time", "saved", "exported"}) {
            Object v = root.get(k);
            if (v instanceof Number) return ((Number) v).longValue();
        }
        return 0;
    }
}
