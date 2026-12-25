package il.ozerishi.recorder;

import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * השמות והשורות שברשימת ההקלטות.
 * <ul>
 * <li>הקלטת שיחה: הקובץ נקרא "איש הקשר. 21.10.26" או "0545678950. 22.03.24" (CallRec). ברשימה - שורה ראשונה
 * מודגשת: איש הקשר או המספר; מתחת, בקטן: התאריך. בהקלטות של החייגן (שאי אפשר לשנות את שמן) המספר נלקח משם הקובץ.</li>
 * <li>הקלטה מהמכשיר: שורה ראשונה - התאריך (עברי או לועזי לפי ההגדרות); מתחת - שם ההקלטה, ובלי שם - "הקלטה N".</li>
 * </ul>
 * החלקים הטהורים נבדקים ב-NamesTest.
 */
final class Names {
    private Names() {}

    /** "אבא. 21.10.26", "0545678950. 22.03.24 (2)" */
    static final Pattern CALL_NAME = Pattern.compile("^(.+)\\. (\\d{2})\\.(\\d{2})\\.(\\d{2})(?: \\((\\d+)\\))?$");
    /** שם שנוצר אוטומטית: "<שם>_20261209_101500" (Fmt.baseName). */
    static final Pattern STAMPED = Pattern.compile("^(.*)_(\\d{8})_(\\d{6})$");
    /** רצף שנראה כמו מספר טלפון: ספרות, אולי + בהתחלה ומקפים בין הספרות. */
    private static final Pattern DIGITS = Pattern.compile("\\+?\\d[\\d\\-]*\\d");

    /** "21.10.26" */
    static String shortDate(long ms) {
        return new SimpleDateFormat("dd.MM.yy", Locale.ROOT).format(new Date(ms));
    }

    /** שם קובץ (בלי סיומת) להקלטת שיחה: "אבא. 21.10.26"; בלי איש קשר ובלי מספר - "שיחה. 21.10.26". */
    static String callBase(String who, long ms) {
        String w = Fmt.cleanName(who);
        if (w.length() == 0) w = CallRec.PREFIX;
        return w + ". " + shortDate(ms);
    }

    /** מספר טלפון מתוך שם קובץ של חייגן ("0545678950_20261221093000", "Call@+972545678950"), או null. */
    static String number(String title) {
        if (title == null || STAMPED.matcher(title).matches()) return null;
        Matcher m = DIGITS.matcher(title);
        while (m.find()) {
            String raw = m.group();
            String d = raw.replaceAll("-", "");
            boolean plus = d.startsWith("+");
            String digits = plus ? d.substring(1) : d;
            if (digits.length() < 7 || digits.length() > 15) continue;
            // תאריך/שעה בשם הקובץ (20261221, 20261221093000) - לא מספר טלפון
            if (!plus && !digits.startsWith("0") && (digits.startsWith("19") || digits.startsWith("20")) && digits.length() >= 8) continue;
            return plus ? "+" + digits : digits;
        }
        return null;
    }

    /** [מי, תאריך] להקלטת שיחה. contact - שם איש הקשר למספר שנמצא בשם (או null). */
    static String[] callLines(String title, long ms, String contact) {
        Matcher m = CALL_NAME.matcher(title);
        if (m.matches()) {
            String who = m.group(1);
            if (contact != null && who.equals(number(who))) who = contact;
            return new String[]{who, m.group(2) + "." + m.group(3) + "." + m.group(4)};
        }
        String num = number(title);
        if (contact != null) return new String[]{contact, shortDate(ms)};
        if (num != null) return new String[]{num, shortDate(ms)};
        return new String[]{title, shortDate(ms)};
    }

    /** שם הקלטה מהמכשיר: שם שהמשתמש נתן ("פגישה"), או "הקלטה N" כשהשם אוטומטי. seq - מספר ההקלטה (הישנה = 1). */
    static String deviceName(String title, int seq) {
        Matcher m = STAMPED.matcher(title);
        if (!m.matches()) return title;
        String base = m.group(1).trim();
        if (base.length() == 0 || base.equals(Fmt.PREFIX)) return Fmt.PREFIX + " " + seq;
        return base;
    }

    /** תאריך ההקלטה לשורה הראשונה: עברי ("כ"ח בכסלו תשפ"ז · 10:15") או לועזי ("09.12.2026 · 10:15"). */
    static String deviceDate(long ms, boolean heb) {
        String time = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(ms));
        if (!heb) return new SimpleDateFormat("dd.MM.yyyy", Locale.ROOT).format(new Date(ms)) + " · " + time;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return HebDate.of(c) + " · " + time;
    }

    // ---------- אנשי קשר ----------

    static boolean canReadContacts(Context c) {
        return Build.VERSION.SDK_INT < 23
                || c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
    }

    /** שם איש הקשר למספר, או null (אין הרשאה / לא נמצא). */
    static String contact(Context c, String number, Map<String, String> cache) {
        if (number == null || !canReadContacts(c)) return null;
        if (cache.containsKey(number)) return cache.get(number);
        String name = null;
        Cursor cur = null;
        try {
            Uri u = Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
            cur = c.getContentResolver().query(u, new String[]{android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (cur != null && cur.moveToFirst()) name = cur.getString(0);
        } catch (Throwable t) {
            Files.log("איש קשר: " + t);
        } finally {
            if (cur != null) cur.close();
        }
        if (name != null && name.trim().length() == 0) name = null;
        cache.put(number, name);
        return name;
    }

    /** ממלא את שתי השורות לכל הקלטה ברשימה (ברקע - חיפוש אנשי קשר). */
    static void fill(Context c, List<Rec> own, List<Rec> calls, List<Rec> stock) {
        boolean heb = Prefs.listDateHeb(c);
        // מספר ההקלטה לפי הסדר: הישנה ביותר = 1 (הרשימה מהחדשה לישנה)
        int n = own.size();
        for (int i = 0; i < n; i++) {
            Rec r = own.get(i);
            r.line1 = deviceDate(r.date, heb);
            r.line2 = deviceName(r.title(), n - i);
        }
        for (Rec r : stock) {
            r.line1 = deviceDate(r.date, heb);
            r.line2 = r.title();
        }
        Map<String, String> cache = new HashMap<>();
        for (Rec r : calls) {
            String t = r.title();
            Matcher m = CALL_NAME.matcher(t);
            String num = number(m.matches() ? m.group(1) : t);
            String[] l = callLines(t, r.date, contact(c, num, cache));
            r.line1 = l[0];
            r.line2 = l[1];
        }
    }
}
