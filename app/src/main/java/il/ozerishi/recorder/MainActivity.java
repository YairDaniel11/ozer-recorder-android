package il.ozerishi.recorder;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * מסך ההקלטה (נבנה בקוד, RTL). מקשים: 5 / אישור על הכפתור הראשי - הקלטה, השהיה והמשך; # - עצירה ושמירה;
 * ✱ - סימנייה; 0 - רשימת ההקלטות; תפריט - תפריט. חזור בזמן הקלטה - ההקלטה ממשיכה ברקע.
 */
public class MainActivity extends Activity implements Engine.Listener {
    private static final int REQ_PERMS = 1;

    private Ui ui;
    private TextView timer, stateText, info, msg, marksText, keysHelp;
    private TextView mainBtn, stopBtn, markBtn;
    private Meter meter;
    private int shownState = -1;
    private String pendingName;

    @Override protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        Files.initLog(this);
        build();
        Updater.autoCheck(this, ui);
    }

    private void build() {
        ui = new Ui(this);
        ui.styleWindow(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        if (Build.VERSION.SDK_INT >= 35) root.setFitsSystemWindows(true);

        // פס עליון
        LinearLayout bar = ui.row();
        TextView title = ui.text("מקליט", 22, ui.onSurface, true);
        bar.addView(title, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView settings = ui.chip("הגדרות");
        settings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, SettingsActivity.class)); }
        });
        bar.addView(settings);
        root.addView(bar);

        // כרטיס ההקלטה
        LinearLayout card = ui.card(ui.surfaceContainer);
        timer = ui.text("00:00", 56, ui.onSurface, true);
        timer.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        timer.setGravity(Gravity.CENTER);
        card.addView(timer, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        stateText = ui.text("", 17, ui.primary, true);
        stateText.setGravity(Gravity.CENTER);
        card.addView(stateText, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        meter = new Meter(this, ui);
        card.addView(meter, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(18)), 0, 12, 0, 8));
        marksText = ui.text("", 14, ui.onSurfaceVariant, false);
        marksText.setGravity(Gravity.CENTER);
        card.addView(marksText, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        info = ui.text("", 14, ui.onSurfaceVariant, false);
        info.setGravity(Gravity.CENTER);
        card.addView(info, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(card, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 12, 0, 12));

        // כפתורים
        mainBtn = ui.filled("הקלטה");
        mainBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggle(); }
        });
        root.addView(mainBtn, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(56)), 0, 0, 0, 8));
        LinearLayout row = ui.row();
        stopBtn = ui.tonal("עצור ושמור");
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { report(Engine.get().stop(null)); }
        });
        markBtn = ui.tonal("סימנייה");
        markBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mark(); }
        });
        row.addView(stopBtn, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, 0, 4, 0));
        row.addView(markBtn, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 4, 0, 0, 0));
        root.addView(row);

        msg = ui.text("", 15, ui.onSurface, false);
        msg.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), ui.dp(4));
        root.addView(msg);

        keysHelp = ui.text("מקשים: 5 הקלטה/השהיה · # עצירה ושמירה · ✱ סימנייה · תפריט - עוד", 13, ui.onSurfaceVariant, false);
        keysHelp.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), 0);
        root.addView(keysHelp);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
        mainBtn.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        Engine.get().add(this);
        shownState = -1;
        onEngine();
    }

    @Override protected void onPause() {
        Engine.get().remove(this);
        super.onPause();
    }

    @Override public void onEngine() {
        Engine e = Engine.get();
        int st = e.state();
        timer.setText(Fmt.clock(e.elapsedMs()));
        meter.set(st == Engine.RECORDING ? e.level() : 0);
        if (st != shownState) {
            shownState = st;
            switch (st) {
                case Engine.RECORDING:
                    stateText.setText("● מקליט");
                    stateText.setTextColor(ui.error);
                    mainBtn.setText("השהיה");
                    break;
                case Engine.PAUSED:
                    stateText.setText("מושהה");
                    stateText.setTextColor(ui.primary);
                    mainBtn.setText("המשך הקלטה");
                    break;
                case Engine.SAVING:
                    stateText.setText("שומר...");
                    stateText.setTextColor(ui.primary);
                    break;
                default:
                    stateText.setText("מוכן להקלטה");
                    stateText.setTextColor(ui.primary);
                    mainBtn.setText("הקלטה");
            }
            boolean active = e.active();
            stopBtn.setEnabled(active);
            markBtn.setEnabled(active);
            stopBtn.setAlpha(active ? 1f : 0.45f);
            markBtn.setAlpha(active ? 1f : 0.45f);
            mainBtn.setEnabled(st != Engine.SAVING);
            boolean keep = active && Prefs.keepScreen(this);
            if (keep) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            info.setText(infoLine());
        }
        int n = e.marks().size();
        marksText.setText(n == 0 ? "" : n == 1 ? "סימנייה אחת" : n + " סימניות");
        String m = e.message();
        msg.setText(m == null ? "" : m);
        msg.setTextColor(e.messageError() ? ui.error : ui.onSurface);
    }

    /** פורמט, מיקום וזמן שנשאר. */
    private String infoLine() {
        Engine e = Engine.get();
        boolean wav = e.active() ? e.format() == Prefs.FORMAT_WAV : Prefs.format(this) == Prefs.FORMAT_WAV;
        String fmt = wav ? "WAV 16kHz (לתמלול)" : "AAC · " + Prefs.QUALITY_NAMES[Prefs.quality(this)];
        String left = Fmt.remaining(Store.freeBytes(this), Engine.bytesPerSec(this));
        String name = e.active() ? e.fileName() : "";
        return (name.length() > 0 ? name + "\n" : "") + fmt + (left.length() > 0 ? " · מקום להקלטה של " + left : "");
    }

    private void report(String err) {
        if (err != null) Engine.get().setMessage(err, true);
    }

    private void mark() {
        String err = Engine.get().bookmark();
        if (err == null) Toast.makeText(this, "נוספה סימנייה ב-" + Fmt.clock(Engine.get().elapsedMs()), Toast.LENGTH_SHORT).show();
        else report(err);
    }

    private void toggle() {
        Engine e = Engine.get();
        if (e.active()) {
            report(e.toggle(this));
            return;
        }
        if (e.state() == Engine.SAVING) return;
        startRecording(null);
    }

    /** מבקש הרשאות שחסרות, ואז מתחיל דרך השירות הקדמי. */
    void startRecording(String name) {
        if (Build.VERSION.SDK_INT >= 23) {
            List<String> need = new ArrayList<>();
            boolean mic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            if (!mic) need.add(android.Manifest.permission.RECORD_AUDIO);
            if (!Prefs.askedPerm(this)) {
                if (Build.VERSION.SDK_INT <= 28) {
                    addIfMissing(need, android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
                    addIfMissing(need, android.Manifest.permission.READ_EXTERNAL_STORAGE);
                }
                if (Build.VERSION.SDK_INT >= 31) addIfMissing(need, android.Manifest.permission.READ_PHONE_STATE);
                if (Build.VERSION.SDK_INT >= 33) addIfMissing(need, "android.permission.POST_NOTIFICATIONS");
            }
            if (!need.isEmpty()) {
                pendingName = name;
                Prefs.setAskedPerm(this);
                requestPermissions(need.toArray(new String[0]), REQ_PERMS);
                return;
            }
        }
        Engine.get().clearMessage();
        try {
            RecService.start(this, name);
        } catch (Throwable t) {
            Files.log("הפעלת השירות: " + t);
            report("לא הצלחתי להתחיל להקליט: " + t.getMessage());
        }
    }

    private void addIfMissing(List<String> need, String p) {
        if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code != REQ_PERMS) return;
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startRecording(pendingName);
        } else {
            report("בלי הרשאה למיקרופון אי אפשר להקליט. אפשר לאשר בהגדרות המערכת > אפליקציות > מקליט > הרשאות.");
        }
        pendingName = null;
    }

    // ---------- מקשים ----------

    @Override public boolean onKeyDown(int code, KeyEvent ev) {
        switch (code) {
            case KeyEvent.KEYCODE_5:
            case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_RECORD:
                toggle();
                return true;
            case KeyEvent.KEYCODE_POUND:
            case KeyEvent.KEYCODE_MEDIA_STOP:
                report(Engine.get().stop(null));
                return true;
            case KeyEvent.KEYCODE_STAR:
                mark();
                return true;
            case KeyEvent.KEYCODE_MENU:
                menu();
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (Engine.get().active()) Toast.makeText(this, "ההקלטה ממשיכה ברקע", Toast.LENGTH_SHORT).show();
                break;
            default:
                break;
        }
        return super.onKeyDown(code, ev);
    }

    void menu() {
        final String[] items = {"הגדרות", "עזרה ומקשים"};
        ui.choose("תפריט", items, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                else help();
            }
        });
    }

    void help() {
        ui.message("עזרה ומקשים",
                "מסך ההקלטה:\n"
                        + "5 או אישור על הכפתור הראשי - הקלטה, השהיה והמשך\n"
                        + "# - עצירה ושמירה\n"
                        + "✱ - סימנייה במקום הנוכחי\n"
                        + "תפריט - הגדרות ועזרה\n"
                        + "חזור - יציאה; הקלטה ממשיכה ברקע עם התראה (השהה / סימנייה / עצור)\n\n"
                        + "ההקלטות נשמרות ב-" + Store.where(this) + ", ו\"עוזר אישי\" רואה אותן.\n"
                        + "בשיחה נכנסת ההקלטה מושהית וממשיכה אחרי השיחה (אפשר לשנות בהגדרות).", true);
    }

    // ---------- מד עוצמה ----------

    /** פס עוצמה פשוט: מסלול ומילוי בצבע הראשי (אדום כשקרוב לעיוות). */
    static final class Meter extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int normal, hot;
        private final RectF r = new RectF();
        private float level;

        Meter(Context c, Ui ui) {
            super(c);
            track.setColor(ui.surfaceHigh);
            normal = ui.primary;
            hot = ui.error;
            setFocusable(false);
        }

        void set(float v) {
            if (Math.abs(v - level) < 0.01f) return;
            level = v;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth(), rad = h / 2;
            r.set(0, 0, w, h);
            c.drawRoundRect(r, rad, rad, track);
            if (level <= 0) return;
            fill.setColor(level > 0.92f ? hot : normal);
            float len = Math.max(h, w * level);
            // RTL: מתמלא מימין לשמאל
            r.set(w - len, 0, w, h);
            c.drawRoundRect(r, rad, rad, fill);
        }
    }
}
