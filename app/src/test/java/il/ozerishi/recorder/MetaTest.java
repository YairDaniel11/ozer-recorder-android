package il.ozerishi.recorder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

/** meta.json: משך וסימניות לפי מזהה, הלוך-חזור. */
public class MetaTest {

    @Test
    public void roundTrip() {
        Map<String, Meta.Item> m = new LinkedHashMap<>();
        Meta.Item a = new Meta.Item();
        a.durationMs = 187000;
        a.marks.addAll(Arrays.asList(1000L, 65000L));
        m.put("הקלטה_20261209_101500.m4a", a);
        Meta.Item b = new Meta.Item();
        m.put("stock/2026-01-01-10-00-00.amr", b);
        Map<String, Meta.Item> back = Meta.parse(Meta.toJson(m));
        assertEquals(2, back.size());
        assertEquals(187000, back.get("הקלטה_20261209_101500.m4a").durationMs);
        assertEquals(Arrays.asList(1000L, 65000L), back.get("הקלטה_20261209_101500.m4a").marks);
        assertEquals(-1, back.get("stock/2026-01-01-10-00-00.amr").durationMs);
        assertTrue(back.get("stock/2026-01-01-10-00-00.amr").marks.isEmpty());
    }

    @Test
    public void emptyAndJunk() {
        assertTrue(Meta.parse(Meta.toJson(new LinkedHashMap<String, Meta.Item>())).isEmpty());
        assertTrue(Meta.parse("[1, 2]").isEmpty());
        assertEquals(1, Meta.parse("{\"a\": {\"d\": 5, \"m\": [1, \"x\"]}, \"b\": 3}").size());
    }
}
