package il.ozerishi.recorder;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * העדפות המשתמש. מפתח חדש כאן - להוסיף ל-Backup.KEYS או ל-Backup.EXCLUDED (BackupTest בודק).
 * המראה (palette/mode/size) באותם מפתחות כמו בעוזר, כך שגם Ui המועתק עובד כמו שהוא.
 */
final class Prefs {
    private Prefs() {}

    static final int MODE_SYSTEM = 0, MODE_LIGHT = 1, MODE_DARK = 2;
    static final String[] MODE_NAMES = {"לפי המערכת", "בהיר", "כהה"};
    static final String[] SIZE_NAMES = {"רגיל", "גדול", "גדול מאוד"};
    static final float[] SIZES = {1.0f, 1.18f, 1.36f};

    /** פורמט ההקלטה. */
    static final int FORMAT_AAC = 0, FORMAT_WAV = 1;
    static final String[] FORMAT_NAMES = {"AAC (m4a) - קובץ קטן", "WAV מונו 16kHz - להקלטה לתמלול"};

    /** איכות AAC: קצב דגימה וקצב סיביות. */
    static final String[] QUALITY_NAMES = {"חסכונית (דיבור)", "רגילה", "גבוהה (מוזיקה)"};
    static final int[] QUALITY_RATE = {16000, 22050, 44100};
    static final int[] QUALITY_BITRATE = {24000, 48000, 96000};

    /** מה לעשות כשנכנסת שיחה בזמן הקלטה. */
    static final int CALL_PAUSE = 0, CALL_CONTINUE = 1, CALL_STOP = 2;
    static final String[] CALL_NAMES = {"להשהות ולהמשיך אחרי השיחה", "להמשיך להקליט", "לעצור ולשמור"};

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("recorder", Context.MODE_PRIVATE);
    }

    /** כל ההעדפות - לגיבוי ולשחזור (Backup). */
    static SharedPreferences store(Context c) {
        return sp(c);
    }

    // ----- מראה -----
    static int palette(Context c) { return sp(c).getInt("palette", 0); }
    static void setPalette(Context c, int v) { sp(c).edit().putInt("palette", v).apply(); }

    static int mode(Context c) { return sp(c).getInt("mode", MODE_SYSTEM); }
    static void setMode(Context c, int v) { sp(c).edit().putInt("mode", v).apply(); }

    static int textSize(Context c) { return sp(c).getInt("size", 0); }
    static void setTextSize(Context c, int v) { sp(c).edit().putInt("size", v).apply(); }

    // ----- הקלטה -----
    static int format(Context c) { return clamp(sp(c).getInt("format", FORMAT_AAC), FORMAT_NAMES.length); }
    static void setFormat(Context c, int v) { sp(c).edit().putInt("format", v).apply(); }

    static int quality(Context c) { return clamp(sp(c).getInt("quality", 1), QUALITY_NAMES.length); }
    static void setQuality(Context c, int v) { sp(c).edit().putInt("quality", v).apply(); }

    static int onCall(Context c) { return clamp(sp(c).getInt("on_call", CALL_PAUSE), CALL_NAMES.length); }
    static void setOnCall(Context c, int v) { sp(c).edit().putInt("on_call", v).apply(); }

    /** להשאיר את המסך דולק כשמסך ההקלטה פתוח בזמן הקלטה. */
    static boolean keepScreen(Context c) { return sp(c).getBoolean("keep_screen", false); }
    static void setKeepScreen(Context c, boolean v) { sp(c).edit().putBoolean("keep_screen", v).apply(); }

    /** להציג גם את ההקלטות של המקליט המקורי (/sdcard/recordings) ברשימה. */
    static boolean showStock(Context c) { return sp(c).getBoolean("show_stock", true); }
    static void setShowStock(Context c, boolean v) { sp(c).edit().putBoolean("show_stock", v).apply(); }

    /** בשורה הראשונה של הקלטה מהמכשיר: תאריך עברי (true) או לועזי. */
    static boolean listDateHeb(Context c) { return sp(c).getBoolean("list_date_heb", true); }
    static void setListDateHeb(Context c, boolean v) { sp(c).edit().putBoolean("list_date_heb", v).apply(); }

    // ----- הקלטת שיחות (CallRec) -----
    /** הקלטת שיחות אוטומטית (ניסיוני, עד אנדרואיד 8.1). */
    static boolean callRec(Context c) { return sp(c).getBoolean("call_rec", false); }
    static void setCallRec(Context c, boolean v) { sp(c).edit().putBoolean("call_rec", v).apply(); }

    /** מקור השמע שהצליח בפעם האחרונה (-1 = עוד לא ידוע). */
    static int callSource(Context c) { return sp(c).getInt("call_source", -1); }
    static void setCallSource(Context c, int v) { sp(c).edit().putInt("call_source", v).apply(); }

    /** מקור הקול בשיחה לפי בחירת המשתמש (מספר בחירה ב-CALL_SRC_NAMES; 0 = אוטומטי). */
    static final String[] CALL_SRC_NAMES = {"אוטומטי", "קו השיחה (שני הצדדים)", "רק הצד השני", "מיקרופון לשיחות",
            "מיקרופון רגיל", "המיקרופון השני (של המצלמה)"};
    /** ערך MediaRecorder.AudioSource לכל בחירה: -1 אוטומטי, 4 VOICE_CALL, 3 VOICE_DOWNLINK, 7 VOICE_COMMUNICATION, 1 MIC, 5 CAMCORDER. */
    static final int[] CALL_SRC = {-1, 4, 3, 7, 1, 5};

    static int callSrcPick(Context c) { return clamp(sp(c).getInt("call_src", 0), CALL_SRC_NAMES.length); }
    static void setCallSrcPick(Context c, int v) { sp(c).edit().putInt("call_src", v).apply(); }

    /** תיקיית הקלטות השיחה של החייגן ("" = חיפוש בתיקיות המוכרות). */
    static String dialerDir(Context c) { return sp(c).getString("dialer_dir", ""); }
    static void setDialerDir(Context c, String v) { sp(c).edit().putString("dialer_dir", v).apply(); }

    // ----- עדכונים (Updater) -----
    static boolean autoUpdate(Context c) { return sp(c).getBoolean("auto_update", true); }
    static void setAutoUpdate(Context c, boolean v) { sp(c).edit().putBoolean("auto_update", v).apply(); }

    static long lastUpdateCheck(Context c) { return sp(c).getLong("update_check", 0); }
    static void setLastUpdateCheck(Context c, long v) { sp(c).edit().putLong("update_check", v).apply(); }

    static String postponedTag(Context c) { return sp(c).getString("update_later_tag", ""); }
    static long postponedAt(Context c) { return sp(c).getLong("update_later_at", 0); }
    static void setPostponed(Context c, String tag, long at) {
        sp(c).edit().putString("update_later_tag", tag).putLong("update_later_at", at).apply();
    }

    // ----- מצב (לא הגדרות) -----
    /** כבר ביקשנו הרשאות פעם אחת. */
    /** שורש האחסון לשמירת הקלטות (עד אנדרואיד 9): נתיב, או "" = הזיכרון הפנימי (ברירת מחדל). */
    static String saveRoot(Context c) { return sp(c).getString("save_root", ""); }
    static void setSaveRoot(Context c, String root) { sp(c).edit().putString("save_root", root == null ? "" : root).apply(); }

    static boolean askedPerm(Context c) { return sp(c).getBoolean("asked_perm", false); }
    static void setAskedPerm(Context c) { sp(c).edit().putBoolean("asked_perm", true).apply(); }

    static int clamp(int v, int count) {
        return v < 0 || v >= count ? 0 : v;
    }
}
