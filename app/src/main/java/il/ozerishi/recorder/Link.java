package il.ozerishi.recorder;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * ממשק החיבור (Link) לעוזר: content://il.ozerishi.recorder.link, רק דרך ContentResolver.call.
 * מוגן בהרשאה il.ozerishi.permission.LINK (signature - אותו מפתח כמו העוזר). החוזה המלא: docs/link.md.
 * כל תשובה: ok (boolean), api (int), ו-error (עברית, להקראה) כשנכשל. מתודה לא מוכרת: ok=false, error="unsupported".
 * רץ ב-binder thread; כל פעולה מסתיימת תוך פחות משנייה (פעולות על המצב עוברות לתהליכון הראשי עם המתנה מוגבלת).
 */
public class Link extends ContentProvider {
    static final int API = 1;
    static final String AUTHORITY = "il.ozerishi.recorder.link";
    /** פתיחת המקליט והתחלת הקלטה (מסך מיוצא, מוגן באותה הרשאה) - כשאי אפשר להתחיל מהרקע. */
    static final String ACTION_RECORD = "il.ozerishi.recorder.action.RECORD";

    @Override public boolean onCreate() {
        return true;
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Context c = getContext();
        Files.initLog(c);
        Bundle out = new Bundle();
        out.putInt("api", API);
        out.putBoolean("ok", false);
        if (extras == null) extras = new Bundle();
        try {
            switch (method == null ? "" : method) {
                case "info": info(c, out); break;
                case "status": status(out); break;
                case "start": start(c, extras.getString("name", arg), out); break;
                case "pause": simple(out, new Callable<String>() {
                    @Override public String call() { return Engine.get().pause(); }
                }); break;
                case "resume": simple(out, new Callable<String>() {
                    @Override public String call() { return Engine.get().resume(); }
                }); break;
                case "bookmark": simple(out, new Callable<String>() {
                    @Override public String call() { return Engine.get().bookmark(); }
                }); break;
                case "stop": stop(out); break;
                case "list": list(c, extras, out); break;
                case "delete": delete(c, extras.getString("id", arg), out); break;
                default:
                    out.putString("error", "unsupported");
            }
        } catch (Throwable t) {
            Files.log("Link " + method + ": " + t);
            out.putBoolean("ok", false);
            out.putString("error", "תקלה במקליט.");
        }
        return out;
    }

    // ---------- מתודות ----------

    private static void info(Context c, Bundle out) {
        Engine e = Engine.get();
        out.putBoolean("ok", true);
        out.putString("version", Updater.current(c));
        out.putString("state", e.stateName());
        int n = Store.own(c).size();
        out.putInt("count", n);
        String summary;
        if (e.state() == Engine.RECORDING) summary = "מקליט עכשיו (" + Fmt.clock(e.elapsedMs()) + ")";
        else if (e.state() == Engine.PAUSED) summary = "הקלטה מושהית (" + Fmt.clock(e.elapsedMs()) + ")";
        else summary = n == 0 ? "אין הקלטות" : n == 1 ? "הקלטה אחת" : n + " הקלטות";
        out.putString("summary", summary);
    }

    private static void putState(Bundle out) {
        Engine e = Engine.get();
        out.putString("state", e.stateName());
        out.putLong("elapsed_ms", e.active() ? e.elapsedMs() : 0);
        out.putInt("bookmarks", e.active() ? e.marks().size() : 0);
        if (e.active()) {
            out.putString("name", e.fileName());
            out.putString("path", e.currentPath());
            out.putString("format", e.format() == Prefs.FORMAT_WAV ? "wav" : "m4a");
        }
    }

    private static void status(Bundle out) {
        out.putBoolean("ok", true);
        putState(out);
        Rec last = Engine.get().last();
        if (last != null) out.putString("last", LinkJson.rec(last, null));
    }

    private static void simple(Bundle out, Callable<String> job) {
        String err = Engine.get().onMain(job, 900);
        if (err != null) out.putString("error", err);
        else out.putBoolean("ok", true);
        putState(out);
    }

    private static void start(Context c, String name, Bundle out) {
        Engine e = Engine.get();
        if (e.active()) {
            out.putString("error", "כבר מקליט.");
            putState(out);
            return;
        }
        // אנדרואיד 11+: שירות מיקרופון שמתחיל מהרקע לא מקבל את המיקרופון (ומ-12 גם לא יכול להתחיל).
        // העוזר פותח אז את המסך (ACTION_RECORD) - פעולה בחזית.
        if (Build.VERSION.SDK_INT >= 30 && !MainActivity.visible) {
            out.putBoolean("need_activity", true);
            out.putString("activity_action", ACTION_RECORD);
            out.putString("error", "צריך לפתוח את המקליט כדי להתחיל להקליט.");
            putState(out);
            return;
        }
        e.clearMessage();
        String err = RecService.start(c, name);
        if (err != null) {
            out.putString("error", err);
            putState(out);
            return;
        }
        e.waitWhile(Engine.IDLE, 900);
        if (e.active()) {
            out.putBoolean("ok", true);
        } else {
            String m = e.message();
            out.putString("error", m != null && e.messageError() ? m : "ההקלטה לא התחילה.");
        }
        putState(out);
    }

    private static void stop(Bundle out) {
        Engine e = Engine.get();
        final String err = e.onMain(new Callable<String>() {
            @Override public String call() { return Engine.get().stop(null); }
        }, 900);
        if (err != null) {
            out.putString("error", err);
            putState(out);
            return;
        }
        e.waitWhile(Engine.SAVING, 800);
        out.putBoolean("ok", true);
        out.putString("state", e.stateName());
        Rec last = e.last();
        if (e.state() == Engine.IDLE && last != null) {
            out.putString("name", last.name);
            out.putString("id", last.id);
            out.putString("path", last.path());
            if (last.uri != null) out.putString("uri", last.uri.toString());
            out.putLong("duration_ms", last.durationMs);
        }
    }

    private static void list(Context c, Bundle extras, Bundle out) {
        int limit = Math.max(1, Math.min(200, extras.getInt("limit", 20)));
        String source = extras.getString("source", "own");
        List<Rec> all = new ArrayList<>();
        if (!"stock".equals(source)) all.addAll(Store.own(c));
        if ("stock".equals(source) || "all".equals(source)) all.addAll(Store.stock(c));
        java.util.Collections.sort(all, new java.util.Comparator<Rec>() {
            @Override public int compare(Rec a, Rec b) { return Long.compare(b.date, a.date); }
        });
        List<Rec> page = all.subList(0, Math.min(limit, all.size()));
        List<List<Long>> marks = new ArrayList<>();
        for (Rec r : page) marks.add(Meta.marks(c, r.id));
        out.putBoolean("ok", true);
        out.putInt("count", all.size());
        out.putString("json", LinkJson.list(page, marks));
    }

    private static void delete(final Context c, String id, Bundle out) {
        if (id == null || id.length() == 0) {
            out.putString("error", "חסר מזהה הקלטה.");
            return;
        }
        if (id.startsWith("stock/")) {
            out.putString("error", "הקלטות של המקליט המקורי לא נמחקות.");
            return;
        }
        Rec r = Store.find(c, id);
        if (r == null) {
            out.putString("error", "ההקלטה לא נמצאה.");
            return;
        }
        if (Engine.get().active() && id.equals(Engine.get().fileName())) {
            out.putString("error", "אי אפשר למחוק הקלטה שעדיין מקליטים.");
            return;
        }
        String err = Store.delete(c, r);
        if (err != null) out.putString("error", err);
        else out.putBoolean("ok", true);
    }

    // ---------- ContentProvider (רק call) ----------

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
