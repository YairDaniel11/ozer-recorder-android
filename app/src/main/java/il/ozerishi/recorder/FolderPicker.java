package il.ozerishi.recorder;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * בחירת תיקייה בלי הקלדת נתיב: סייר הקבצים של המערכת (אנדרואיד 5 ומעלה, OPEN_DOCUMENT_TREE),
 * ואם אין סייר כזה, או שהתיקייה שנבחרה בו לא מתורגמת לנתיב - דפדוף בתיקיות בתוך האפליקציה (גם באנדרואיד 4.4).
 * המקליט קורא את הקלטות החייגן כקבצים, ולכן התוצאה היא נתיב.
 */
final class FolderPicker {
    private FolderPicker() {}

    interface OnFolder {
        void onFolder(File dir);
    }

    /** פותח את סייר הקבצים של המערכת (התשובה ב-onActivityResult עם req). false - אין סייר, צריך browse. */
    static boolean system(Activity a, int req) {
        if (Build.VERSION.SDK_INT < 21) return false;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        // מתחילים בשורש האחסון, אם המערכת תומכת (אנדרואיד 8+)
        if (Build.VERSION.SDK_INT >= 26) i.putExtra("android.provider.extra.INITIAL_URI",
                Uri.parse("content://com.android.externalstorage.documents/document/primary%3A"));
        try {
            a.startActivityForResult(i, req);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    /**
     * תיקייה שנבחרה בסייר המערכת (content://com.android.externalstorage.documents/tree/primary%3ACallRecord)
     * -> נתיב (/storage/emulated/0/CallRecord). null אם לא ניתן לתרגם (ספק אחר, או תיקייה שלא קיימת כקובץ).
     */
    static File toFile(Activity a, Uri tree) {
        if (tree == null || Build.VERSION.SDK_INT < 21) return null;
        if (!"com.android.externalstorage.documents".equals(tree.getAuthority())) return null;
        String id;
        try {
            id = android.provider.DocumentsContract.getTreeDocumentId(tree);
        } catch (Throwable t) {
            return null;
        }
        File f = treeIdToFile(id, Environment.getExternalStorageDirectory(), Store.roots(a));
        return f != null && f.isDirectory() ? f : null;
    }

    /** "primary:CallRecord" / "1234-ABCD:Calls" -> קובץ. טהור (נבדק ב-FolderPickerTest). */
    static File treeIdToFile(String id, File primary, List<File> roots) {
        if (id == null) return null;
        int c = id.indexOf(':');
        if (c <= 0) return null;
        String vol = id.substring(0, c), rel = id.substring(c + 1);
        File base = null;
        if (vol.equals("primary")) {
            base = primary;
        } else {
            for (File r : roots) {
                if (r.getName().equals(vol)) base = r;
            }
            if (base == null) base = new File("/storage/" + vol);
        }
        return rel.length() == 0 ? base : new File(base, rel);
    }

    /** דפדוף בתיקיות בחלון בחירה: "בחירת התיקייה הזו", "למעלה", ותתי-התיקיות. במקשים - חצים ואישור. */
    static void browse(final Activity a, final Ui ui, File start, final OnFolder cb) {
        final List<File> roots = Store.roots(a);
        if (start == null || !start.isDirectory()) start = roots.isEmpty() ? Environment.getExternalStorageDirectory() : roots.get(0);
        show(a, ui, start, roots, cb);
    }

    private static void show(final Activity a, final Ui ui, final File dir, final List<File> roots, final OnFolder cb) {
        if (dir == null) {
            // רמת האחסונים: זיכרון פנימי / כרטיס זיכרון
            String[] names = new String[roots.size()];
            for (int i = 0; i < names.length; i++) names[i] = Store.volumeName(a, roots.get(i), i) + "\n" + roots.get(i).getAbsolutePath();
            ui.choose("בחירת אחסון", names, -1, new Ui.OnChoose() {
                @Override public void onChoose(int i) { show(a, ui, roots.get(i), roots, cb); }
            });
            return;
        }
        File[] all = dir.listFiles();
        final List<File> subs = new ArrayList<>();
        if (all != null) {
            for (File f : all) {
                if (f.isDirectory() && !f.getName().startsWith(".")) subs.add(f);
            }
        }
        java.util.Collections.sort(subs, new Comparator<File>() {
            @Override public int compare(File x, File y) { return x.getName().compareToIgnoreCase(y.getName()); }
        });
        final boolean isRoot = roots.contains(dir);
        final File parent = dir.getParentFile();
        List<String> labels = new ArrayList<>();
        labels.add("✓ בחירת התיקייה הזו");
        labels.add("↑ תיקייה למעלה");
        for (File f : subs) labels.add(f.getName() + "/");
        if (subs.isEmpty()) labels.add(all == null ? "(אין גישה לתיקייה הזו)" : "(אין כאן תתי-תיקיות)");
        ui.choose(dir.getAbsolutePath(), labels.toArray(new String[0]), -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) {
                    cb.onFolder(dir);
                } else if (i == 1) {
                    show(a, ui, isRoot || parent == null || !parent.canRead() ? (roots.size() > 1 ? null : dir) : parent, roots, cb);
                } else if (i - 2 < subs.size()) {
                    show(a, ui, subs.get(i - 2), roots, cb);
                } else {
                    show(a, ui, dir, roots, cb);
                }
            }
        });
    }
}
