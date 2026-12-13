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
import android.util.TypedValue;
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
    private TextView mainBtn, stopBtn, markBtn, cancelBtn;
    private Meter meter;
    private int shownState = -1;
    private String pendingName;
    /** המיקוד היה על כפתור שהושבת (למשל בזמן שמירה) - יחזור לכפתור הראשי כשאפשר. */
    private boolean refocusMain;
    /** אורך טקסט השעון שלפיו הותאם גודל הגופן (מ-"00:00" ל-"1:00:00"). */
    private int timerChars = -1;
    /** המסך גלוי (Link: מאנדרואיד 11 אפשר להתחיל הקלטה מהרקע רק כשהמסך שלנו בחזית). */
    static volatile boolean visible;

    @Override protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        Files.initLog(this);
        build();
        Updater.autoCheck(this, ui);
        handle(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handle(i);
    }

    /** Link: העוזר פתח את המסך כדי להתחיל הקלטה (extra "name" - שם אופציונלי). */
    private void handle(Intent i) {
        if (i == null || !Link.ACTION_RECORD.equals(i.getAction())) return;
        String name = i.getStringExtra("name");
        i.setAction(Intent.ACTION_MAIN); // לא להתחיל שוב אחרי סיבוב מסך
        if (!Engine.get().active() && Engine.get().state() != Engine.SAVING) startRecording(name);
    }

    private void build() {
        ui = new Ui(this);
        ui.styleWindow(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        if (Build.VERSION.SDK_INT >= 35) root.setFitsSystemWindows(true);

        // פס עליון
        LinearLayout bar = ui.row();
        TextView title = ui.text("מקליט קול", 20, ui.onSurface, true);
        bar.addView(title, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView recs = ui.chip("הקלטות");
        recs.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ListActivity.open(MainActivity.this, null); }
        });
        bar.addView(recs, ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 8, 0));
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
        // שורה אחת תמיד: במסך צר או בגודל טקסט גדול הגופן מוקטן כדי שהשעון לא יישבר לשתי שורות
        timer.setSingleLine(true);
        timer.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol) timer.post(new Runnable() {
                    @Override public void run() { fitTimer(); }
                });
            }
        });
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
        stopBtn = twoLines(ui.tonal("עצור ושמור"));
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { report(Engine.get().stop(null)); }
        });
        markBtn = twoLines(ui.tonal("סימנייה"));
        markBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mark(); }
        });
        row.addView(stopBtn, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, 0, 4, 0));
        row.addView(markBtn, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 4, 0, 0, 0));
        root.addView(row);
        cancelBtn = ui.tonal("ביטול הקלטה");
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmCancel(); }
        });
        root.addView(cancelBtn, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 8, 0, 0));

        msg = ui.text("", 15, ui.onSurface, false);
        msg.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), ui.dp(4));
        // הודעת "נשמר" - אישור עליה משמיע את ההקלטה האחרונה
        msg.setFocusable(true);
        msg.setClickable(true);
        msg.setBackgroundDrawable(ui.ghost(12));
        msg.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Rec last = Engine.get().last();
                if (last != null && !Engine.get().active()) ListActivity.open(MainActivity.this, last.id);
            }
        });
        root.addView(msg);

        keysHelp = ui.text("מקשים: 5 הקלטה/השהיה · # עצירה ושמירה · ✱ סימנייה · 0 הקלטות · תפריט - עוד", 13, ui.onSurfaceVariant, false);
        keysHelp.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), 0);
        root.addView(keysHelp);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
        mainBtn.requestFocus();
    }

    /** כפתור בחצי רוחב: עד שתי שורות וריפוד צד קטן, כדי ש"עצור ושמור" לא ייחתך במסך צר. */
    private TextView twoLines(TextView b) {
        b.setSingleLine(false);
        b.setMaxLines(2);
        b.setPadding(ui.dp(6), ui.dp(8), ui.dp(6), ui.dp(8));
        return b;
    }

    /** מקטין את גופן השעון כשהטקסט רחב מהשורה (גודל הבסיס: 56 כפול גודל הטקסט שנבחר). */
    private void fitTimer() {
        int w = timer.getWidth() - timer.getPaddingLeft() - timer.getPaddingRight();
        if (w <= 0) return;
        float base = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 56 * ui.scale, getResources().getDisplayMetrics());
        Paint p = new Paint(timer.getPaint());
        p.setTextSize(base);
        float need = p.measureText(timer.getText().toString());
        float px = need > w ? base * w / need * 0.96f : base;
        if (Math.abs(px - timer.getTextSize()) > 0.5f) timer.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
    }

    @Override protected void onResume() {
        super.onResume();
        Engine.get().add(this);
        visible = true;
        shownState = -1;
        onEngine();
    }

    @Override protected void onPause() {
        Engine.get().remove(this);
        visible = false;
        super.onPause();
    }

    @Override public void onEngine() {
        Engine e = Engine.get();
        int st = e.state();
        View f = getCurrentFocus();
        String clock = Fmt.clock(e.elapsedMs());
        timer.setText(clock);
        if (clock.length() != timerChars) {
            timerChars = clock.length();
            fitTimer();
        }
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
            cancelBtn.setEnabled(active);
            cancelBtn.setAlpha(active ? 1f : 0.45f);
            markBtn.setEnabled(active);
            stopBtn.setAlpha(active ? 1f : 0.45f);
            markBtn.setAlpha(active ? 1f : 0.45f);
            // כפתור מושבת לא עוצר את החצים (באנדרואיד ישן אפשר היה לעמוד עליו בלי שיקרה כלום)
            stopBtn.setFocusable(active);
            cancelBtn.setFocusable(active);
            markBtn.setFocusable(active);
            mainBtn.setEnabled(st != Engine.SAVING);
            boolean keep = active && Prefs.keepScreen(this);
            if (keep) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            info.setText(infoLine());
        }
        int n = e.marks().size();
        marksText.setText(n == 0 ? "" : n == 1 ? "סימנייה אחת" : n + " סימניות");
        String m = e.message();
        // שורת ההודעה ריקה = מוסתרת (אחרת מוצגת כריבוע ריק כשמקבלת מיקוד)
        boolean has = m != null && m.length() > 0;
        // אישור על ההודעה משמיע רק כשהיא על ההקלטה שנשמרה עכשיו; אחרת היא לא עוצרת את המיקוד
        Rec last = e.last();
        boolean playable = has && !e.active() && last != null && m.contains("נשמר: " + last.title());
        msg.setVisibility(has ? View.VISIBLE : View.GONE);
        msg.setText(has ? (playable ? m + "\nאישור כאן - השמעה" : m) : "");
        msg.setTextColor(e.messageError() ? ui.error : ui.onSurface);
        msg.setFocusable(playable);
        // המיקוד היה על כפתור שהושבת או על הודעה שנעלמה - חוזר לכפתור הראשי (ולא קופץ לראש המסך)
        if ((f == mainBtn || f == stopBtn || f == markBtn || f == cancelBtn || f == msg)
                && (!f.isEnabled() || !f.isFocusable() || f.getVisibility() != View.VISIBLE)) refocusMain = true;
        if (refocusMain && mainBtn.isEnabled()) {
            refocusMain = false;
            if (getCurrentFocus() != mainBtn) mainBtn.requestFocus();
        }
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
        String err = RecService.start(this, name);
        if (err != null) report(err);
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
            case KeyEvent.KEYCODE_0:
                ListActivity.open(this, null);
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

    /** ביטול הקלטה: מוחק אותה. עם אישור (אישור משמאל, חזרה מימין). */
    void confirmCancel() {
        if (!Engine.get().active()) return;
        ui.confirm("ביטול הקלטה", "ההקלטה שנעשתה עד עכשיו (" + Fmt.clock(Engine.get().elapsedMs())
                + ") תימחק ולא תישמר. אי אפשר לשחזר.", "מחק", "חזרה", new Runnable() {
            @Override public void run() { report(Engine.get().cancel()); }
        }, null);
    }

    void menu() {
        final String[] items = {"ההקלטות", "הגדרות", "עזרה ומקשים"};
        ui.choose("תפריט", items, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) ListActivity.open(MainActivity.this, null);
                else if (i == 1) startActivity(new Intent(MainActivity.this, SettingsActivity.class));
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
                        + "0 - רשימת ההקלטות\n"
                        + "תפריט - הגדרות ועזרה\n"
                        + "חזור - יציאה; הקלטה ממשיכה ברקע עם התראה (השהה / סימנייה / עצור)\n\n"
                        + "רשימת ההקלטות:\n"
                        + "אישור - השמעה · תפריט או לחיצה ארוכה - שינוי שם, שיתוף, מחיקה, פרטים\n"
                        + "5 השמעה/השהיה · 4 / 6 - עשר שניות אחורה / קדימה\n"
                        + "1 / 3 - סימנייה קודמת / הבאה · # עצירת ההשמעה · מחיקה - מחיקת ההקלטה\n"
                        + "הקלטות המקליט המקורי (/sdcard/recordings) מופיעות בסוף הרשימה, לקריאה בלבד, ואפשר לייבא אותן.\n\n"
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
