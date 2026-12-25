package il.ozerishi.recorder;

import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * החוזה מול "עוזר אישי" (Link, api 1), בלי לטעון מחלקות אנדרואיד: נבדק מול קוד המקור, docs/link.md והמניפסט.
 * מקור: ozer-common. CALLED_BY_OZER - המתודות שהעוזר קורא (ozer-ishi-android, commit 42de055);
 * מתודה שנמחקת או משנה שם כאן שוברת את העוזר, ולכן הבדיקה נכשלת.
 */
public class LinkContractTest {
    static final String NAME = "recorder";
    static final String SOURCE = "Link.java";
    static final String[] CALLED_BY_OZER = {"status", "start", "pause", "resume", "bookmark", "stop", "list", "delete"};

    @Test public void everyOzerCallIsHandled() throws Exception {
        Set<String> handled = handled();
        for (String m : CALLED_BY_OZER) assertTrue("העוזר קורא ל-" + m + " והיא לא מטופלת ב-" + SOURCE, handled.contains(m));
        assertTrue("info - העוזר בודק בה את החיבור", handled.contains("info"));
    }

    @Test public void everyMethodIsDocumented() throws Exception {
        String doc = read("../docs/link.md");
        for (String m : handled()) assertTrue("המתודה " + m + " חסרה ב-docs/link.md", doc.contains("`" + m + "`"));
    }

    @Test public void apiAndErrors() throws Exception {
        String src = source();
        assertTrue("API צריך להישאר 1 עד שמשהו נשבר בחוזה", src.contains("static final int API = 1;"));
        assertTrue("מתודה לא מוכרת: error=\"unsupported\" (העוזר מזהה אותה ומבקש לעדכן)", src.contains("\"unsupported\""));
    }

    /** ה-Provider רשום בשם "<חבילה>.link" (כך העוזר מוצא אותו), ומוגן בהרשאת signature משותפת. */
    @Test public void providerIsGuarded() throws Exception {
        String manifest = read("src/main/AndroidManifest.xml");
        Matcher perm = Pattern.compile("<permission\\b[^>]*>").matcher(manifest);
        boolean declared = false;
        while (perm.find()) {
            String p = perm.group();
            if (p.contains("android:name=\"il.ozerishi.permission.LINK\"")) {
                declared = true;
                assertTrue(p, p.contains("android:protectionLevel=\"signature\""));
            }
        }
        assertTrue("ההרשאה il.ozerishi.permission.LINK לא מוגדרת במניפסט", declared);
        Matcher m = Pattern.compile("<provider\\b[^>]*>").matcher(manifest);
        boolean found = false;
        while (m.find()) {
            String p = m.group();
            if (!p.contains("android:authorities=\"il.ozerishi." + NAME + ".link\"")) continue;
            found = true;
            assertTrue(p, p.contains("android:exported=\"true\""));
            assertTrue(p, p.contains("android:permission=\"il.ozerishi.permission.LINK\""));
        }
        assertTrue("לא נמצא provider בשם il.ozerishi." + NAME + ".link", found);
    }

    static Set<String> handled() throws Exception {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = Pattern.compile("case \"([a-z_]+)\"").matcher(source());
        while (m.find()) out.add(m.group(1));
        return out;
    }

    static String source() throws Exception {
        return read("src/main/java/il/ozerishi/" + NAME + "/" + SOURCE);
    }

    /** קובץ ביחס למודול app; עובד גם כשהבדיקות רצות מתיקיית app (Gradle) וגם משורש המאגר. */
    static String read(String rel) throws Exception {
        File f = new File(rel);
        if (!f.isFile()) f = new File(rel.startsWith("../") ? rel.substring(3) : "app/" + rel);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
