package il.ozerishi.recorder;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.telephony.TelephonyManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * הקלטת שיחות (ניסיוני) והקלטות של החייגן.
 * <p>
 * הקלטה: כשההגדרה פועלת, Receiver (PHONE_STATE) מפעיל את Service בתחילת שיחה ועוצר בסופה. מנסים מקורות
 * שמע לפי הסדר: VOICE_CALL (שני הצדדים - רוב המכשירים חוסמים לאפליקציה רגילה), VOICE_COMMUNICATION, ו-MIC
 * (בדרך כלל רק הצד שלך, או שני הצדדים ברמקול). המקור שהצליח נשמר ומנסים אותו ראשון בפעם הבאה.
 * קו השיחה (4, 3) נחשב מוצלח רק אם יש בו קול: יש מכשירים שפותחים אותו ומחזירים שקט מוחלט. לכן נבדק
 * getMaxAmplitude כל 3 שניות, ואם 12 שניות רצופות הן 0 - עוברים למקור הבא (סוף השיחה מוקלט מהמקור החדש).
 * אפשר גם לבחור מקור קבוע בהגדרות (Prefs.callSrcPick) - אז מנסים רק אותו.
 * מאנדרואיד 9 אפליקציה רגילה לא מקבלת את המיקרופון בזמן שיחה - שם ההגדרה לא זמינה (supported()).
 * ההקלטות נשמרות בתת-תיקייה calls של תיקיית ההקלטות, כך שהן לא מתערבבות בהקלטות הרגילות.
 * <p>
 * החייגן: תיקיות מוכרות שבהן חייגנים שומרים הקלטות שיחה (או התיקייה שנבחרה בהגדרות) - קריאה בלבד.
 */
final class CallRec {
    private CallRec() {}

    static final String PREFIX = "שיחה";
    static final String SUBDIR = "calls";

    /** אנדרואיד 8.1 ומטה: לאפליקציה רגילה יש סיכוי לקבל שמע בזמן שיחה. */
    static boolean supported() {
        return Build.VERSION.SDK_INT < 28 && !Store.scoped();
    }

    static File dir(Context c) {
        File d = new File(Store.dir(c), SUBDIR);
        d.mkdirs();
        return d;
    }

    // ---------- הקלטות שלנו ----------

    /** הקלטות השיחה שלנו, מהחדשה לישנה. */
    static List<Rec> own(Context c) {
        List<Rec> out = new ArrayList<>();
        if (Store.scoped()) return out;
        File[] all = new File(Store.dir(c), SUBDIR).listFiles();
        if (all != null) {
            for (File f : all) {
                if (!f.isFile() || !Fmt.isAudio(f.getName()) || f.length() == 0) continue;
                Rec r = Store.fromFile(f, false);
                r.call = true;
                r.durationMs = Meta.duration(c, r.id);
                out.add(r);
            }
        }
        return out;
    }

    // ---------- הקלטות של החייגן ----------

    /** תיקיות נפוצות של הקלטות שיחה בחייגנים (יחסית לשורש האחסון). */
    static final String[] DIALER_DIRS = {
            "CallRecord", "CallRecords", "CallRecording", "CallRecordings", "Call", "Calls",
            "PhoneRecord", "PhoneRecords", "Recordings/Call", "Recordings/Calls", "Recordings/Call recordings",
            "Record/Call", "Record/PhoneRecord", "Sounds/CallRecord", "Sounds/CallRecordings",
            "MIUI/sound_recorder/call_rec", "Music/Recordings/Call Recordings", "VoiceRecorder/Call", "Recorder/call",
    };

    /** ההרשאה לקריאת קבצים של אפליקציות אחרות (הקלטות החייגן), או null כשאין צורך לבקש (עד אנדרואיד 5.1). */
    static String readPermission() {
        return Build.VERSION.SDK_INT < 23 ? null
                : Build.VERSION.SDK_INT < 33 ? android.Manifest.permission.READ_EXTERNAL_STORAGE : "android.permission.READ_MEDIA_AUDIO";
    }

    static boolean canRead(Context c) {
        String p = readPermission();
        return p == null || c.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** תיקיות של החייגן שקיימות במכשיר: הנבחרת בהגדרות, או כל המוכרות שנמצאו. */
    static List<File> dialerDirs(Context c) {
        List<File> out = new ArrayList<>();
        String chosen = Prefs.dialerDir(c);
        if (chosen.length() > 0) {
            File f = new File(chosen);
            if (f.isDirectory()) out.add(f);
            return out;
        }
        for (File root : Store.roots(c)) {
            for (String d : DIALER_DIRS) {
                File f = new File(root, d);
                if (f.isDirectory() && !out.contains(f)) out.add(f);
            }
        }
        return out;
    }

    /** הקלטות החייגן (קריאה בלבד). כולל רמה אחת של תת-תיקיות (יש חייגנים ששומרים לפי תאריך או איש קשר). */
    static List<Rec> dialer(Context c) {
        List<Rec> out = new ArrayList<>();
        File ours = Store.scoped() ? null : new File(Store.dir(c), SUBDIR);
        for (File d : dialerDirs(c)) {
            if (d.equals(ours)) continue;
            add(c, d, out, 1);
        }
        return out;
    }

    private static void add(Context c, File d, List<Rec> out, int depth) {
        File[] all = d.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) {
                if (depth > 0) add(c, f, out, depth - 1);
            } else if (Fmt.isAudio(f.getName()) && f.length() > 0) {
                Rec r = Store.fromFile(f, true);
                r.id = "dialer/" + f.getAbsolutePath();
                r.dialer = true;
                r.call = true;
                r.durationMs = Meta.duration(c, r.id);
                out.add(r);
            }
        }
    }

    /** כל הקלטות השיחה (שלנו ושל החייגן), מהחדשה לישנה. */
    static List<Rec> all(Context c) {
        List<Rec> out = own(c);
        out.addAll(dialer(c));
        Collections.sort(out, Store.NEWEST);
        return out;
    }

    // ---------- זיהוי שיחה ----------

    /** המספר בשיחה הנוכחית (מהצלצול או מהחיוג), עד סוף השיחה. */
    static volatile String lastNumber;

    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (!Prefs.callRec(c) || !supported()) return;
            // המספר לשם ההקלטה: שיחה יוצאת - מ-NEW_OUTGOING_CALL, נכנסת - מהצלצול
            if (Intent.ACTION_NEW_OUTGOING_CALL.equals(i.getAction())) {
                lastNumber = i.getStringExtra(Intent.EXTRA_PHONE_NUMBER);
                return;
            }
            if (!TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(i.getAction())) return;
            String st = i.getStringExtra(TelephonyManager.EXTRA_STATE);
            @SuppressWarnings("deprecation") String in = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
            if (TelephonyManager.EXTRA_STATE_RINGING.equals(st) && in != null) lastNumber = in;
            Files.initLog(c);
            try {
                if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(st)) {
                    // המיקרופון תפוס בהקלטה רגילה - לא מתחילים הקלטת שיחה
                    if (Engine.get().state() != Engine.IDLE) return;
                    if (in != null) lastNumber = in;
                    Intent s = new Intent(c, CallService.class).setAction(CallService.START)
                            .putExtra(CallService.EXTRA_NUMBER, lastNumber);
                    if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s);
                    else c.startService(s);
                } else if (TelephonyManager.EXTRA_STATE_IDLE.equals(st)) {
                    c.startService(new Intent(c, CallService.class).setAction(CallService.STOP));
                    lastNumber = null;
                }
            } catch (Throwable t) {
                Files.log("הקלטת שיחה: " + t);
            }
        }
    }

    // ---------- ההקלטה ----------

    public static final class CallService extends Service {
        static final String START = "il.ozerishi.recorder.CALL_START", STOP = "il.ozerishi.recorder.CALL_STOP";
        static final String EXTRA_NUMBER = "number";
        private static final String CHANNEL = "calls";
        /** VOICE_CALL, VOICE_COMMUNICATION, MIC */
        private static final int[] SOURCES = {4, 7, 1};
        /** בדיקת שקט בקו השיחה: כל 3 שניות, עד 4 פעמים. */
        private static final long CHECK_MS = 3000;
        private static final int CHECKS = 4;

        private final Handler h = new Handler(Looper.getMainLooper());
        /** המקור שמקליט עכשיו, והמקורות שנשארו לניסיון אם הוא שקט. */
        private int cur = -1;
        private List<Integer> left = new ArrayList<>();
        private int quiet;

        private MediaRecorder mr;
        private File file;
        private long started;
        private String number;

        @Override public IBinder onBind(Intent i) {
            return null;
        }

        @Override public int onStartCommand(Intent i, int flags, int id) {
            String a = i != null ? i.getAction() : null;
            if (START.equals(a)) {
                if (i.getStringExtra(EXTRA_NUMBER) != null) number = i.getStringExtra(EXTRA_NUMBER);
                startForeground(7, note("מקליט את השיחה"));
                if (mr == null && !begin(order())) {
                    stopForeground(true);
                    stopSelf();
                }
            } else {
                end();
                stopForeground(true);
                stopSelf();
            }
            return START_NOT_STICKY;
        }

        /** סדר הניסיון: מקור קבוע מההגדרות - רק הוא; אוטומטי - המקור שעבד בפעם הקודמת, ואחריו השאר. */
        private List<Integer> order() {
            List<Integer> order = new ArrayList<>();
            int pick = Prefs.CALL_SRC[Prefs.callSrcPick(this)];
            if (pick >= 0) {
                order.add(pick);
                return order;
            }
            int first = Prefs.callSource(this);
            if (first >= 0) order.add(first);
            for (int s : SOURCES) if (!order.contains(s)) order.add(s);
            return order;
        }

        /** קו השיחה (VOICE_CALL / VOICE_DOWNLINK) - צריך לבדוק שיש בו קול. */
        private static boolean line(int src) {
            return src == 4 || src == 3;
        }

        private boolean begin(List<Integer> order) {
            file = new File(dir(this), Fmt.baseName(PREFIX, System.currentTimeMillis()) + ".m4a");
            for (int k = 0; k < order.size(); k++) {
                int src = order.get(k);
                MediaRecorder r = new MediaRecorder();
                try {
                    r.setAudioSource(src);
                    r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                    r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                    r.setAudioChannels(1);
                    r.setAudioSamplingRate(16000);
                    r.setAudioEncodingBitRate(32000);
                    r.setOutputFile(file.getAbsolutePath());
                    r.prepare();
                    r.start();
                    mr = r;
                    started = System.currentTimeMillis();
                    cur = src;
                    left = new ArrayList<>(order.subList(k + 1, order.size()));
                    Files.log("הקלטת שיחה: מקור " + src);
                    if (line(src)) {
                        r.getMaxAmplitude(); // הקריאה הראשונה מחזירה תמיד 0
                        quiet = 0;
                        h.postDelayed(silenceCheck, CHECK_MS);
                    } else {
                        remember(src);
                    }
                    return true;
                } catch (Throwable t) {
                    Files.log("הקלטת שיחה: מקור " + src + " נכשל: " + t);
                    try { r.release(); } catch (Throwable ignored) { }
                    file.delete();
                }
            }
            Files.log("הקלטת שיחה: אף מקור שמע לא זמין");
            return false;
        }

        /** באוטומטי: המקור שעבד ינוסה ראשון בשיחה הבאה. */
        private void remember(int src) {
            if (Prefs.callSrcPick(this) == 0) Prefs.setCallSource(this, src);
        }

        /** בודק שקו השיחה לא שקט מוחלט; 12 שניות של 0 - עוברים למקור הבא. */
        private final Runnable silenceCheck = new Runnable() {
            @Override public void run() {
                if (mr == null) return;
                int amp;
                try {
                    amp = mr.getMaxAmplitude();
                } catch (Throwable t) {
                    amp = -1; // לא ידוע - לא מחליפים
                }
                if (amp != 0) {
                    remember(cur);
                    return;
                }
                if (++quiet < CHECKS) {
                    h.postDelayed(this, CHECK_MS);
                    return;
                }
                Files.log("הקלטת שיחה: מקור " + cur + " שקט");
                if (Prefs.callSource(CallService.this) == cur) Prefs.setCallSource(CallService.this, -1);
                if (left.isEmpty()) return; // מקור קבוע מההגדרות - נשאר בו
                discard();
                if (!begin(left)) {
                    stopForeground(true);
                    stopSelf();
                }
            }
        };

        /** עוצר את ההקלטה הנוכחית ומוחק את הקובץ (מקור שקט). */
        private void discard() {
            h.removeCallbacks(silenceCheck);
            if (mr == null) return;
            try { mr.stop(); } catch (Throwable ignored) { }
            try { mr.release(); } catch (Throwable ignored) { }
            mr = null;
            if (file != null) file.delete();
            file = null;
        }

        private void end() {
            h.removeCallbacks(silenceCheck);
            if (mr == null) return;
            long dur = System.currentTimeMillis() - started;
            try {
                mr.stop();
            } catch (Throwable t) {
                Files.log("הקלטת שיחה: עצירה: " + t);
            }
            try { mr.release(); } catch (Throwable ignored) { }
            mr = null;
            if (file != null && file.length() < 1024) {
                file.delete();
            } else if (file != null) {
                file = named(file, number, started);
                Meta.put(this, file.getName(), dur, null);
                Store.scan(this, file);
            }
            file = null;
            number = null;
        }

        /** שם סופי: "איש הקשר. 21.10.26" או "0545678950. 21.10.26" (Names), ובשם תפוס - " (2)" וכו'. */
        private File named(File f, String num, long ms) {
            if (num == null || num.trim().length() == 0) num = null;
            String who = num != null ? Names.contact(this, num, new java.util.HashMap<String, String>()) : null;
            if (who == null) who = num;
            String base = Names.callBase(who, ms);
            File to = new File(f.getParentFile(), base + ".m4a");
            for (int k = 2; to.exists() && k < 100; k++) to = new File(f.getParentFile(), base + " (" + k + ").m4a");
            if (!to.exists() && f.renameTo(to)) return to;
            Files.log("הקלטת שיחה: שינוי השם נכשל: " + to.getName());
            return f;
        }

        @Override public void onDestroy() {
            end();
            super.onDestroy();
        }

        @SuppressWarnings("deprecation")
        private Notification note(String text) {
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                NotificationChannel ch = new NotificationChannel(CHANNEL, "הקלטת שיחות", NotificationManager.IMPORTANCE_LOW);
                ch.setSound(null, null);
                nm.createNotificationChannel(ch);
                b = new Notification.Builder(this, CHANNEL);
            } else {
                b = new Notification.Builder(this);
                b.setPriority(Notification.PRIORITY_LOW);
            }
            return b.setSmallIcon(R.drawable.ic_notify).setContentTitle("מקליט קול").setContentText(text)
                    .setOngoing(true).setShowWhen(false).build();
        }
    }
}
