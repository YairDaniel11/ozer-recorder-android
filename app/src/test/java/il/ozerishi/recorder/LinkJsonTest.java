package il.ozerishi.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** JSON של חוזה ה-Link (docs/link.md): מבנה יציב ופענוח חוזר. */
public class LinkJsonTest {
    private static Rec rec(String name, boolean stock) {
        Rec r = new Rec();
        r.id = stock ? "stock/" + name : name;
        r.name = name;
        r.file = new File("/sdcard/Ozer/recordings/" + name);
        r.size = 1234;
        r.date = 1765000000000L;
        r.durationMs = 61000;
        r.stock = stock;
        return r;
    }

    @Test
    public void recordShape() {
        String json = LinkJson.rec(rec("פגישה \"חשובה\".m4a", false), Arrays.asList(1000L, 25000L));
        assertTrue(json.startsWith("{\"id\":\"פגישה \\\"חשובה\\\".m4a\",\"name\":"));
        assertTrue(json.contains("\"title\":\"פגישה \\\"חשובה\\\"\""));
        assertTrue(json.contains("\"size\":1234,\"date\":1765000000000,\"duration_ms\":61000"));
        assertTrue(json.contains("\"format\":\"m4a\",\"source\":\"own\",\"bookmarks\":[1000,25000]}"));
        assertTrue(json.contains("\"uri\":\"\""));
    }

    @SuppressWarnings("unchecked")
    @Test
    public void listParsesBack() {
        List<Rec> recs = Arrays.asList(rec("a.wav", false), rec("2025-01-01-10-00-00.amr", true));
        List<List<Long>> marks = Arrays.asList(Collections.<Long>emptyList(), null);
        String json = "{\"x\":" + LinkJson.list(recs, marks) + "}";
        Map<String, Object> m = (Map<String, Object>) new Backup.Json(json).document();
        List<Object> arr = (List<Object>) m.get("x");
        assertEquals(2, arr.size());
        Map<String, Object> second = (Map<String, Object>) arr.get(1);
        assertEquals("stock/2025-01-01-10-00-00.amr", second.get("id"));
        assertEquals("stock", second.get("source"));
        assertEquals("amr", second.get("format"));
        assertEquals(0, ((List<Object>) second.get("bookmarks")).size());
    }

    @Test
    public void emptyList() {
        assertEquals("[]", LinkJson.list(Collections.<Rec>emptyList(), null));
    }
}
