package il.ozerishi.recorder;

import android.net.Uri;

import java.io.File;

/** הקלטה אחת ברשימה: שלנו (Ozer/recordings או MediaStore באנדרואיד 10+) או של המקליט המקורי (קריאה בלבד). */
final class Rec {
    /** מזהה יציב: שם הקובץ; הקלטה של המקליט המקורי - "stock/" + שם הקובץ. */
    String id;
    /** שם הקובץ כולל סיומת. */
    String name;
    /** הקובץ, אם יש נתיב (null כשיש רק content://). */
    File file;
    /** content:// ב-MediaStore (אנדרואיד 10+), אחרת null. */
    Uri uri;
    long size;
    /** זמן ההקלטה/השינוי במילישניות. */
    long date;
    /** משך במילישניות, -1 = עוד לא ידוע. */
    long durationMs = -1;
    /** מהמקליט המקורי (/sdcard/recordings) - קריאה, השמעה, שיתוף וייבוא בלבד. */
    boolean stock;
    /** הקלטת שיחה של החייגן של הטלפון (גם stock = true: קריאה בלבד). */
    boolean dialer;
    /** הקלטת שיחה (שלנו או של החייגן) - מוצגת ברשימת השיחות. */
    boolean call;
    /** שתי השורות ברשימה (Names.fill): שורה ראשונה מודגשת, ושנייה קטנה. null - שם ותאריך קצר. */
    String line1, line2;

    String title() {
        return Fmt.title(name);
    }

    String ext() {
        return Fmt.ext(name);
    }

    String mime() {
        return Fmt.mime(name);
    }

    /** נתיב לתצוגה ולחוזה ה-Link (ריק אם אין). */
    String path() {
        return file != null ? file.getAbsolutePath() : "";
    }
}
