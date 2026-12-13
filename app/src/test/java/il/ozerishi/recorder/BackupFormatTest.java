package il.ozerishi.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/** הכללים המשותפים לקובצי גיבוי (BackupFormat). אותה בדיקה בכל האפליקציות. מקור: ozer-common. */
public class BackupFormatTest {
    @Test public void prevName() {
        assertEquals("clock-backup.prev.json", BackupFormat.prevName("clock-backup.json"));
        assertEquals("x.prev.json", BackupFormat.prevName("x"));
    }

    @Test public void rotateKeepsLargerPrev() {
        assertFalse("אין גיבוי נוכחי", BackupFormat.rotate(-1, -1));
        assertTrue("אין prev", BackupFormat.rotate(5, -1));
        assertTrue(BackupFormat.rotate(5, 5));
        assertTrue(BackupFormat.rotate(6, 5));
        assertFalse("prev גדול יותר נשמר", BackupFormat.rotate(0, 100));
    }

    @Test public void checkAcceptsOwnFile() {
        BackupFormat.check("il.ozerishi.x", 1, "il.ozerishi.x", 1, "האפליקציה", false);
        BackupFormat.check(null, null, "il.ozerishi.x", 1, "האפליקציה", true);
    }

    private static String error(Object app, Object format, boolean allowMissing) {
        try {
            BackupFormat.check(app, format, "il.ozerishi.x", 1, "האפליקציה", allowMissing);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        fail("היה צריך להידחות");
        return null;
    }

    @Test public void checkRejects() {
        assertTrue(error(null, 1, false).contains("לא קובץ גיבוי של האפליקציה"));
        assertTrue(error("il.ozerishi.other", 1, false).contains("אפליקציה אחרת"));
        assertTrue(error("com.example", 1, false).contains("לא קובץ גיבוי"));
        assertTrue(error("il.ozerishi.x", 2, false).contains("גרסה חדשה יותר"));
        assertTrue(error("il.ozerishi.x", new java.math.BigDecimal("2"), false).contains("גרסה חדשה יותר"));
    }

    @Test public void timeFromOldNames() {
        Map<String, Object> m = new HashMap<>();
        assertEquals(0, BackupFormat.time(m));
        m.put("exported", 7L);
        assertEquals(7, BackupFormat.time(m));
        m.put("saved", 8L);
        assertEquals(8, BackupFormat.time(m));
        m.put("time", 9L);
        assertEquals(9, BackupFormat.time(m));
    }

    @Test public void dateText() {
        assertEquals(16, BackupFormat.dateText(System.currentTimeMillis()).length());
    }
}
