package il.ozerishi.recorder;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** הגדרות: הקלטה, מראה, עדכונים ואודות. שורה = כותרת + ערך נוכחי; אישור פותח בחירה. */
public class SettingsActivity extends Activity {
    /** בחירת קובץ גיבוי בבוחר הקבצים של המערכת. */
    private static final int REQ_RESTORE_FILE = 10;
    private static final int REQ_DIALER_DIR = 11;
    Ui ui;
    LinearLayout list;

    @Override protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        build();
        // אחרי recreate (שינוי צבע, מצב או גודל טקסט) - המיקוד חוזר לשורה שבה עמדנו
        if (b != null) focusAt(b.getInt(FOCUS, -1));
    }

    private static final String FOCUS = "focus_row";

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(FOCUS, focusIndex());
    }

    /** מקום השורה שבמיקוד בתוך הרשימה, או -1. */
    private int focusIndex() {
        View f = getCurrentFocus();
        return f != null && list != null && f.getParent() == list ? list.indexOfChild(f) : -1;
    }

    private void focusAt(int i) {
        if (i < 0 || list == null || i >= list.getChildCount()) return;
        View v = list.getChildAt(i);
        if (v.isFocusable()) v.requestFocus();
    }

    void build() {
        ui = new Ui(this);
        ui.styleWindow(this);
        list = ui.column();
        list.setPadding(0, ui.dp(8), 0, ui.dp(16));
        if (Build.VERSION.SDK_INT >= 35) list.setFitsSystemWindows(true);
        TextView title = ui.text("הגדרות", 22, ui.onSurface, true);
        title.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(4));
        list.addView(title);
        fill();
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        setContentView(sv);
    }

    /** בונה מחדש אחרי שינוי מראה (צבע, מצב, גודל). */
    void rebuild() {
        int i = focusIndex();
        build();
        focusAt(i);
    }

    void fill() {
        list.addView(ui.section("הקלטה"));
        row("פורמט", Prefs.FORMAT_NAMES[Prefs.format(this)], new Runnable() {
            @Override public void run() {
                ui.choose("פורמט ההקלטה", Prefs.FORMAT_NAMES, Prefs.format(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        Prefs.setFormat(SettingsActivity.this, i);
                        rebuild();
                    }
                });
            }
        });
        row("איכות AAC", Prefs.QUALITY_NAMES[Prefs.quality(this)], new Runnable() {
            @Override public void run() {
                ui.choose("איכות AAC", Prefs.QUALITY_NAMES, Prefs.quality(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        Prefs.setQuality(SettingsActivity.this, i);
                        rebuild();
                    }
                });
            }
        });
        row("בשיחה בזמן הקלטה", Prefs.CALL_NAMES[Prefs.onCall(this)]
                + (Build.VERSION.SDK_INT >= 31 ? "\n(באנדרואיד 12 ומעלה צריך הרשאת \"טלפון\" כדי לזהות שיחות)" : ""), new Runnable() {
            @Override public void run() {
                ui.choose("בשיחה בזמן הקלטה", Prefs.CALL_NAMES, Prefs.onCall(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        Prefs.setOnCall(SettingsActivity.this, i);
                        if (Build.VERSION.SDK_INT >= 31 && i != Prefs.CALL_CONTINUE
                                && checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            requestPermissions(new String[]{android.Manifest.permission.READ_PHONE_STATE}, 2);
                        }
                        rebuild();
                    }
                });
            }
        });
        toggle("מסך דלוק בזמן הקלטה", "כשמסך ההקלטה פתוח", Prefs.keepScreen(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setKeepScreen(SettingsActivity.this, v); }
        });
        toggle("הקלטות המקליט המקורי ברשימה", "/sdcard/recordings, קריאה בלבד", Prefs.showStock(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setShowStock(SettingsActivity.this, v); }
        });
        row("תאריך ברשימת ההקלטות", Prefs.listDateHeb(this) ? "עברי" : "לועזי", new Runnable() {
            @Override public void run() {
                ui.choose("תאריך ברשימת ההקלטות", new String[]{"עברי", "לועזי"}, Prefs.listDateHeb(SettingsActivity.this) ? 0 : 1,
                        new Ui.OnChoose() {
                            @Override public void onChoose(int i) {
                                Prefs.setListDateHeb(SettingsActivity.this, i == 0);
                                rebuild();
                            }
                        });
            }
        });
        if (Store.scoped()) {
            info("מיקום ההקלטות", Store.where(this) + "\n(באנדרואיד 10 ומעלה המערכת קובעת את התיקייה)");
        } else {
            row("מיקום ההקלטות", saveLocationLabel(), new Runnable() {
                @Override public void run() { chooseLocation(); }
            });
        }

        callSection();

        extraSections();

        list.addView(ui.section("מראה"));
        row("ערכת צבע", Ui.PALETTE_NAMES[Math.max(0, Math.min(Ui.PALETTE_NAMES.length - 1, Prefs.palette(this)))], new Runnable() {
            @Override public void run() {
                ui.choose("ערכת צבע", Ui.PALETTE_NAMES, Prefs.palette(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        Prefs.setPalette(SettingsActivity.this, i);
                        recreate();
                    }
                });
            }
        });
        row("מצב תצוגה", Prefs.MODE_NAMES[Prefs.clamp(Prefs.mode(this), Prefs.MODE_NAMES.length)], new Runnable() {
            @Override public void run() {
                ui.choose("מצב תצוגה", Prefs.MODE_NAMES, Prefs.mode(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        Prefs.setMode(SettingsActivity.this, i);
                        recreate();
                    }
                });
            }
        });
        row("גודל טקסט", Prefs.SIZE_NAMES[Prefs.clamp(Prefs.textSize(this), Prefs.SIZE_NAMES.length)], new Runnable() {
            @Override public void run() {
                ui.choose("גודל טקסט", Prefs.SIZE_NAMES, Prefs.textSize(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        Prefs.setTextSize(SettingsActivity.this, i);
                        recreate();
                    }
                });
            }
        });

        list.addView(ui.section("עדכונים"));
        toggle("בדיקת עדכונים אוטומטית", "כשיש רשת, לכל היותר פעם ב-12 שעות", Prefs.autoUpdate(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setAutoUpdate(SettingsActivity.this, v); }
        });
        row("עדכון גרסה", "הגרסה המותקנת: " + Updater.current(this), new Runnable() {
            @Override public void run() { Updater.manualCheck(SettingsActivity.this, ui); }
        });

        // אודות: חלון משלו עם הסבר על האפליקציה
        row("אודות", "מקליט קול · גרסה " + Updater.current(this), new Runnable() {
            @Override public void run() { about(); }
        });
    }

    /** חלון "אודות": למה משמשת האפליקציה. */
    private void about() {
        ui.message("אודות - מקליט קול",
                "מקליט קול פשוט בעברית, שנוח להפעיל גם במקשים.\n\n"
                        + "• הקלטה, השהיה והמשך, וסימניות בתוך ההקלטה.\n"
                        + "• רשימת ההקלטות: הקלטות מהמכשיר והקלטות שיחה, כל אחת בחלון משלה, עם השמעה, שינוי שם, שיתוף ומחיקה.\n"
                        + "• הקלטות השיחה שהחייגן של הטלפון שומר מוצגות כאן לפי איש הקשר או המספר.\n"
                        + "• אפשר להפעיל ולעצור הקלטה בקול דרך \"עוזר אישי\", ולתמלל בו הקלטות.\n\n"
                        + "האפליקציה עובדת לגמרי לבד: בלי רשת (חוץ מבדיקת עדכונים), בלי root ובלי העוזר.\n\n"
                        + "גרסה " + Updater.current(this));
    }

    /** הקלטת שיחות (ניסיוני) ותיקיית ההקלטות של החייגן (CallRec). */
    void callSection() {
        list.addView(ui.section("הקלטות שיחה"));
        if (CallRec.supported()) {
            toggle("הקלטת שיחות אוטומטית (ניסיוני)", "בכל שיחה, לרשימה \"הקלטות שיחה\". בחלק מהמכשירים יוקלט רק הצד שלך",
                    Prefs.callRec(this), new Toggle() {
                @Override public void set(boolean v) {
                    Prefs.setCallRec(SettingsActivity.this, v);
                    if (v && Build.VERSION.SDK_INT >= 23) {
                        List<String> need = new ArrayList<>();
                        for (String p : new String[]{android.Manifest.permission.READ_PHONE_STATE, android.Manifest.permission.RECORD_AUDIO,
                                "android.permission.PROCESS_OUTGOING_CALLS", android.Manifest.permission.READ_CONTACTS}) {
                            if (checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED) need.add(p);
                        }
                        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 3);
                    }
                    if (v) ui.message("הקלטת שיחות", "השיחה הבאה תוקלט אוטומטית, וההקלטה תופיע ברשימת ההקלטות תחת \"הקלטות שיחה\".\n\n"
                            + "זה ניסיוני: יש מכשירים שמקליטים את שני הצדדים, יש שמקליטים רק את הצד שלך (אפשר להפעיל רמקול), "
                            + "ויש שלא מאפשרים בכלל. כדאי לבדוק בשיחה קצרה.\n\nבחלק מהמקומות חובה ליידע את הצד השני שהשיחה מוקלטת.");
                }
            });
            int pick = Prefs.callSrcPick(this);
            row("מקור הקול בשיחה", Prefs.CALL_SRC_NAMES[pick] + (pick == 0
                    ? "\nאם נשמע רק הצד שלך עם רעשי רקע, המכשיר לא נותן את קו השיחה. אפשר לנסות מקור אחר או רמקול" : ""), new Runnable() {
                @Override public void run() {
                    ui.choose("מקור הקול בשיחה", Prefs.CALL_SRC_NAMES, Prefs.callSrcPick(SettingsActivity.this), new Ui.OnChoose() {
                        @Override public void onChoose(int i) {
                            Prefs.setCallSrcPick(SettingsActivity.this, i);
                            // אוטומטי מתחיל מחדש מקו השיחה
                            if (i == 0) Prefs.setCallSource(SettingsActivity.this, -1);
                            rebuild();
                        }
                    });
                }
            });
        } else {
            row("הקלטת שיחות אוטומטית", "לא זמין באנדרואיד 9 ומעלה", new Runnable() {
                @Override public void run() {
                    ui.message("הקלטת שיחות", "מאנדרואיד 9 המערכת לא נותנת לאפליקציה רגילה להקליט שיחות. "
                            + "אם החייגן של הטלפון מקליט שיחות בעצמו, ההקלטות שלו יופיעו כאן ברשימה \"הקלטות שיחה\".");
                }
            });
        }
        String chosen = Prefs.dialerDir(this);
        List<java.io.File> found = CallRec.dialerDirs(this);
        String value = chosen.length() > 0 ? chosen
                : found.isEmpty() ? "חיפוש בתיקיות המוכרות - לא נמצאה תיקייה" : "חיפוש בתיקיות המוכרות - נמצא: " + found.get(0).getAbsolutePath()
                        + (found.size() > 1 ? " ועוד " + (found.size() - 1) : "");
        row("הקלטות של החייגן", value, new Runnable() {
            @Override public void run() { chooseDialerDir(); }
        });
    }

    private void chooseDialerDir() {
        final List<String> paths = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        labels.add("חיפוש בתיקיות המוכרות");
        paths.add("");
        for (java.io.File root : Store.roots(this)) {
            for (String d : CallRec.DIALER_DIRS) {
                java.io.File f = new java.io.File(root, d);
                if (f.isDirectory() && !paths.contains(f.getAbsolutePath())) {
                    labels.add(f.getAbsolutePath());
                    paths.add(f.getAbsolutePath());
                }
            }
        }
        // בלי הקלדת נתיב: בחירה בסייר הקבצים (או דפדוף בתיקיות כשאין סייר)
        labels.add("בחירת תיקייה בסייר הקבצים...");
        String cur = Prefs.dialerDir(this);
        int sel = Math.max(0, paths.indexOf(cur));
        ui.choose("תיקיית הקלטות השיחה של החייגן", labels.toArray(new String[0]), sel, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i < paths.size()) {
                    Prefs.setDialerDir(SettingsActivity.this, paths.get(i));
                    rebuild();
                    return;
                }
                if (!FolderPicker.system(SettingsActivity.this, REQ_DIALER_DIR)) browseDialerDir();
            }
        });
    }

    /** דפדוף בתיקיות בתוך האפליקציה (אנדרואיד 4.4, או כשסייר הקבצים לא החזיר תיקייה שאפשר לקרוא). */
    private void browseDialerDir() {
        String cur = Prefs.dialerDir(this);
        FolderPicker.browse(this, ui, cur.length() > 0 ? new java.io.File(cur) : null, new FolderPicker.OnFolder() {
            @Override public void onFolder(java.io.File dir) {
                Prefs.setDialerDir(SettingsActivity.this, dir.getAbsolutePath());
                rebuild();
            }
        });
    }

    /** מקטעים שנוספים בשלבים הבאים (גיבוי, חיבור לעוזר, root). */
    void extraSections() {
        list.addView(ui.section("גיבוי"));
        row("גיבוי הגדרות", "לקובץ " + Backup.file(this).getAbsolutePath(), new Runnable() {
            @Override public void run() {
                try {
                    java.io.File f = Backup.save(SettingsActivity.this);
                    ui.message("גיבוי הגדרות", "ההגדרות נשמרו ב:\n" + f.getAbsolutePath()
                            + "\n\nהגיבוי כולל את ההגדרות בלבד, לא את ההקלטות ולא את הסימניות.");
                } catch (Throwable t) {
                    Files.log("גיבוי: " + t);
                    ui.message("גיבוי הגדרות", "הגיבוי נכשל: " + t.getMessage());
                }
            }
        });
        row("שחזור הגדרות", "מהקובץ " + Backup.FILE, new Runnable() {
            @Override public void run() { restore(); }
        });
        row("שחזור מקובץ אחר", "בחירת קובץ גיבוי, למשל מ-Documents/Ozer אחרי התקנה מחדש", new Runnable() {
            @Override public void run() {
                if (!SharedBackup.pick(SettingsActivity.this, REQ_RESTORE_FILE)) ui.message("שחזור הגדרות", "אין במכשיר אפליקציה לבחירת קבצים.");
            }
        });

        list.addView(ui.section("עוזר אישי"));
        boolean ozer = OzerLink.installed(this);
        info("חיבור לעוזר", ozer
                ? "\"עוזר אישי\" מותקן. הוא יכול להתחיל, להשהות ולעצור הקלטה בקול, ולהציג את ההקלטות (ממשק Link, api 1)."
                : "\"עוזר אישי\" לא מותקן. המקליט עובד לגמרי לבד.\ngithub.com/YairDaniel11/ozer-ishi-android");

        // root אופציונלי: מוצג רק כשיש su וכשהמקליט המקורי מותקן
        if (Root.available() && Root.stockInstalled(this)) {
            list.addView(ui.section("המקליט המקורי (root)"));
            final boolean on = Root.stockEnabled(this);
            row(on ? "השבתת המקליט המקורי" : "החזרת המקליט המקורי",
                    on ? "פעיל. השבתה מסתירה אותו מהתפריט; ההגדרות שלו מגובות קודם ל-Ozer/originals"
                       : "מושבת. החזרה מחזירה אותו לתפריט כמו שהיה",
                    new Runnable() {
                @Override public void run() { stockToggle(on); }
            });
        }
    }

    /** השבתה/החזרה של המקליט המקורי ב-root (ברקע, עם אישור). ההקלטות שלו לא נמחקות. */
    void stockToggle(final boolean disable) {
        String body = disable
                ? "המקליט המקורי יושבת ויוסתר מהתפריט. ההגדרות שלו יגובו ל-" + Root.originals(this).getAbsolutePath()
                        + ", וההקלטות שלו נשארות במקומן (ומוצגות ברשימה כאן). אפשר להחזיר אותו מכאן בכל רגע."
                : "המקליט המקורי יוחזר לתפריט.";
        ui.confirm(disable ? "השבתת המקליט המקורי" : "החזרת המקליט המקורי", body, disable ? "השבת" : "החזר", "ביטול", new Runnable() {
            @Override public void run() {
                final android.content.Context app = getApplicationContext();
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String err = disable ? Root.disableStock(app) : Root.enableStock(app);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (isFinishing()) return;
                                if (err != null) ui.message("המקליט המקורי", err);
                                else android.widget.Toast.makeText(SettingsActivity.this,
                                        disable ? "המקליט המקורי הושבת" : "המקליט המקורי הוחזר", android.widget.Toast.LENGTH_SHORT).show();
                                recreate();
                            }
                        });
                    }
                }, "root").start();
            }
        }, null);
    }

    /** שם האחסון הנוכחי + הנתיב. */
    private String saveLocationLabel() {
        java.io.File cur = Store.dir(this);
        java.util.List<java.io.File> vols = Store.volumes(this);
        String name = "זיכרון פנימי";
        for (int i = 0; i < vols.size(); i++) {
            if (cur.getAbsolutePath().startsWith(vols.get(i).getAbsolutePath() + "/")) name = Store.volumeName(this, vols.get(i), i);
        }
        return name + "\n" + cur.getAbsolutePath();
    }

    /** בחירת אחסון להקלטות חדשות (זיכרון פנימי או כרטיס זיכרון). הקלטות קיימות נשארות במקומן וממשיכות להופיע ברשימה. */
    void chooseLocation() {
        if (Engine.get().active()) {
            ui.message("מיקום ההקלטות", "אי אפשר לשנות מיקום באמצע הקלטה.");
            return;
        }
        final java.util.List<java.io.File> vols = Store.volumes(this);
        if (vols.size() < 2) {
            ui.message("מיקום ההקלטות", "לא נמצא כרטיס זיכרון שאפשר לכתוב בו.\nההקלטות נשמרות בזיכרון הפנימי:\n" + Store.dir(this).getAbsolutePath());
            return;
        }
        String[] names = new String[vols.size()];
        int sel = 0;
        String cur = Prefs.saveRoot(this);
        for (int i = 0; i < names.length; i++) {
            java.io.File d = Store.dirOn(this, vols.get(i));
            names[i] = Store.volumeName(this, vols.get(i), i) + (d != null ? "\n" + d.getAbsolutePath() : "");
            if (cur.equals(vols.get(i).getAbsolutePath())) sel = i;
        }
        ui.choose("מיקום ההקלטות", names, sel, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                // הפנימי נשמר כ"" (ברירת המחדל, כך שמשותף עם העוזר גם אם הנתיב ישתנה)
                Prefs.setSaveRoot(SettingsActivity.this, i == 0 ? "" : vols.get(i).getAbsolutePath());
                rebuild();
            }
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_DIALER_DIR) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            java.io.File dir = FolderPicker.toFile(this, data.getData());
            if (dir == null) {
                android.widget.Toast.makeText(this, "את התיקייה הזו אי אפשר לקרוא כאן - בחר אותה בדפדוף בתיקיות", android.widget.Toast.LENGTH_LONG).show();
                browseDialerDir();
                return;
            }
            Prefs.setDialerDir(this, dir.getAbsolutePath());
            rebuild();
            return;
        }
        if (req != REQ_RESTORE_FILE || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            confirmRestore(Backup.parse(SharedBackup.readPicked(this, data.getData())));
        } catch (Throwable t) {
            ui.message("שחזור הגדרות", t.getMessage() != null ? t.getMessage() : "הקובץ לא נקרא.");
        }
    }

    void restore() {
        final Backup.Parsed p;
        try {
            p = Backup.readFile(this);
        } catch (java.io.FileNotFoundException e) {
            ui.message("שחזור הגדרות", "לא נמצא קובץ גיבוי:\n" + Backup.file(this).getAbsolutePath()
                    + "\n\nאפשר לבחור קובץ ב\"שחזור מקובץ אחר\".");
            return;
        } catch (Throwable t) {
            ui.message("שחזור הגדרות", t.getMessage() != null ? t.getMessage() : "הקובץ לא נקרא.");
            return;
        }
        final java.io.File prev = Backup.prevFile(this);
        if (!prev.isFile()) {
            confirmRestore(p);
            return;
        }
        ui.choose("שחזור הגדרות", new String[]{"הגיבוי האחרון (" + Backup.summary(p) + ")", "הגיבוי הקודם"}, 0, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) {
                    confirmRestore(p);
                    return;
                }
                try {
                    confirmRestore(Backup.parse(Files.readUtf8(prev)));
                } catch (Throwable t) {
                    ui.message("שחזור הגדרות", t.getMessage() != null ? t.getMessage() : "הקובץ לא נקרא.");
                }
            }
        });
    }

    void confirmRestore(final Backup.Parsed p) {
        ui.confirm("שחזור הגדרות", Backup.summary(p) + ".\nההגדרות הנוכחיות יוחלפו.", "שחזר", "ביטול", new Runnable() {
            @Override public void run() {
                int n = Backup.restore(SettingsActivity.this, p);
                android.widget.Toast.makeText(SettingsActivity.this, "שוחזרו " + n + " הגדרות", android.widget.Toast.LENGTH_SHORT).show();
                recreate();
            }
        }, null);
    }

    interface Toggle {
        void set(boolean v);
    }

    TextView row(String title, String value, final Runnable onClick) {
        LinearLayout r = ui.column();
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackgroundDrawable(ui.ghost(16));
        r.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(10));
        r.addView(ui.text(title, 17, ui.onSurface, false));
        TextView v = ui.text(value, 14, ui.onSurfaceVariant, false);
        r.addView(v);
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { onClick.run(); }
        });
        list.addView(r, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return v;
    }

    void toggle(String title, final String sub, boolean on, final Toggle t) {
        final boolean[] state = {on};
        final TextView[] v = new TextView[1];
        v[0] = row(title, (on ? "פועל" : "כבוי") + (sub != null ? " · " + sub : ""), new Runnable() {
            @Override public void run() {
                state[0] = !state[0];
                t.set(state[0]);
                v[0].setText((state[0] ? "פועל" : "כבוי") + (sub != null ? " · " + sub : ""));
            }
        });
    }

    void info(String title, String value) {
        LinearLayout r = ui.column();
        r.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(10));
        r.addView(ui.text(title, 17, ui.onSurface, false));
        TextView v = ui.text(value, 14, ui.onSurfaceVariant, false);
        v.setGravity(Gravity.START);
        r.addView(v);
        list.addView(r, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        return super.onKeyDown(code, e);
    }
}
