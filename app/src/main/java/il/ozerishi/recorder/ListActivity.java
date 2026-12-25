package il.ozerishi.recorder;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * רשימת ההקלטות ונגן. ההקלטות שלנו (משך, תאריך עברי ולועזי, גודל), ומתחתן - של המקליט המקורי (קריאה בלבד, עם ייבוא).
 * אישור על שורה - השמעה. תפריט / לחיצה ארוכה - פעולות (מחיקה, שינוי שם, שיתוף, פרטים).
 * מקשים בהשמעה: 5 השמעה/השהיה, 4/6 עשר שניות אחורה/קדימה, 1/3 סימנייה קודמת/הבאה, # עצירה, מחיקה - מחיקת השורה.
 */
public class ListActivity extends Activity implements Engine.Listener {
    static final String EXTRA_PLAY_ID = "play_id";
    /** איזה חלון: HUB - שני כפתורים (הקלטות מהמכשיר / הקלטות שיחה), DEVICE או CALLS - הרשימה עצמה. */
    static final String EXTRA_KIND = "kind";
    static final int HUB = 0, DEVICE = 1, CALLS = 2;
    private static final int REQ_CONTACTS = 5;
    private int kind;
    private TextView keysHint;

    private final Handler main = new Handler(Looper.getMainLooper());
    Ui ui;
    private LinearLayout list;
    private TextView header;
    // נגן
    private LinearLayout playerCard;
    private TextView pName, pTime, pMarks;
    private TextView playBtn;
    private SeekBar seek;
    private MediaPlayer player;
    private Rec playing;
    private List<Long> playingMarks = new ArrayList<>();
    private boolean userSeeking;
    private int shownState = -1;
    private String playOnLoad;
    private volatile int loadGen;
    /** העוזר מציע תמלול (OzerLink - ממתין לחוזה בעוזר, כרגע תמיד false). */
    private volatile boolean canTranscribe;

    @Override protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        playOnLoad = getIntent().getStringExtra(EXTRA_PLAY_ID);
        kind = getIntent().getIntExtra(EXTRA_KIND, HUB);
        if (playOnLoad != null) kind = DEVICE;
        build();
        // הקלטות שיחה: הרשאה לקרוא את ההקלטות של החייגן, ולאנשי הקשר - שם במקום המספר
        if (kind == CALLS && b == null && Build.VERSION.SDK_INT >= 23) {
            List<String> need = new ArrayList<>();
            if (!CallRec.canRead(this)) need.add(CallRec.readPermission());
            if (!Names.canReadContacts(this)) need.add(android.Manifest.permission.READ_CONTACTS);
            if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_CONTACTS);
        }
    }

    private void build() {
        ui = new Ui(this);
        ui.styleWindow(this);
        LinearLayout root = ui.column();
        root.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(16));
        if (Build.VERSION.SDK_INT >= 35) root.setFitsSystemWindows(true);
        header = ui.text(title(-1), 22, ui.onSurface, true);
        header.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(8));
        root.addView(header);

        playerCard = ui.card(ui.surfaceContainer);
        playerCard.setVisibility(View.GONE);
        pName = ui.text("", 17, ui.onSurface, true);
        playerCard.addView(pName);
        pTime = ui.text("", 15, ui.onSurfaceVariant, false);
        playerCard.addView(pTime);
        seek = new SeekBar(this);
        seek.setFocusable(true);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser && player != null) {
                    seekTo(p);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) { userSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { userSeeking = false; }
        });
        playerCard.addView(seek, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 6, 0, 6));
        LinearLayout r1 = ui.row();
        TextView back = compact(ui.tonal("10- שנ'"));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { skip(-10000); }
        });
        playBtn = compact(ui.filled("השהיה"));
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playPause(); }
        });
        TextView fwd = compact(ui.tonal("10+ שנ'"));
        fwd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { skip(10000); }
        });
        r1.addView(back, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, 0, 4, 0));
        r1.addView(playBtn, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 4, 0, 4, 0));
        r1.addView(fwd, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 4, 0, 0, 0));
        playerCard.addView(r1);
        LinearLayout r2 = ui.row();
        TextView prevMark = compact(ui.tonal("סימנייה קודמת"));
        prevMark.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { jumpMark(false); }
        });
        TextView nextMark = compact(ui.tonal("סימנייה הבאה"));
        nextMark.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { jumpMark(true); }
        });
        TextView stop = compact(ui.tonal("סגירה"));
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopPlay(); }
        });
        r2.addView(prevMark, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, 8, 4, 0));
        r2.addView(nextMark, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 4, 8, 4, 0));
        r2.addView(stop, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 4, 8, 0, 0));
        playerCard.addView(r2);
        pMarks = ui.text("", 13, ui.onSurfaceVariant, false);
        pMarks.setPadding(0, ui.dp(6), 0, 0);
        playerCard.addView(pMarks);
        root.addView(playerCard, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 4, 0, 4, 8));

        list = ui.column();
        root.addView(list);
        TextView keys = ui.text("מקשים: אישור - השמעה · תפריט - פעולות · 5 השמעה/השהיה · 4/6 עשר שניות · 1/3 סימניות · # עצירה",
                13, ui.onSurfaceVariant, false);
        keys.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), 0);
        if (kind == HUB) keys.setVisibility(View.GONE);
        keysHint = keys;
        root.addView(keys);
        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    /** סיום תמלול בעוזר (כשהרשימה פתוחה): מציג את התוצאה. */
    private final BroadcastReceiver transcribed = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            showTranscript(i.getStringExtra("path"), i.getBooleanExtra("ok", false),
                    i.getStringExtra("text"), i.getStringExtra("out"), i.getStringExtra("error"));
        }
    };
    private boolean receiving;

    private void listenTranscribed() {
        if (receiving) return;
        try {
            IntentFilter f = new IntentFilter(OzerLink.ACTION_TRANSCRIBED);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(transcribed, f, OzerLink.PERMISSION, null, Context.RECEIVER_EXPORTED);
            else registerReceiver(transcribed, f, OzerLink.PERMISSION, null);
            receiving = true;
        } catch (Throwable t) {
            Files.log("receiver תמלול: " + t);
        }
    }

    private void showTranscript(String path, boolean ok, String text, String out, String error) {
        if (isFinishing()) return;
        String name = path == null ? "" : new java.io.File(path).getName();
        if (!ok) {
            ui.message("תמלול נכשל", (name.length() > 0 ? name + "\n" : "") + (error != null ? error : "התמלול לא הצליח."));
            return;
        }
        String body = text == null || text.length() == 0 ? "לא זוהה דיבור." : text;
        ui.message("התמלול מוכן" + (name.length() > 0 ? ": " + name : ""),
                body + (out != null && out.length() > 0 ? "\n\nהטקסט המלא נשמר ב:\n" + out : ""));
    }

    @Override protected void onResume() {
        super.onResume();
        Engine.get().add(this);
        listenTranscribed();
        shownState = Engine.get().state();
        load();
    }

    @Override protected void onPause() {
        Engine.get().remove(this);
        super.onPause();
    }

    @Override protected void onStop() {
        stopPlay();
        if (receiving) {
            try { unregisterReceiver(transcribed); } catch (Throwable ignored) { }
            receiving = false;
        }
        super.onStop();
    }

    /** הקלטה חדשה נשמרה בזמן שהמסך פתוח - מרעננים. */
    @Override public void onEngine() {
        int st = Engine.get().state();
        if (st == Engine.IDLE && shownState == Engine.SAVING) load();
        shownState = st;
    }

    // ---------- טעינה ----------

    void load() {
        final int gen = ++loadGen;
        if (list.getChildCount() == 0) {
            TextView t = ui.text("טוען...", 15, ui.onSurfaceVariant, false);
            t.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
            list.addView(t);
        }
        final android.content.Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Rec> own = Store.own(app);
                canTranscribe = OzerLink.canTranscribe(app);
                final List<Rec> stock = Prefs.showStock(app) ? Store.stock(app) : new ArrayList<Rec>();
                final List<Rec> calls = CallRec.all(app);
                Names.fill(app, own, calls, stock);
                main.post(new Runnable() {
                    @Override public void run() {
                        if (gen != loadGen || isFinishing()) return;
                        show(own, calls, stock);
                        List<Rec> rest = new ArrayList<>(calls);
                        rest.addAll(stock);
                        fillDurations(gen, own, rest);
                    }
                });
            }
        }, "list-load").start();
    }

    /** המשך בתג שבצד השורה (גודל ופורמט - ב"פרטים"). */
    private static String details(Rec r) {
        return r.durationMs >= 0 ? Fmt.clock(r.durationMs) : "--:--";
    }

    private final java.util.Map<String, TextView> detailViews = new java.util.HashMap<>();

    private void show(List<Rec> own, List<Rec> calls, List<Rec> stock) {
        // לפני הבנייה מחדש: על איזו שורה עמד המיקוד, כדי לחזור אליה (או לשכנה שלה אחרי מחיקה)
        View f = getCurrentFocus();
        boolean inList = f == null || f == list || inside(f, list);
        String focusId = f != null && f.getTag() instanceof Rec ? ((Rec) f.getTag()).id : null;
        int focusIdx = f != null && f.getParent() == list ? list.indexOfChild(f) : -1;
        list.removeAllViews();
        detailViews.clear();
        if (kind == HUB) {
            showHub(own.size(), calls.size(), stock.size(), f);
            return;
        }
        if (kind == CALLS) {
            // חלון הקלטות השיחה: רק השיחות
            own = new ArrayList<>();
            stock = new ArrayList<>();
        } else {
            calls = new ArrayList<>();
        }
        header.setText(title(kind == CALLS ? calls.size() : own.size()));
        View first = null;
        if (kind == CALLS && calls.isEmpty()) {
            TextView t = ui.text("אין הקלטות שיחה.\n" + (CallRec.canRead(this)
                            ? "אם החייגן של הטלפון מקליט שיחות, אפשר לבחור את התיקייה שלו בהגדרות, תחת \"הקלטות של החייגן\"."
                            : "כדי להציג הקלטות של החייגן צריך לאשר למקליט גישה לקובצי שמע, בהגדרות המערכת > אפליקציות > מקליט קול > הרשאות."),
                    15, ui.onSurfaceVariant, false);
            t.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
            list.addView(t);
        }
        if (kind == DEVICE && own.isEmpty()) {
            TextView t = ui.text("אין עדיין הקלטות. חזור ולחץ 5 כדי להקליט.", 15, ui.onSurfaceVariant, false);
            t.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
            list.addView(t);
        }
        for (Rec r : own) {
            View v = row(r);
            if (first == null) first = v;
        }
        // הקלטות שיחה (שלנו, ושל החייגן לקריאה בלבד) - בחלון משלהן
        for (Rec r : calls) {
            View v = row(r);
            if (first == null) first = v;
        }
        if (!stock.isEmpty()) {
            list.addView(ui.section("מהמקליט המקורי (" + stock.size() + ") - קריאה בלבד"));
            for (Rec r : stock) {
                View v = row(r);
                if (first == null) first = v;
            }
        }
        if (playOnLoad != null) {
            String id = playOnLoad;
            playOnLoad = null;
            for (Rec r : own) {
                if (r.id.equals(id)) {
                    play(r);
                    return;
                }
            }
        }
        if (first == null || !inList) return;
        View target = focusId != null ? rowOf(focusId) : null;
        if (target == null && focusIdx >= 0) target = rowNear(focusIdx);
        (target != null ? target : first).requestFocus();
    }

    /** כותרת החלון; n < 0 - בלי מספר. */
    private String title(int n) {
        String t = kind == CALLS ? "הקלטות שיחה" : kind == DEVICE ? "הקלטות מהמכשיר" : "ההקלטות";
        return n > 0 ? t + " (" + n + ")" : t;
    }

    /** החלון הראשי של ההקלטות: שני כפתורים גדולים, כל אחד פותח חלון משלו. */
    private void showHub(int device, int calls, int stock, View oldFocus) {
        header.setText(title(-1));
        TextView a = hubButton("הקלטות מהמכשיר", count(device) + (stock > 0 ? " · ועוד " + stock + " מהמקליט המקורי" : ""), DEVICE);
        hubButton("הקלטות שיחה", count(calls), CALLS);
        boolean wasOnHub = oldFocus != null && oldFocus.getTag() instanceof Integer;
        View back = wasOnHub ? list.findViewWithTag(oldFocus.getTag()) : null;
        (back != null ? back : a).requestFocus();
    }

    private static String count(int n) {
        return n == 0 ? "אין הקלטות" : n == 1 ? "הקלטה אחת" : n + " הקלטות";
    }

    private TextView hubButton(String title, String sub, final int k) {
        // הכותרת גדולה ומודגשת, ומתחתיה בקטן - כמה הקלטות יש
        android.text.SpannableString txt = new android.text.SpannableString(title + "\n" + sub);
        txt.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, title.length(), 0);
        txt.setSpan(new android.text.style.RelativeSizeSpan(0.75f), title.length() + 1, txt.length(), 0);
        TextView b = ui.tonal(txt);
        b.setTypeface(android.graphics.Typeface.DEFAULT);
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 19 * ui.scale);
        b.setMinHeight(ui.dp(84));
        b.setSingleLine(false);
        b.setGravity(Gravity.CENTER);
        b.setTag(k);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(ListActivity.this, ListActivity.class).putExtra(EXTRA_KIND, k));
            }
        });
        list.addView(b, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 4, 6, 4, 6));
        return b;
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == REQ_CONTACTS) load();
    }

    private static boolean inside(View v, View parent) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == parent) return true;
        return false;
    }

    /** השורה של ההקלטה (לפי המזהה), או null. */
    private View rowOf(String id) {
        for (int i = 0; i < list.getChildCount(); i++) {
            View v = list.getChildAt(i);
            if (v.getTag() instanceof Rec && ((Rec) v.getTag()).id.equals(id)) return v;
        }
        return null;
    }

    /** השורה במקום idx, ואם אין שם שורה (נמחקה האחרונה, כותרת מקטע) - הקרובה לפניה ואחריה. */
    private View rowNear(int idx) {
        int n = list.getChildCount();
        for (int i = Math.min(idx, n - 1); i >= 0; i--) if (list.getChildAt(i).getTag() instanceof Rec) return list.getChildAt(i);
        for (int i = Math.max(0, idx); i < n; i++) if (list.getChildAt(i).getTag() instanceof Rec) return list.getChildAt(i);
        return null;
    }

    private View row(final Rec r) {
        LinearLayout v = ui.column();
        v.setFocusable(true);
        v.setClickable(true);
        v.setLongClickable(true);
        v.setBackgroundDrawable(ui.ghost(16));
        v.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        v.setTag(r);
        // שורה נקייה: שם ותאריך קצר מימין, משך בתג משמאל. גודל, פורמט ותאריך עברי - ב"פרטים".
        LinearLayout line = ui.row();
        if (android.os.Build.VERSION.SDK_INT >= 17) line.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout texts = ui.column();
        // שורה ראשונה מודגשת ושנייה קטנה (Names): בשיחה - איש הקשר/המספר ומתחת התאריך;
        // בהקלטה מהמכשיר - התאריך (עברי/לועזי לפי ההגדרות) ומתחת שם ההקלטה
        TextView name = ui.text(r.line1 != null ? r.line1 : r.title(), 17, ui.onSurface, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name);
        TextView second = ui.text(r.line2 != null ? r.line2 : Fmt.shortDate(r.date, System.currentTimeMillis()), 14, ui.onSurfaceVariant, false);
        second.setSingleLine(true);
        second.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(second);
        TextView d = ui.text(details(r), 15, ui.onPrimaryContainer, true);
        d.setSingleLine(true);
        d.setGravity(android.view.Gravity.CENTER);
        d.setBackgroundDrawable(ui.shape(ui.primaryContainer, 12));
        d.setPadding(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(3));
        detailViews.put(r.id, d);
        LinearLayout.LayoutParams tl = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        LinearLayout.LayoutParams dl = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dl.setMargins(ui.dp(8), 0, ui.dp(8), 0);
        if (android.os.Build.VERSION.SDK_INT >= 17) {
            line.addView(texts, tl);
            line.addView(d, dl);
        } else {
            line.addView(d, dl);
            line.addView(texts, tl);
        }
        v.addView(line, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { play(r); }
        });
        v.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View x) {
                actions(r);
                return true;
            }
        });
        list.addView(v, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return v;
    }

    /** משך להקלטות שעוד לא ידוע (MediaMetadataRetriever, ברקע), ושמירה ב-Meta. */
    private void fillDurations(final int gen, List<Rec> own, List<Rec> stock) {
        final List<Rec> todo = new ArrayList<>();
        for (Rec r : own) if (r.durationMs < 0) todo.add(r);
        for (Rec r : stock) if (r.durationMs < 0) todo.add(r);
        if (todo.isEmpty()) return;
        final android.content.Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                for (final Rec r : todo) {
                    if (gen != loadGen) return;
                    final long d = durationOf(app, r);
                    if (d < 0) continue;
                    r.durationMs = d;
                    Meta.put(app, r.id, d, null);
                    main.post(new Runnable() {
                        @Override public void run() {
                            TextView t = detailViews.get(r.id);
                            if (t != null && gen == loadGen) t.setText(details(r));
                        }
                    });
                }
            }
        }, "durations").start();
    }

    static long durationOf(android.content.Context c, Rec r) {
        if ("wav".equals(r.ext())) return Wav.durationMs(r.size, WavTrack.RATE, 1, 16);
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            if (r.uri != null) m.setDataSource(c, r.uri);
            else m.setDataSource(r.file.getAbsolutePath());
            String s = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return s == null ? -1 : Long.parseLong(s);
        } catch (Throwable t) {
            return -1;
        } finally {
            try {
                m.release();
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------- השמעה ----------

    void play(Rec r) {
        stopPlay();
        MediaPlayer p = new MediaPlayer();
        try {
            if (r.uri != null) p.setDataSource(this, r.uri);
            else p.setDataSource(r.file.getAbsolutePath());
            p.prepare();
        } catch (Throwable t) {
            p.release();
            Files.log("השמעה: " + t);
            ui.message("השמעה", "לא הצלחתי להשמיע את הקובץ.");
            return;
        }
        p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override public void onCompletion(MediaPlayer mp) {
                playBtn.setText("השמעה");
                tick();
            }
        });
        player = p;
        playing = r;
        playingMarks = Meta.marks(this, r.id);
        int dur = p.getDuration();
        if (dur > 0 && r.durationMs < 0) {
            r.durationMs = dur;
            Meta.put(this, r.id, dur, null);
        }
        seek.setMax(Math.max(1, dur));
        seek.setProgress(0);
        pName.setText(r.title());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < playingMarks.size(); i++) sb.append(i == 0 ? "סימניות: " : ", ").append(Fmt.clock(playingMarks.get(i)));
        pMarks.setText(sb.length() == 0 ? "אין סימניות" : sb.toString());
        playerCard.setVisibility(View.VISIBLE);
        p.start();
        playBtn.setText("השהיה");
        playBtn.requestFocus();
        tick();
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() { tick(); }
    };

    private void tick() {
        main.removeCallbacks(ticker);
        if (player == null) return;
        int pos, dur;
        try {
            pos = player.getCurrentPosition();
            dur = player.getDuration();
        } catch (Throwable t) {
            return;
        }
        if (!userSeeking) seek.setProgress(pos);
        pTime.setText(Fmt.clock(pos) + " / " + Fmt.clock(dur) + (player.isPlaying() ? "" : " · מושהה"));
        if (player.isPlaying()) main.postDelayed(ticker, 250);
    }

    void playPause() {
        if (player == null) {
            View f = getCurrentFocus();
            if (f != null && f.getTag() instanceof Rec) play((Rec) f.getTag());
            return;
        }
        if (player.isPlaying()) {
            player.pause();
            playBtn.setText("השמעה");
        } else {
            player.start();
            playBtn.setText("השהיה");
        }
        tick();
    }

    private void seekTo(int ms) {
        if (player == null) return;
        int dur = player.getDuration();
        player.seekTo(Math.max(0, Math.min(ms, Math.max(0, dur - 200))));
        tick();
    }

    void skip(int deltaMs) {
        if (player == null) return;
        seekTo(player.getCurrentPosition() + deltaMs);
    }

    /** קפיצה לסימנייה הבאה/הקודמת (קודמת = יותר משנייה וחצי לפני המקום הנוכחי). */
    void jumpMark(boolean next) {
        if (player == null) return;
        if (playingMarks.isEmpty()) {
            Toast.makeText(this, "אין סימניות בהקלטה הזו", Toast.LENGTH_SHORT).show();
            return;
        }
        int pos = player.getCurrentPosition();
        long target = -1;
        if (next) {
            for (long m : playingMarks) if (m > pos + 500) { target = m; break; }
        } else {
            for (long m : playingMarks) if (m < pos - 1500) target = m;
            if (target < 0) target = 0;
        }
        if (target < 0) {
            Toast.makeText(this, "זו הסימנייה האחרונה", Toast.LENGTH_SHORT).show();
            return;
        }
        seekTo((int) target);
    }

    void stopPlay() {
        // סגירת הנגן כשהמיקוד בתוכו: המיקוד חוזר לשורה שהושמעה (ולא קופץ למקום אקראי)
        View f = getCurrentFocus();
        View back = f != null && playerCard != null && playing != null && inside(f, playerCard) ? rowOf(playing.id) : null;
        main.removeCallbacks(ticker);
        if (player != null) {
            try {
                player.stop();
            } catch (Throwable ignored) {
            }
            player.release();
            player = null;
        }
        playing = null;
        if (playerCard != null) playerCard.setVisibility(View.GONE);
        if (back != null) back.requestFocus();
    }

    // ---------- פעולות ----------

    void actions(final Rec r) {
        final List<String> items = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        // סדר (מהמשתמש): מחיקה, שינוי שם, שיתוף, פרטים (השמעה - באישור על השורה)
        if (r.stock) {
            items.add("ייבוא להקלטות שלי");
            acts.add(new Runnable() { @Override public void run() { importStock(r); } });
        } else {
            items.add("מחיקה");
            acts.add(new Runnable() { @Override public void run() { delete(r); } });
            items.add("שינוי שם");
            acts.add(new Runnable() { @Override public void run() { rename(r); } });
        }
        items.add("שיתוף");
        acts.add(new Runnable() { @Override public void run() { share(r); } });
        items.add("פרטים");
        acts.add(new Runnable() { @Override public void run() { details(r, true); } });
        extraActions(r, items, acts);
        ui.choose(r.title(), items.toArray(new String[0]), -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) { acts.get(i).run(); }
        });
    }

    /** כפתור צר במסך קטן: שתי שורות, ריפוד קטן, בלי חיתוך. */
    private TextView compact(TextView b) {
        b.setSingleLine(false);
        b.setMaxLines(2);
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
        b.setPadding(ui.dp(3), ui.dp(6), ui.dp(3), ui.dp(6));
        return b;
    }

    /** פעולות נוספות (למשל "תמלל" כשהעוזר מציע תמלול). */
    void extraActions(final Rec r, List<String> items, List<Runnable> acts) {
        // "תמלל" - רק כשהעוזר מציע תמלול (info.transcribe). הקלטות המקליט המקורי (AMR) לא נשלחות.
        if (canTranscribe && !r.stock) {
            items.add("תמלל");
            acts.add(new Runnable() {
                @Override public void run() { transcribe(r); }
            });
        }
    }

    /** תמלול בעוזר: אם כבר מוכן - מציג; אחרת שולח לתור. הקריאות לעוזר ברקע. */
    void transcribe(final Rec r) {
        final String path = r.path();
        if (path.length() == 0) {
            ui.message("תמלול", "אי אפשר לתמלל את ההקלטה הזו כרגע: היא שמורה דרך המערכת (אנדרואיד 10 ומעלה) ואין לה נתיב קובץ שהעוזר יכול לקרוא.");
            return;
        }
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                Bundle t = OzerLink.transcript(app, path);
                final Bundle res = t.getBoolean("ok", false) && t.getBoolean("ready", false) ? t : OzerLink.transcribe(app, path);
                final boolean ready = res == t;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        if (!res.getBoolean("ok", false)) {
                            String e = res.getString("error");
                            ui.message("תמלול", e != null ? e : "השליחה לעוזר נכשלה.");
                        } else if (ready) {
                            showTranscript(path, true, res.getString("text"), res.getString("out"), null);
                        } else {
                            int q = res.getInt("queued", 0);
                            ui.message("תמלול", "נשלח לתמלול בעוזר" + (q > 0 ? " (" + q + " לפניו בתור)" : "")
                                    + ".\nהתמלול ייקח בערך כמו אורך ההקלטה. התוצאה תופיע בעוזר, תישמר ב:\n" + res.getString("out")
                                    + "\nואם הרשימה פתוחה, היא תוצג גם כאן.");
                        }
                    }
                });
            }
        }, "transcribe").start();
    }

    void rename(final Rec r) {
        ui.input("שינוי שם", r.title(), new Ui.OnText() {
            @Override public void onText(String text) {
                if (playing != null && playing.id.equals(r.id)) stopPlay();
                String err = Store.rename(ListActivity.this, r, text);
                if (err != null) ui.message("שינוי שם", err);
                else if (!Fmt.cleanName(text).equals(r.title())) Toast.makeText(ListActivity.this, "השם שונה", Toast.LENGTH_SHORT).show();
                load();
            }
        });
    }

    void delete(final Rec r) {
        ui.confirm("מחיקה", "למחוק את \"" + r.title() + "\"?\nאי אפשר לבטל את המחיקה.", "מחק", "ביטול", new Runnable() {
            @Override public void run() {
                if (playing != null && playing.id.equals(r.id)) stopPlay();
                String err = Store.delete(ListActivity.this, r);
                if (err != null) ui.message("מחיקה", err);
                else Toast.makeText(ListActivity.this, "נמחק", Toast.LENGTH_SHORT).show();
                load();
            }
        }, null);
    }

    void share(final Rec r) {
        Store.shareUri(this, r, new Store.OnUri() {
            @Override public void uri(Uri u) {
                if (u == null && Build.VERSION.SDK_INT < 24 && r.file != null) u = Uri.fromFile(r.file);
                if (u == null) {
                    ui.message("שיתוף", "לא הצלחתי להכין את הקובץ לשיתוף.");
                    return;
                }
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType(r.mime());
                i.putExtra(Intent.EXTRA_STREAM, u);
                i.putExtra(Intent.EXTRA_SUBJECT, r.title());
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivity(Intent.createChooser(i, "שיתוף הקלטה"));
                } catch (Throwable t) {
                    ui.message("שיתוף", "אין אפליקציה לשיתוף.");
                }
            }
        });
    }

    void importStock(final Rec r) {
        final android.content.Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                try {
                    Rec made = Store.importStock(app, r);
                    msg = "יובא: " + made.title();
                } catch (Throwable t) {
                    Files.log("ייבוא: " + t);
                    msg = "הייבוא נכשל: " + t.getMessage();
                }
                final String m = msg;
                main.post(new Runnable() {
                    @Override public void run() {
                        Toast.makeText(ListActivity.this, m, Toast.LENGTH_LONG).show();
                        load();
                    }
                });
            }
        }, "import").start();
    }

    void details(Rec r, boolean show) {
        List<Long> marks = Meta.marks(this, r.id);
        StringBuilder sb = new StringBuilder();
        sb.append("שם: ").append(r.name).append('\n');
        sb.append("תאריך: ").append(Fmt.date(r.date)).append('\n');
        if (r.durationMs >= 0) sb.append("משך: ").append(Fmt.clock(r.durationMs)).append('\n');
        sb.append("גודל: ").append(Fmt.size(r.size)).append('\n');
        sb.append("מיקום: ").append(r.file != null ? r.file.getAbsolutePath() : String.valueOf(r.uri)).append('\n');
        if (r.stock) sb.append("מהמקליט המקורי - קריאה בלבד\n");
        if (!marks.isEmpty()) {
            sb.append("סימניות:");
            for (long m : marks) sb.append(' ').append(Fmt.clock(m));
        }
        ui.message("פרטים", sb.toString().trim());
    }

    // ---------- מקשים ----------

    private Rec focused() {
        View f = getCurrentFocus();
        return f != null && f.getTag() instanceof Rec ? (Rec) f.getTag() : null;
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (kind == HUB) return super.onKeyDown(code, e);
        switch (code) {
            case KeyEvent.KEYCODE_5:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                playPause();
                return true;
            case KeyEvent.KEYCODE_4:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                skip(-10000);
                return true;
            case KeyEvent.KEYCODE_6:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                skip(10000);
                return true;
            case KeyEvent.KEYCODE_1:
                jumpMark(false);
                return true;
            case KeyEvent.KEYCODE_3:
                jumpMark(true);
                return true;
            case KeyEvent.KEYCODE_POUND:
            case KeyEvent.KEYCODE_MEDIA_STOP:
                stopPlay();
                return true;
            case KeyEvent.KEYCODE_MENU: {
                Rec r = focused();
                if (r == null) r = playing;
                if (r != null) actions(r);
                else Toast.makeText(this, list.getChildCount() > 0 && rowNear(0) != null
                        ? "עמוד על הקלטה ברשימה ואז לחץ תפריט" : "אין הקלטות", Toast.LENGTH_SHORT).show();
                return true;
            }
            case KeyEvent.KEYCODE_DEL:
            case KeyEvent.KEYCODE_CLEAR:
            case KeyEvent.KEYCODE_FORWARD_DEL: {
                Rec r = focused();
                if (r != null && !r.stock) {
                    delete(r);
                    return true;
                }
                break;
            }
            default:
                break;
        }
        return super.onKeyDown(code, e);
    }

    /** בלי playId - החלון עם שני הכפתורים; עם playId - ישר לרשימת ההקלטות מהמכשיר, ומשמיעים אותה. */
    static void open(Activity a, String playId) {
        Intent i = new Intent(a, ListActivity.class);
        if (playId != null) i.putExtra(EXTRA_PLAY_ID, playId).putExtra(EXTRA_KIND, DEVICE);
        a.startActivity(i);
    }

    @SuppressWarnings("unused")
    private static int gravityStart() {
        return Gravity.START;
    }
}
