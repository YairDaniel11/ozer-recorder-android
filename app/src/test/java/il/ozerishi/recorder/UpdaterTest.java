package il.ozerishi.recorder;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/** Updater: השוואת גרסאות, ושהעדכון מגיע מהמאגר של האפליקציה הזו. מקור: ozer-common. */
public class UpdaterTest {
    static final String NAME = "recorder";

    @Test public void parseVersion() {
        assertArrayEquals(new int[]{1, 12}, Updater.parse("v1.12"));
        assertArrayEquals(new int[]{2, 0, 3}, Updater.parse("2.0.3"));
        assertArrayEquals(new int[]{1, 3}, Updater.parse("גרסה 1.3"));
        assertEquals(0, Updater.parse("").length);
        assertEquals(0, Updater.parse("v").length);
    }

    @Test public void newerComparesNumbersNotText() {
        assertTrue(Updater.newer("v1.10", "v1.9"));
        assertTrue(Updater.newer("v2", "v1.9.9"));
        assertTrue(Updater.newer("v1.2.1", "1.2"));
        assertFalse(Updater.newer("v1.9", "v1.10"));
        assertFalse(Updater.newer("v1.2", "v1.2.0"));
        assertFalse(Updater.newer("v1.2.0", "v1.2"));
        assertFalse(Updater.newer("v1.2", "1.2"));
        // גרסה נוכחית לא ידועה ("") - כל גרסה אמיתית חדשה ממנה; תגית ריקה - לא
        assertTrue(Updater.newer("v1.0", ""));
        assertFalse(Updater.newer("", "v1.0"));
    }

    /** העדכון נבדק ומורד רק מהמאגר של האפליקציה, וה-Provider שמגיש את הקובץ למתקין רשום במניפסט. */
    @Test public void pointsAtOwnRepo() throws Exception {
        String src = read("src/main/java/" + Updater.class.getPackage().getName().replace('.', '/') + "/Updater.java");
        assertTrue(src.contains("\"https://api.github.com/repos/YairDaniel11/ozer-" + NAME + "-android/releases/latest\""));
        assertTrue(src.contains("\"ozer-" + NAME + "-android\""));
        assertEquals("il.ozerishi." + NAME + ".apk", Updater.AUTHORITY);
        String manifest = read("src/main/AndroidManifest.xml");
        Matcher m = Pattern.compile("<provider\\b[^>]*>").matcher(manifest);
        boolean found = false;
        while (m.find()) {
            String p = m.group();
            if (!p.contains("Updater$ApkProvider")) continue;
            found = true;
            assertTrue(p, p.contains("android:authorities=\"" + Updater.AUTHORITY + "\""));
            assertTrue(p, p.contains("android:exported=\"false\""));
        }
        assertTrue("Updater$ApkProvider לא רשום במניפסט", found);
    }

    /** קובץ במודול app; עובד גם כשהבדיקות רצות מתיקיית app (Gradle) וגם משורש המאגר. */
    static String read(String rel) throws Exception {
        File f = new File(rel);
        if (!f.isFile()) f = new File("app/" + rel);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
