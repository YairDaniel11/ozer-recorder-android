package il.ozerishi.recorder;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * מצב ההקלטה - אחד לכל התהליך: המסך, השירות הקדמי (RecService) וה-Link מדברים עם אותו מופע.
 * כל השינויים בתהליכון הראשי. השמירה בסוף (עצירה, חיבור קטעים, MediaStore) - בתהליכון רקע, במצב SAVING.
 */
final class Engine {
    static final int IDLE = 0, RECORDING = 1, PAUSED = 2, SAVING = 3;

    /** מקור הקלטה: AAC או WAV. */
    interface Track {
        void start() throws Exception;
        void pause() throws Exception;
        void resume() throws Exception;
        /** עוצר ומשחרר. true = יש קובץ תקין. נקרא בתהליכון רקע. */
        boolean stop();
        /** הרמה המרבית מאז הקריאה הקודמת, 0..32767. */
        int amplitude();
    }

    /** נקרא (מכל תהליכון) כשההקלטה לא יכולה להמשיך: full = האחסון/הגודל המרבי מלא, אחרת תקלה. */
    interface Limit {
        void onLimit(boolean full);
    }

    /** נקרא בתהליכון הראשי בכל שינוי ובכל "תקתוק" (10 בשנייה בזמן הקלטה). */
    interface Listener {
        void onEngine();
    }

    private static final Engine I = new Engine();

    static Engine get() {
        return I;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile int state = IDLE;
    private Context app;
    private Track track;
    private Store.Target target;
    private int format;
    private long accMs, runSince;
    private int ticks;
    private final List<Long> marks = new ArrayList<>();
    private volatile String fileName = "";
    private volatile Rec last;
    private String message;
    private boolean messageError;
    private float level;

    private Engine() { }

    void add(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    void remove(Listener l) {
        listeners.remove(l);
    }

    private void notifyAll0() {
        for (Listener l : listeners) {
            try {
                l.onEngine();
            } catch (Throwable t) {
                Files.log("מאזין: " + t);
            }
        }
    }

    // ---------- מצב ----------

    int state() { return state; }

    /** "idle" / "recording" / "paused" / "saving" - לחוזה ה-Link. */
    String stateName() {
        switch (state) {
            case RECORDING: return "recording";
            case PAUSED: return "paused";
            case SAVING: return "saving";
            default: return "idle";
        }
    }

    boolean active() { return state == RECORDING || state == PAUSED; }

    long elapsedMs() {
        return state == RECORDING ? accMs + SystemClock.elapsedRealtime() - runSince : accMs;
    }

    int format() { return format; }

    String fileName() { return fileName; }

    /** נתיב/כתובת של ההקלטה הנוכחית (לחוזה ה-Link), או "". */
    String currentPath() {
        Store.Target t = target;
        if (t == null) return "";
        if (t.file != null) return t.file.getAbsolutePath();
        return t.uri != null ? t.uri.toString() : "";
    }

    synchronized List<Long> marks() { return new ArrayList<>(marks); }

    Rec last() { return last; }

    String message() { return message; }

    boolean messageError() { return messageError; }

    void clearMessage() { message = null; }

    void setMessage(String m, boolean error) {
        message = m;
        messageError = error;
        notifyAll0();
    }

    float level() { return level; }

    /** בתים לשנייה בפורמט הנוכחי/הנבחר (לחישוב זמן שנשאר). */
    static long bytesPerSec(Context c) {
        if (Prefs.format(c) == Prefs.FORMAT_WAV) return WavTrack.BYTES_PER_SEC;
        return Prefs.QUALITY_BITRATE[Prefs.quality(c)] / 8 + 200;
    }

    // ---------- פעולות (בתהליכון הראשי) ----------

    /** מתחיל הקלטה. name = שם (אופציונלי). מחזיר null בהצלחה או הודעת שגיאה בעברית. */
    String start(Context c, String name) {
        if (state == SAVING) return "שומר את ההקלטה הקודמת, נסה שוב בעוד רגע.";
        if (state != IDLE) return "כבר מקליט.";
        app = c.getApplicationContext();
        Files.initLog(app);
        if (Build.VERSION.SDK_INT >= 23
                && app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return "אין הרשאה למיקרופון. פתח את המקליט ואשר את ההרשאה.";
        }
        long free = Store.freeBytes(app);
        if (free < 5L * 1024 * 1024) return "אין מספיק מקום פנוי בזיכרון.";
        format = Prefs.format(app);
        boolean wav = format == Prefs.FORMAT_WAV;
        Store.Target t;
        try {
            t = Store.create(app, Fmt.baseName(name, System.currentTimeMillis()), wav ? "wav" : "m4a");
        } catch (Throwable e) {
            Files.log("יצירת קובץ: " + e);
            return "לא הצלחתי ליצור קובץ להקלטה.";
        }
        long max = Math.min(free - 2L * 1024 * 1024, wav ? Wav.MAX_DATA : 4000L * 1024 * 1024);
        Limit lim = new Limit() {
            @Override public void onLimit(final boolean full) {
                main.post(new Runnable() {
                    @Override public void run() {
                        if (active()) stop(full ? "האחסון מלא - ההקלטה נעצרה." : "ההקלטה נעצרה בגלל תקלה במיקרופון.");
                    }
                });
            }
        };
        Track tr = wav ? new WavTrack(t, max, lim) : new AacTrack(t, Prefs.quality(app), max, lim);
        try {
            tr.start();
        } catch (Throwable e) {
            Files.log("ההקלטה לא התחילה: " + e);
            Store.finish(app, t, false, -1);
            return "לא הצלחתי להתחיל להקליט (אולי המיקרופון תפוס).";
        }
        track = tr;
        target = t;
        fileName = t.name;
        synchronized (this) {
            marks.clear();
        }
        accMs = 0;
        runSince = SystemClock.elapsedRealtime();
        level = 0;
        ticks = 0;
        message = null;
        state = RECORDING;
        Files.log("הקלטה התחילה: " + t.name);
        main.removeCallbacks(tick);
        main.postDelayed(tick, 100);
        notifyAll0();
        return null;
    }

    String pause() {
        if (state != RECORDING) return state == PAUSED ? "ההקלטה כבר מושהית." : "לא מקליט כרגע.";
        try {
            track.pause();
        } catch (Throwable e) {
            Files.log("השהיה: " + e);
            stop("ההשהיה נכשלה, ולכן ההקלטה נעצרה.");
            return "ההשהיה נכשלה, ולכן ההקלטה נעצרה ונשמרה.";
        }
        accMs += SystemClock.elapsedRealtime() - runSince;
        state = PAUSED;
        level = 0;
        notifyAll0();
        return null;
    }

    String resume() {
        if (state != PAUSED) return state == RECORDING ? "כבר מקליט." : "אין הקלטה מושהית.";
        try {
            track.resume();
        } catch (Throwable e) {
            Files.log("המשך: " + e);
            stop("ההמשך נכשל (אולי המיקרופון תפוס), ולכן ההקלטה נשמרה.");
            return "ההמשך נכשל (אולי המיקרופון תפוס). מה שהוקלט נשמר.";
        }
        runSince = SystemClock.elapsedRealtime();
        state = RECORDING;
        notifyAll0();
        return null;
    }

    /** הקלטה / השהיה / המשך - הכפתור הראשי והמקש 5. */
    String toggle(Context c) {
        if (state == RECORDING) return pause();
        if (state == PAUSED) return resume();
        return start(c, null);
    }

    /** סימנייה במקום הנוכחי בהקלטה. */
    String bookmark() {
        if (!active()) return "אין הקלטה פעילה.";
        synchronized (this) {
            marks.add(elapsedMs());
        }
        notifyAll0();
        return null;
    }

    /** עוצר ושומר (ברקע). reason = הודעה לפני "נשמר" (למשל "האחסון מלא"). */
    String stop(final String reason) {
        return finish(reason, false);
    }

    /** ביטול: עוצר ומוחק את ההקלטה בלי לשמור (המסך מבקש אישור לפני). */
    String cancel() {
        return finish(null, true);
    }

    private String finish(final String reason, final boolean discard) {
        if (state == SAVING) return null;
        if (!active()) return "לא מקליט כרגע.";
        if (state == RECORDING) accMs += SystemClock.elapsedRealtime() - runSince;
        final long dur = accMs;
        final Track tr = track;
        final Store.Target tg = target;
        final List<Long> mk = marks();
        final Context ctx = app;
        state = SAVING;
        level = 0;
        main.removeCallbacks(tick);
        notifyAll0();
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = false;
                try {
                    ok = tr.stop();
                } catch (Throwable t) {
                    Files.log("עצירה: " + t);
                }
                Rec r = null;
                try {
                    r = Store.finish(ctx, tg, ok && !discard, dur);
                    if (r != null && !discard) Meta.put(ctx, r.id, dur, mk);
                } catch (Throwable t) {
                    Files.log("שמירה: " + t);
                }
                final Rec saved = r;
                main.post(new Runnable() {
                    @Override public void run() {
                        track = null;
                        target = null;
                        if (discard) {
                            message = "ההקלטה בוטלה ונמחקה.";
                            messageError = false;
                            Files.log("הקלטה בוטלה: " + dur + " מ\"ש");
                        } else if (saved != null) {
                            last = saved;
                            message = (reason != null ? reason + " " : "") + "נשמר: " + saved.title() + " (" + Fmt.clock(dur) + ")";
                            messageError = reason != null;
                            Files.log("הקלטה נשמרה: " + saved.name + ", " + dur + " מ\"ש");
                        } else {
                            message = (reason != null ? reason + " " : "") + "ההקלטה קצרה מדי או נכשלה, ולא נשמרה.";
                            messageError = true;
                        }
                        fileName = "";
                        state = IDLE;
                        notifyAll0();
                    }
                });
            }
        }, "save-recording").start();
        return null;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!active()) return;
            Track tr = track;
            if (state == RECORDING && tr != null) {
                int amp = tr.amplitude();
                float goal = amp <= 0 ? 0 : (float) Math.max(0, Math.min(1, (20 * Math.log10(amp / 32767.0) + 50) / 50));
                level = goal > level ? goal : level * 0.8f + goal * 0.2f;
            }
            if (++ticks % 50 == 0 && Store.freeBytes(app) < 1024 * 1024) {
                stop("האחסון כמעט מלא - ההקלטה נעצרה.");
                return;
            }
            notifyAll0();
            main.postDelayed(this, 100);
        }
    };

    // ---------- מתהליכון אחר (Link) ----------

    /** מריץ בתהליכון הראשי ומחכה עד timeoutMs. null אם לא הסתיים בזמן. */
    <T> T onMain(final Callable<T> job, long timeoutMs) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            try {
                return job.call();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        final Object[] out = new Object[1];
        final CountDownLatch done = new CountDownLatch(1);
        main.post(new Runnable() {
            @Override public void run() {
                try {
                    out[0] = job.call();
                } catch (Throwable t) {
                    Files.log("onMain: " + t);
                } finally {
                    done.countDown();
                }
            }
        });
        try {
            done.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
        @SuppressWarnings("unchecked") T r = (T) out[0];
        return r;
    }

    /** מחכה (מתהליכון שאינו הראשי) עד שהמצב יוצא מ-from, לכל היותר timeoutMs. */
    void waitWhile(int from, long timeoutMs) {
        long end = SystemClock.elapsedRealtime() + timeoutMs;
        while (state == from && SystemClock.elapsedRealtime() < end) {
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                return;
            }
        }
    }
}
