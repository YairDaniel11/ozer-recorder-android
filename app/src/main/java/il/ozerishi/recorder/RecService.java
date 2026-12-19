package il.ozerishi.recorder;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;

/**
 * שירות קדמי (מיקרופון) שמחזיק את ההקלטה: ממשיכה גם כשהמסך כבוי וגם כשיוצאים מהאפליקציה.
 * התראה קבועה עם הזמן ועם השהיה/המשך, סימנייה ועצירה. wakelock חלקי בזמן הקלטה.
 * שיחה נכנסת/יוצאת: לפי ההגדרה - השהיה (והמשך אחרי השיחה), המשך, או עצירה ושמירה.
 * השירות נעצר לבד כשההקלטה נשמרת.
 */
public class RecService extends Service implements Engine.Listener {
    static final String ACTION_START = "il.ozerishi.recorder.action.START";
    static final String ACTION_TOGGLE = "il.ozerishi.recorder.action.TOGGLE";
    static final String ACTION_STOP = "il.ozerishi.recorder.action.STOP";
    static final String ACTION_MARK = "il.ozerishi.recorder.action.MARK";
    static final String EXTRA_NAME = "name";

    private static final String CHANNEL = "recording";
    private static final int ID = 1;

    private PowerManager.WakeLock wake;
    private long shownSec = -1;
    private int shownState = -1;
    private int shownMarks = -1;
    private PhoneStateListener phone;
    private boolean callPaused;

    /**
     * מתחיל הקלטה דרך השירות (מהמסך או מה-Link). מחזיר null אם השירות הופעל, או הודעת שגיאה בעברית.
     * בודקים את הרשאת המיקרופון לפני ההפעלה: באנדרואיד 14+ startForeground מסוג microphone בלי ההרשאה
     * זורק חריגה, ושירות שהופעל ב-startForegroundService ונעצר בלי startForeground מקריס את האפליקציה.
     */
    static String start(Context c, String name) {
        if (Build.VERSION.SDK_INT >= 23
                && c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return "אין הרשאה למיקרופון. פתח את המקליט ואשר את ההרשאה.";
        }
        Intent i = new Intent(c, RecService.class).setAction(ACTION_START).putExtra(EXTRA_NAME, name);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
            return null;
        } catch (Throwable t) {
            // אנדרואיד 12+: ForegroundServiceStartNotAllowedException כשהאפליקציה ברקע
            Files.log("הפעלת השירות: " + t);
            return "לא הצלחתי להתחיל להקליט ברקע. פתח את המקליט ונסה שוב.";
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        Files.initLog(this);
        Engine.get().add(this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Engine e = Engine.get();
        String a = intent == null ? null : intent.getAction();
        if (ACTION_START.equals(a)) {
            if (!foreground()) {
                e.setMessage("לא הצלחתי להפעיל את ההקלטה ברקע (הרשאת מיקרופון?).", true);
                stopAfterFailedStart();
                return START_NOT_STICKY;
            }
            String err = e.start(this, intent.getStringExtra(EXTRA_NAME));
            if (err != null) e.setMessage(err, true);
        } else if (ACTION_TOGGLE.equals(a)) {
            String err = e.state() == Engine.RECORDING ? e.pause() : e.state() == Engine.PAUSED ? e.resume() : null;
            if (err != null) e.setMessage(err, true);
            callPaused = false;
        } else if (ACTION_STOP.equals(a)) {
            e.stop(null);
        } else if (ACTION_MARK.equals(a)) {
            e.bookmark();
        }
        if (e.state() == Engine.IDLE) quit();
        return START_NOT_STICKY;
    }

    private boolean foreground() {
        try {
            Notification n = build();
            // סוג "microphone" קיים מאנדרואיד 11; באנדרואיד 10 סוג שלא הוצהר זורק חריגה
            if (Build.VERSION.SDK_INT >= 30) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(ID, n);
            return true;
        } catch (Throwable t) {
            Files.log("startForeground: " + t);
            return false;
        }
    }

    /**
     * startForeground נכשל. שירות שהופעל ב-startForegroundService (אנדרואיד 8+) ונעצר לפני startForeground
     * מקריס את כל האפליקציה ("did not then call Service.startForeground"). באנדרואיד 14+ מנסים קודם שירות
     * קדמי קצר (shortService, לא דורש הרשאה ולא מקליט) כדי לסגור את החובה, ורק אז עוצרים.
     * לא נבדק על מכשיר: אם גם זה נכשל, המצב לא גרוע מקודם.
     */
    @SuppressWarnings("deprecation")
    private void stopAfterFailedStart() {
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                startForeground(ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
            } catch (Throwable t) {
                Files.log("startForeground (קצר): " + t);
            }
        }
        quit();
    }

    /** שירות קצר (shortService) שלא נעצר בזמן - המערכת מבקשת לעצור. בפועל עוצרים מיד, אבל ליתר ביטחון. */
    @Override public void onTimeout(int startId) {
        quit();
    }

    @SuppressWarnings("deprecation")
    private void quit() {
        releaseWake();
        unlistenCalls();
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (Throwable ignored) {
        }
        stopSelf();
    }

    @Override public void onEngine() {
        Engine e = Engine.get();
        int st = e.state();
        if (st == Engine.IDLE) {
            quit();
            return;
        }
        if (st == Engine.RECORDING || st == Engine.PAUSED) {
            acquireWake();
            listenCalls();
        }
        long sec = e.elapsedMs() / 1000;
        int marks = e.marks().size();
        if (sec == shownSec && st == shownState && marks == shownMarks) return;
        shownSec = sec;
        shownState = st;
        shownMarks = marks;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(ID, build());
        } catch (Throwable t) {
            Files.log("עדכון התראה: " + t);
        }
    }

    @Override public void onDestroy() {
        Engine.get().remove(this);
        releaseWake();
        unlistenCalls();
        // השירות נהרס באמצע הקלטה (למשל המערכת עצרה אותו) - שומרים את מה שיש
        if (Engine.get().active()) Engine.get().stop("ההקלטה נעצרה כי השירות נסגר.");
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------- התראה ----------

    private PendingIntent action(String a, int code) {
        Intent i = new Intent(this, RecService.class).setAction(a);
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) f |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getService(this, code, i, f);
    }

    @SuppressWarnings("deprecation")
    private Notification build() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(CHANNEL, "הקלטה", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
            b.setPriority(Notification.PRIORITY_LOW);
        }
        Engine e = Engine.get();
        int st = e.state();
        String what = st == Engine.PAUSED ? "מושהה" : st == Engine.SAVING ? "שומר..." : "מקליט";
        int marks = e.marks().size();
        String text = what + " · " + Fmt.clock(e.elapsedMs()) + (marks > 0 ? " · " + marks + " סימניות" : "");
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) f |= PendingIntent.FLAG_IMMUTABLE;
        b.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("מקליט קול")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(PendingIntent.getActivity(this, 0, open, f));
        if (st == Engine.RECORDING || st == Engine.PAUSED) {
            b.addAction(0, st == Engine.PAUSED ? "המשך" : "השהה", action(ACTION_TOGGLE, 1));
            b.addAction(0, "סימנייה", action(ACTION_MARK, 2));
            b.addAction(0, "עצור ושמור", action(ACTION_STOP, 3));
        }
        if (Build.VERSION.SDK_INT >= 21) b.setCategory(Notification.CATEGORY_SERVICE);
        return b.build();
    }

    // ---------- wakelock ----------

    private void acquireWake() {
        if (wake != null) return;
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ozer-recorder:rec");
            wake.setReferenceCounted(false);
            wake.acquire(12 * 3600 * 1000L);
        } catch (Throwable t) {
            Files.log("wakelock: " + t);
        }
    }

    private void releaseWake() {
        if (wake == null) return;
        try {
            wake.release();
        } catch (Throwable ignored) {
        }
        wake = null;
    }

    // ---------- שיחות ----------

    @SuppressWarnings("deprecation")
    private void listenCalls() {
        if (phone != null) return;
        phone = new PhoneStateListener() {
            @Override public void onCallStateChanged(int st, String number) { onCall(st); }
        };
        try {
            TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) tm.listen(phone, PhoneStateListener.LISTEN_CALL_STATE);
        } catch (Throwable t) {
            // אנדרואיד 12+ בלי הרשאת "טלפון": אין זיהוי שיחות (מוסבר בהגדרות)
            Files.log("זיהוי שיחות לא זמין: " + t);
        }
    }

    @SuppressWarnings("deprecation")
    private void unlistenCalls() {
        if (phone == null) return;
        try {
            TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) tm.listen(phone, PhoneStateListener.LISTEN_NONE);
        } catch (Throwable ignored) {
        }
        phone = null;
        callPaused = false;
    }

    private void onCall(int st) {
        Engine e = Engine.get();
        int mode = Prefs.onCall(this);
        if (st != TelephonyManager.CALL_STATE_IDLE) {
            if (e.state() != Engine.RECORDING) return;
            if (mode == Prefs.CALL_PAUSE) {
                if (e.pause() == null) {
                    callPaused = true;
                    e.setMessage("ההקלטה הושהתה בגלל שיחה, ותמשיך כשהשיחה תסתיים.", false);
                }
            } else if (mode == Prefs.CALL_STOP) {
                e.stop("ההקלטה נעצרה בגלל שיחה.");
            }
        } else if (callPaused) {
            callPaused = false;
            if (e.state() == Engine.PAUSED) {
                String err = e.resume();
                e.setMessage(err == null ? "השיחה הסתיימה - ההקלטה ממשיכה." : err, err != null);
            }
        }
    }
}
