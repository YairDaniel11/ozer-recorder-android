package il.ozerishi.testkit;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/** אירועי דוגמה במבנה של הלוח העברי (הכתובת של גרסה 2.0.4). */
public class Events extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        if (!"/events".equals(u.getPath())) return null;
        MatrixCursor m = new MatrixCursor(new String[]{"_id", "eventDescription", "fromDateAndTime", "_recurrence", "_reminder"});
        m.addRow(new Object[]{1, "אירוע א", "20-1-2027 00:00", 0, 0});
        m.addRow(new Object[]{2, "אירוע ב", "3-2-2020 09:30", 6, 5});
        m.addRow(new Object[]{3, "אירוע ג", "15-3-2027 18:00", 0, 1});
        return m;
    }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
