package il.ozerishi.recorder;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** שמות קבצים, זמנים, גדלים ותאריכים (עברי + לועזי). פונקציות טהורות - נבדקות ב-FmtTest. */
final class Fmt {
    private Fmt() {}

    /** קידומת ברירת המחדל - כמו ב-Capture של העוזר, כך שהשמות אחידים בתיקייה המשותפת. */
    static final String PREFIX = "הקלטה";

    /** "20261209_101500" */
    static String stamp(long ms) {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date(ms));
    }

    /** שם קובץ בלי סיומת: "הקלטה_20261209_101500", או "פגישה_20261209_101500" כשניתן שם. */
    static String baseName(String name, long ms) {
        String n = cleanName(name);
        return (n.length() == 0 ? PREFIX : n) + "_" + stamp(ms);
    }

    /** מנקה שם שהמשתמש נתן: בלי תווים אסורים בשם קובץ, בלי נקודה בהתחלה, עד 60 תווים. */
    static String cleanName(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 || "/\\:*?\"<>|".indexOf(c) >= 0 || c == 0x7f) sb.append(' ');
            else sb.append(c);
        }
        String out = sb.toString().replaceAll("\\s+", " ").trim();
        while (out.startsWith(".")) out = out.substring(1).trim();
        while (out.endsWith(".")) out = out.substring(0, out.length() - 1).trim();
        if (out.length() > 60) out = out.substring(0, 60).trim();
        return out;
    }

    /** "report.m4a" -> "m4a" (אותיות קטנות), בלי סיומת -> "". */
    static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i <= 0 || i == name.length() - 1 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    /** "report.m4a" -> "report" */
    static String title(String name) {
        int i = name.lastIndexOf('.');
        return i <= 0 ? name : name.substring(0, i);
    }

    /** קטע של הקלטה עם השהיות מתחת לאנדרואיד 7: ".<שם>.seg<מספר>" (Store.segment). */
    static final java.util.regex.Pattern SEGMENT = java.util.regex.Pattern.compile("^\\.(.+)\\.seg(\\d+)$");

    static final String[] AUDIO_EXT = {"m4a", "wav", "amr", "3gpp", "3gp", "aac", "mp3", "ogg", "awb"};

    static boolean isAudio(String name) {
        if (name.startsWith(".")) return false;
        String e = ext(name);
        for (String a : AUDIO_EXT) if (a.equals(e)) return true;
        return false;
    }

    static String mime(String name) {
        String e = ext(name);
        if (e.equals("m4a") || e.equals("aac")) return "audio/mp4";
        if (e.equals("wav")) return "audio/wav";
        if (e.equals("amr")) return "audio/amr";
        if (e.equals("awb")) return "audio/amr-wb";
        if (e.equals("3gpp") || e.equals("3gp")) return "audio/3gpp";
        if (e.equals("mp3")) return "audio/mpeg";
        if (e.equals("ogg")) return "audio/ogg";
        return "audio/*";
    }

    /** "03:07", "1:02:03" */
    static String clock(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000, h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        if (h > 0) return String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec);
        return String.format(Locale.ROOT, "%02d:%02d", m, sec);
    }

    /** "3 דקות ו-12 שניות" (להודעות ולהקראה בעוזר). */
    static String spoken(long sec) {
        if (sec < 60) return sec == 1 ? "שנייה" : sec + " שניות";
        long h = sec / 3600, m = (sec / 60) % 60, s = sec % 60;
        StringBuilder sb = new StringBuilder();
        if (h > 0) sb.append(h == 1 ? "שעה" : h == 2 ? "שעתיים" : h + " שעות");
        if (m > 0) {
            if (sb.length() > 0) sb.append(" ו-");
            sb.append(m == 1 ? "דקה" : m + " דקות");
        }
        if (s > 0 && h == 0) sb.append(" ו-").append(s == 1 ? "שנייה" : s + " שניות");
        return sb.toString();
    }

    /** "850KB", "12.4MB", "1.2GB" */
    static String size(long b) {
        if (b < 1024 * 1024) return Math.max(1, (b + 1023) / 1024) + "KB";
        if (b < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1fMB", b / (1024.0 * 1024));
        return String.format(Locale.ROOT, "%.1fGB", b / (1024.0 * 1024 * 1024));
    }

    private static final String[] DAYS = {"א'", "ב'", "ג'", "ד'", "ה'", "ו'", "שבת"};

    /** "יום ד', כ"ח בכסלו תשפ"ז · 09.12.2026 10:15" */
    static String date(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        int dow = c.get(Calendar.DAY_OF_WEEK) - 1;
        String day = dow == 6 ? "שבת" : "יום " + DAYS[dow];
        return day + ", " + HebDate.of(c) + " · "
                + new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.ROOT).format(new Date(ms));
    }

    /** תאריך קצר לרשימה: "היום 10:15", "אתמול 18:35", "יום ה' 10.12 18:35", ובשנה אחרת "10.12.2025 18:35". */
    static String shortDate(long ms, long now) {
        Calendar c = Calendar.getInstance(), n = Calendar.getInstance();
        c.setTimeInMillis(ms);
        n.setTimeInMillis(now);
        String time = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(ms));
        if (sameDay(c, n)) return "היום " + time;
        Calendar y = (Calendar) n.clone();
        y.add(Calendar.DAY_OF_MONTH, -1);
        if (sameDay(c, y)) return "אתמול " + time;
        if (c.get(Calendar.YEAR) != n.get(Calendar.YEAR))
            return new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.ROOT).format(new Date(ms));
        int dow = c.get(Calendar.DAY_OF_WEEK) - 1;
        String day = dow == 6 ? "שבת" : "יום " + DAYS[dow];
        return day + " " + new SimpleDateFormat("dd.MM", Locale.ROOT).format(new Date(ms)) + " " + time;
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    /** זמן שנשאר בערך לפי מקום פנוי וקצב בבתים לשנייה: "כ-12 שעות", "כ-40 דקות". */
    static String remaining(long freeBytes, long bytesPerSec) {
        if (bytesPerSec <= 0) return "";
        long sec = freeBytes / bytesPerSec;
        if (sec >= 2 * 3600) return "כ-" + (sec / 3600) + " שעות";
        if (sec >= 3600) return "כשעה";
        return "כ-" + Math.max(0, sec / 60) + " דקות";
    }
}
