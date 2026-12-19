package il.ozerishi.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;

import org.junit.Test;

/** שמות קבצים, זמנים, גדלים ותאריכים. */
public class FmtTest {

    private static long at(int y, int m, int d, int h, int min, int s) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d, h, min, s);
        return c.getTimeInMillis();
    }

    @Test
    public void baseNames() {
        long t = at(2026, 12, 9, 10, 15, 0);
        assertEquals("הקלטה_20261209_101500", Fmt.baseName(null, t));
        assertEquals("הקלטה_20261209_101500", Fmt.baseName("  ", t));
        assertEquals("פגישה עם יוסי_20261209_101500", Fmt.baseName("פגישה  עם/יוסי", t));
    }

    @Test
    public void cleanName() {
        assertEquals("a b c", Fmt.cleanName("a/b\\c"));
        assertEquals("שיעור", Fmt.cleanName("..שיעור."));
        assertEquals("x y", Fmt.cleanName("x:*?\"<>|\ny"));
        assertEquals(60, Fmt.cleanName(new String(new char[100]).replace('\0', 'א')).length());
        assertEquals("", Fmt.cleanName(null));
    }

    @Test
    public void extensions() {
        assertEquals("m4a", Fmt.ext("a.b.M4A"));
        assertEquals("", Fmt.ext("noext"));
        assertEquals("", Fmt.ext(".hidden"));
        assertEquals("a.b", Fmt.title("a.b.m4a"));
        assertTrue(Fmt.isAudio("2026-01-01-10-00-00.amr"));
        assertTrue(Fmt.isAudio("x.3gpp"));
        assertFalse(Fmt.isAudio("x.tmp"));
        assertFalse(Fmt.isAudio(".הקלטה.seg1"));
        assertFalse(Fmt.isAudio(".hidden.m4a"));
        assertEquals("audio/mp4", Fmt.mime("a.m4a"));
        assertEquals("audio/amr", Fmt.mime("a.amr"));
        assertEquals("audio/wav", Fmt.mime("a.wav"));
    }

    @Test
    public void segmentNamesAreHiddenAndParsed() {
        java.util.regex.Matcher m = Fmt.SEGMENT.matcher(".הקלטה_20261209_101500.seg12");
        assertTrue(m.matches());
        assertEquals("הקלטה_20261209_101500", m.group(1));
        assertEquals("12", m.group(2));
        assertFalse(Fmt.SEGMENT.matcher("הקלטה.m4a").matches());
    }

    @Test
    public void clockAndSpoken() {
        assertEquals("00:00", Fmt.clock(-5));
        assertEquals("00:59", Fmt.clock(59999));
        assertEquals("03:07", Fmt.clock(187000));
        assertEquals("1:02:03", Fmt.clock(3723000));
        assertEquals("שנייה", Fmt.spoken(1));
        assertEquals("12 שניות", Fmt.spoken(12));
        assertEquals("דקה", Fmt.spoken(60));
        assertEquals("3 דקות ו-12 שניות", Fmt.spoken(192));
        assertEquals("שעה ו-5 דקות", Fmt.spoken(3900));
        assertEquals("שעתיים", Fmt.spoken(7200));
    }

    @Test
    public void sizesAndRemaining() {
        assertEquals("1KB", Fmt.size(1));
        assertEquals("850KB", Fmt.size(850 * 1024));
        assertEquals("12.5MB", Fmt.size(12 * 1024 * 1024 + 512 * 1024));
        assertEquals("1.5GB", Fmt.size(1536L * 1024 * 1024));
        assertEquals("כ-12 שעות", Fmt.remaining(12L * 3600 * 6000, 6000));
        assertEquals("כשעה", Fmt.remaining(3700L * 6000, 6000));
        assertEquals("כ-40 דקות", Fmt.remaining(40L * 60 * 32000, 32000));
        assertEquals("", Fmt.remaining(100, 0));
    }

    @Test
    public void hebrewAndGregorianDate() {
        // 9.12.2026 = יום רביעי, כ"ט בכסלו תשפ"ז
        assertEquals("יום ד', כ\"ט בכסלו תשפ\"ז · 09.12.2026 10:15", Fmt.date(at(2026, 12, 9, 10, 15, 0)));
        // 12.12.2026 = שבת
        assertTrue(Fmt.date(at(2026, 12, 12, 9, 0, 0)).startsWith("שבת, "));
    }

    private static long at(int y, int mo, int d, int h, int mi) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.clear();
        c.set(y, mo - 1, d, h, mi);
        return c.getTimeInMillis();
    }

    @Test public void shortDate() {
        long now = at(2026, 12, 18, 11, 0);
        assertEquals("היום 06:37", Fmt.shortDate(at(2026, 12, 18, 6, 37), now));
        assertEquals("אתמול 18:35", Fmt.shortDate(at(2026, 12, 17, 18, 35), now));
        assertEquals("יום ה' 10.12 18:35", Fmt.shortDate(at(2026, 12, 10, 18, 35), now));
        assertEquals("שבת 12.12 09:00", Fmt.shortDate(at(2026, 12, 12, 9, 0), now));
        assertEquals("31.12.2025 23:59", Fmt.shortDate(at(2025, 12, 31, 23, 59), now));
        assertEquals("אתמול 08:00", Fmt.shortDate(at(2025, 12, 31, 8, 0), at(2026, 1, 1, 9, 0)));
    }
}
