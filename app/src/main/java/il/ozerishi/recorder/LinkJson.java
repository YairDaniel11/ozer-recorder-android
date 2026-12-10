package il.ozerishi.recorder;

import java.util.List;

/**
 * JSON של חוזה ה-Link (docs/link.md). בלי org.json - כדי שייבדק ב-JVM (LinkJsonTest).
 * הקלטה: {"id","name","title","path","uri","size","date","duration_ms","format","source","bookmarks":[ms...]}.
 */
final class LinkJson {
    private LinkJson() {}

    static String rec(Rec r, List<Long> marks) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"id\":").append(Backup.quote(r.id));
        sb.append(",\"name\":").append(Backup.quote(r.name));
        sb.append(",\"title\":").append(Backup.quote(r.title()));
        sb.append(",\"path\":").append(Backup.quote(r.path()));
        sb.append(",\"uri\":").append(Backup.quote(r.uri != null ? r.uri.toString() : ""));
        sb.append(",\"size\":").append(r.size);
        sb.append(",\"date\":").append(r.date);
        sb.append(",\"duration_ms\":").append(r.durationMs);
        sb.append(",\"format\":").append(Backup.quote(r.ext()));
        sb.append(",\"source\":").append(Backup.quote(r.stock ? "stock" : "own"));
        sb.append(",\"bookmarks\":[");
        if (marks != null) {
            for (int i = 0; i < marks.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append(marks.get(i));
            }
        }
        return sb.append("]}").toString();
    }

    static String list(List<Rec> recs, List<List<Long>> marks) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < recs.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(rec(recs.get(i), marks == null ? null : marks.get(i)));
        }
        return sb.append(']').toString();
    }
}
