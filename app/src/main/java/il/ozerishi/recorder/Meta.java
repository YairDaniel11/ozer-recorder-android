package il.ozerishi.recorder;

import android.content.Context;

import java.io.File;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * נתונים נוספים להקלטות: משך וסימניות, לפי מזהה ההקלטה (Rec.id). קובץ פרטי files/meta.json,
 * כדי לא לפזר קבצים בתיקייה המשותפת ולא לבלבל את "ההקלטות שלי" בעוזר.
 * מבנה: {"<id>": {"d": משך במ"ש, "m": [סימנייה במ"ש, ...]}}. ה-JSON נקרא במפענח של Backup.
 */
final class Meta {
    private Meta() {}

    static final class Item {
        long durationMs = -1;
        final List<Long> marks = new ArrayList<>();
    }

    private static Map<String, Item> cache;

    private static File file(Context c) {
        return new File(c.getFilesDir(), "meta.json");
    }

    private static synchronized Map<String, Item> all(Context c) {
        if (cache != null) return cache;
        cache = new LinkedHashMap<>();
        File f = file(c);
        if (!f.isFile()) return cache;
        try {
            cache.putAll(parse(Files.readUtf8(f)));
        } catch (Throwable t) {
            Files.log("meta.json לא נקרא: " + t);
        }
        return cache;
    }

    static Map<String, Item> parse(String text) {
        Map<String, Item> out = new LinkedHashMap<>();
        Object root = new Backup.Json(text).document();
        if (!(root instanceof Map)) return out;
        for (Map.Entry<?, ?> e : ((Map<?, ?>) root).entrySet()) {
            if (!(e.getValue() instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) e.getValue();
            Item it = new Item();
            if (m.get("d") instanceof BigDecimal) it.durationMs = ((BigDecimal) m.get("d")).longValue();
            if (m.get("m") instanceof List) {
                for (Object o : (List<?>) m.get("m")) if (o instanceof BigDecimal) it.marks.add(((BigDecimal) o).longValue());
            }
            out.put(String.valueOf(e.getKey()), it);
        }
        return out;
    }

    static String toJson(Map<String, Item> m) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Item> e : m.entrySet()) {
            sb.append(first ? "\n" : ",\n");
            first = false;
            sb.append("  ").append(Backup.quote(e.getKey())).append(": {\"d\": ").append(e.getValue().durationMs).append(", \"m\": [");
            for (int i = 0; i < e.getValue().marks.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(e.getValue().marks.get(i));
            }
            sb.append("]}");
        }
        return sb.append(first ? "}\n" : "\n}\n").toString();
    }

    private static void save(Context c) {
        try {
            Files.writeAtomic(file(c), toJson(cache));
        } catch (Throwable t) {
            Files.log("שמירת meta.json נכשלה: " + t);
        }
    }

    static synchronized Item get(Context c, String id) {
        return all(c).get(id);
    }

    static synchronized long duration(Context c, String id) {
        Item it = all(c).get(id);
        return it == null ? -1 : it.durationMs;
    }

    static synchronized List<Long> marks(Context c, String id) {
        Item it = all(c).get(id);
        return it == null ? new ArrayList<Long>() : new ArrayList<>(it.marks);
    }

    static synchronized void put(Context c, String id, long durationMs, List<Long> marks) {
        Item it = all(c).get(id);
        if (it == null) {
            it = new Item();
            cache.put(id, it);
        }
        if (durationMs >= 0) it.durationMs = durationMs;
        if (marks != null) {
            it.marks.clear();
            it.marks.addAll(marks);
        }
        save(c);
    }

    static synchronized void rename(Context c, String oldId, String newId) {
        Item it = all(c).remove(oldId);
        if (it == null) return;
        cache.put(newId, it);
        save(c);
    }

    static synchronized void remove(Context c, String id) {
        if (all(c).remove(id) != null) save(c);
    }
}
