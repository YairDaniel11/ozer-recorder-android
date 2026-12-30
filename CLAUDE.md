# מקליט (ozer-recorder-android) - הנחיות לעבודה

אפליקציה נלווית ל"עוזר אישי" (`il.ozerishi`), חבילה `il.ozerishi.recorder`. מפרט: פרק 6 ופרקים 0-2 ב-`docs/ecosystem.md` של מאגר העוזר. חוזה ה-Link: [docs/link.md](docs/link.md).

## כללים
- **אין בנייה מקומית**, ולא מורידים SDK/NDK/JDK/Gradle. בנייה רק ב-GitHub Actions (`.github/workflows/build.yml`): `test` (‏`gradle testDebugUnitTest`) ואז `app` (‏`assembleDebug`, artifact בשם `ozer-recorder`).
- **פרסום Release רק ב-workflow_dispatch ידני, ורק אחרי אישור מפורש של המשתמש.** push ל-main בונה ובודק בלבד.
- מעקב: `gh run list -L 1`, ובכישלון `gh run view <id> --log-failed`. NetFree מנתק לפעמים - לנסות שוב.
- Java בלבד, minSdk 19, targetSdk 36, בלי AndroidX, ממשק שנבנה בקוד (`Ui.java`), RTL, כל דבר נגיש במקשים (5, 0-9, ✱, #, תפריט, חזור).
- כל API חדש מ-19 - מאחורי `Build.VERSION.SDK_INT`. ‏MediaStore/‏IS_PENDING מ-29, שירות מסוג microphone מ-30.
- טקסט למשתמש והערות קוד - בעברית.
- חלונות אישור: כל הכפתורים ברוחב שווה על כל רוחב החלון; אישור/המשך תמיד משמאל, ביטול/חזרה תמיד מימין (`Ui.buttonBar`).
- חתימה ב-`app/debug.keystore` של העוזר (אותו מפתח), כדי שהרשאת ה-signature ‏`il.ozerishi.permission.LINK` תעבוד. לא לשנות.
- המקליט חייב לעבוד לגמרי בלי העוזר ובלי root.

## ארכיטקטורה
- `Engine` - singleton, מצב ההקלטה (idle/recording/paused/saving), תקתוק 100ms (עוצמה, מקום פנוי). `onMain`/`waitWhile` ל-Link.
- `RecService` - שירות חזית, wakelock, התראה עם פעולות, טיפול בשיחה.
- `AacTrack` (MediaRecorder; מתחת ל-24 קטעים `.<base>.segN` שמחוברים ב-`Mp4Join`) ו-`WavTrack` (AudioRecord 16kHz מונו, הכותרת מתעדכנת כל 5 שניות).
- `Store` - קבצים: עד 28 `Ozer/recordings` (משותף עם העוזר); מ-29 MediaStore. גם `/sdcard/recordings` של המקליט המקורי (קריאה בלבד, ייבוא).
- `Meta` - משך וסימניות ב-`files/meta.json` הפרטי.
- `ListActivity` - רשימה ונגן. `SettingsActivity` - הגדרות, גיבוי, root.
- `Link` - ספק `il.ozerishi.recorder.link` (רק `call`), JSON דרך `LinkJson`. `OzerLink` - הכיוון ההפוך (תמלול בעוזר, ראו docs/link.md).
- `CallRec` - הקלטות שיחה: Receiver ל-PHONE_STATE ושירות שמקליט (ניסיוני, רק עד אנדרואיד 8.1; מקורות VOICE_CALL, VOICE_COMMUNICATION, MIC, המקור שהצליח נשמר; קו השיחה שמחזיר 12 שניות של שקט מוחלט מוחלף במקור הבא; מקור קבוע לבחירה בהגדרות - `Prefs.callSrcPick`) לתת-התיקייה `calls`, והקלטות החייגן מתיקיות מוכרות או מהתיקייה שנבחרה (קריאה בלבד, id ‏`dialer/<נתיב>`; ההרשאה - `CallRec.readPermission`, מתבקשת בכניסה לחלון השיחות. `requestLegacyExternalStorage` - רק בשביל אנדרואיד 10). שם הקלטה שלנו: "איש הקשר. 21.10.26" / "0545678950. 21.10.26" (`Names.callBase`).
- `ListActivity` - בלי `EXTRA_KIND`: חלון עם שני כפתורים (הקלטות מהמכשיר / הקלטות שיחה), וכל אחד פותח `ListActivity` משלו (`DEVICE`/`CALLS`). השורות ברשימה - `Names.fill`: בשיחה איש הקשר/המספר ומתחת התאריך; מהמכשיר התאריך (עברי/לועזי, `Prefs.listDateHeb`) ומתחת השם או "הקלטה N".
- **אין הקלדת נתיב בשום מקום:** בחירת תיקייה - `FolderPicker` (סייר הקבצים של המערכת, ובלעדיו דפדוף בתיקיות בתוך האפליקציה).
- `Root` - su אופציונלי: `pm disable-user`/`pm enable` ל-`com.android.soundrecorder`, גיבוי ה-prefs שלו ליומן ב-`Ozer/originals`.
- מועתקים מהעוזר (commit 9f4977b): `Ui`, `Updater`, `HebDate`, `Backup`, styles, keystore. לסמן בהערה כל שינוי.
- `BackupFormat` (בדיקת כותרת, `recorder-backup.prev.json`) ו-`SharedBackup` (עותק ב-Documents/Ozer באנדרואיד 10+, שחזור מקובץ בבוחר הקבצים) - משותפים לכל האפליקציות הנלוות, מקור: ozer-common.

## מלכודות
- **heredoc ב-Bash משבש לוכסנים הפוכים** (`\\` → `\`). קוד עם `\` - לכתוב ב-Write/Edit או בסקריפט python שנשמר בקובץ.
- נתיבים בעברית בתוך heredoc של python נשברים - להעביר נתיב כארגומנט.
- בבדיקות JVM מחלקות android הן סטאבים (`returnDefaultValues`), וגם org.json. JSON - רק `Backup.Json`/`Backup.quote`. מחלקות שנבדקות לא יטענו Handler וכדומה בזמן טעינה (לכן `SEGMENT` ב-`Fmt` ולא ב-`Store`).
- `BackupTest.everyPrefsKeyIsClassified` קורא את `Prefs.java`: כל מפתח חדש חייב להיכנס ל-`Backup.KEYS` או `EXCLUDED`.
- `Link.call` רץ ב-binder thread: עד שנייה, בלי UI, עם try/catch כללי.

- `Tls` (עדכון גרסה, רק מתחת לאנדרואיד 8): GitHub מקבל רק צפני GCM, וב-4.4 המערכת יודעת אותם אבל לא מכירה את שמותיהם - מוסיפים אותם ב-reflection. בנוסף חסרות תעודות השורש של GitHub (גם באנדרואיד 5-7) - הן ב-`app/src/main/resources/il/ozerishi/recorder/roots.pem`. האימות תמיד קודם מול המערכת (כולל תעודת משתמש, נטפרי), ורק אם היא דוחה - מול roots.pem. אסור להחליש אימות. אם העדכון נכשל שוב במכשירים ישנים - לבדוק מי חותם ל-`api.github.com`, `github.com` ו-`release-assets.githubusercontent.com` (מ-Actions, לא מרשת מסוננת) ולעדכן את roots.pem ואת `TlsTest`.
- קוד משותף (תאריך עברי, זמני היום, חגים, גיבוי, PrivateCopy): מקור האמת הוא המאגר ozer-common. לא לשנות עותק כאן לבד: לתקן שם ולהריץ `java tools/DriftCheck.java <ozer-common> <המאגר הזה> --sync`. ה-CI בודק שאין סטייה.
