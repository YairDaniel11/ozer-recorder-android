package il.ozerishi.recorder;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.File;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;

public class NamesTest {
    private static long at(int y, int m, int d, int h, int min) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d, h, min);
        return c.getTimeInMillis();
    }

    @Test public void callBase() {
        assertEquals("אבא. 21.10.26", Names.callBase("אבא", at(2026, 10, 21, 9, 0)));
        assertEquals("0545678950. 22.03.24", Names.callBase("0545678950", at(2024, 3, 22, 9, 0)));
        assertEquals("שיחה. 22.03.24", Names.callBase(null, at(2024, 3, 22, 9, 0)));
        // תווים אסורים בשם קובץ
        assertEquals("א ב. 22.03.24", Names.callBase("א/ב", at(2024, 3, 22, 9, 0)));
    }

    @Test public void numberFromDialerFile() {
        assertEquals("0545678950", Names.number("0545678950_20261221093000"));
        assertEquals("+972545678950", Names.number("Call@+972545678950(+972545678950)_20261221093000"));
        assertEquals("0545678950", Names.number("054-567-8950 20261221"));
        assertEquals("0545678950", Names.number("0545678950"));
        // תאריך ושעה בלבד - אין מספר
        assertNull(Names.number("20261221093000"));
        assertNull(Names.number("שיחה_20261221_093000"));
        assertNull(Names.number("הקלטה"));
        assertNull(Names.number("12345"));
    }

    @Test public void callLines() {
        long ms = at(2026, 12, 21, 10, 0);
        assertArrayEquals(new String[]{"אבא", "21.10.26"}, Names.callLines("אבא. 21.10.26", ms, null));
        assertArrayEquals(new String[]{"אבא", "21.10.26"}, Names.callLines("אבא. 21.10.26 (2)", ms, null));
        // מספר בשם - ואיש קשר נמצא
        assertArrayEquals(new String[]{"אמא", "21.10.26"}, Names.callLines("0545678950. 21.10.26", ms, "אמא"));
        assertArrayEquals(new String[]{"0545678950", "21.12.26"}, Names.callLines("0545678950_20261221100000", ms, null));
        assertArrayEquals(new String[]{"דוד", "21.12.26"}, Names.callLines("0545678950_20261221100000", ms, "דוד"));
        assertArrayEquals(new String[]{"שיחה_20261221_032234", "21.12.26"}, Names.callLines("שיחה_20261221_032234", ms, null));
    }

    @Test public void deviceName() {
        assertEquals("הקלטה 3", Names.deviceName("הקלטה_20261214_113249", 3));
        assertEquals("פגישה", Names.deviceName("פגישה_20261209_101500", 1));
        assertEquals("שיעור בגמרא", Names.deviceName("שיעור בגמרא", 7));
    }

    @Test public void deviceDate() {
        long ms = at(2026, 12, 9, 10, 15);
        assertEquals("09.12.2026 · 10:15", Names.deviceDate(ms, false));
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        assertEquals(HebDate.of(c) + " · 10:15", Names.deviceDate(ms, true));
    }

    @Test public void treeIdToFile() {
        File p = new File("/storage/emulated/0");
        File sd = new File("/storage/1234-ABCD");
        assertEquals(new File(p, "CallRecord"), FolderPicker.treeIdToFile("primary:CallRecord", p, Collections.<File>emptyList()));
        assertEquals(p, FolderPicker.treeIdToFile("primary:", p, Collections.<File>emptyList()));
        assertEquals(new File(sd, "Calls/2026"), FolderPicker.treeIdToFile("1234-ABCD:Calls/2026", p, Arrays.asList(p, sd)));
        assertEquals(new File("/storage/9999-0000/x"), FolderPicker.treeIdToFile("9999-0000:x", p, Arrays.asList(p)));
        assertNull(FolderPicker.treeIdToFile("raw", p, Collections.<File>emptyList()));
        assertNull(FolderPicker.treeIdToFile(null, p, Collections.<File>emptyList()));
    }
}
