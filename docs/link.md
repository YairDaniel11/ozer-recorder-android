# חוזה ה-Link של המקליט (api=1)

ממשק שדרכו "עוזר אישי" (`il.ozerishi`) שולט במקליט בקול ומציג את ההקלטות. לפי `docs/ecosystem.md` בעוזר, פרק 2.

## גישה
- Authority: `il.ozerishi.recorder.link`
- רק `ContentResolver.call(Uri.parse("content://il.ozerishi.recorder.link"), method, arg, extras)`. ‏`query`/`insert`/`update`/`delete` לא בשימוש (מחזירים null/0).
- מוגן בהרשאה `il.ozerishi.permission.LINK` (‏protectionLevel=signature). שתי האפליקציות חתומות באותו מפתח ומצהירות על ההרשאה באותו שם. אפליקציה אחרת מקבלת SecurityException.
- אנדרואיד 11+: העוזר צריך `<queries><package android:name="il.ozerishi.recorder"/></queries>`.
- כל קריאה רצה ב-binder thread ומסתיימת תוך פחות משנייה (פעולות על המצב: עד 900ms המתנה).

## תשובה (Bundle) - שדות שתמיד קיימים
| מפתח | סוג | משמעות |
|---|---|---|
| `ok` | boolean | הצליח |
| `api` | int | גרסת החוזה, כרגע 1 |
| `error` | String | כש-`ok=false`: הודעה בעברית, מוכנה להקראה. מתודה לא מוכרת: `"unsupported"` |

## מצב ההקלטה (חוזר מ-status, start, pause, resume, bookmark, ובשגיאה של stop)
| מפתח | סוג | משמעות |
|---|---|---|
| `state` | String | `idle` / `recording` / `paused` / `saving` |
| `elapsed_ms` | long | משך ההקלטה הנוכחית (0 כשאין) |
| `bookmarks` | int | מספר הסימניות בהקלטה הנוכחית |
| `name` | String | שם הקובץ הנוכחי (רק בזמן הקלטה) |
| `path` | String | נתיב הקובץ (רק בזמן הקלטה; ריק באנדרואיד 10+ כשיש רק content://) |
| `format` | String | `m4a` / `wav` (רק בזמן הקלטה) |

## מתודות
| מתודה | arg / extras | מחזיר בנוסף |
|---|---|---|
| `info` | - | `version` (String, למשל `v1.4`), `state`, `count` (int, מספר ההקלטות שלנו), `summary` (String בעברית: "מקליט עכשיו (01:23)" / "3 הקלטות") |
| `status` | - | מצב ההקלטה + `last` (JSON של ההקלטה האחרונה שנשמרה, אם יש) |
| `start` | `name` ב-extras או ב-arg (אופציונלי - שם לקובץ, בלי סיומת) | מצב ההקלטה. אנדרואיד 11+ כשהמקליט לא בחזית: `ok=false`, `need_activity=true`, `activity_action="il.ozerishi.recorder.action.RECORD"` - ראו למטה. כבר מקליט: `ok=false`, "כבר מקליט." |
| `pause` | - | מצב ההקלטה |
| `resume` | - | מצב ההקלטה |
| `bookmark` | - | מצב ההקלטה (סימנייה במקום הנוכחי) |
| `stop` | - | `state`; אם השמירה הסתיימה תוך 800ms: `id`, `name`, `path`, `uri` (אם יש), `duration_ms`. אחרת `state=saving` - לשאול `status` אחר כך |
| `list` | extras: `limit` (int, ‏1-200, ברירת מחדל 20), `source` (`own` ברירת מחדל / `stock` / `all`) | `count` (int, הכול לפני החיתוך), `json` (מערך הקלטות, מהחדשה לישנה) |
| `delete` | `id` ב-extras או ב-arg | - . הקלטות `stock/...` לא נמחקות. אי אפשר למחוק את ההקלטה שבהקלטה |

### התחלת הקלטה מהעוזר באנדרואיד 11+
מאנדרואיד 11 אפליקציה ברקע לא מקבלת את המיקרופון (ומאנדרואיד 12 גם לא יכולה להפעיל שירות חזית). כש-`start` מחזיר `need_activity=true`, העוזר פותח את המסך:
```java
Intent i = new Intent("il.ozerishi.recorder.action.RECORD");
i.setPackage("il.ozerishi.recorder");
i.putExtra("name", name); // אופציונלי
i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
context.startActivity(i);
```
ה-activity-alias ‏`.LinkRecord` מיוצא ומוגן באותה הרשאה. המסך נפתח ומתחיל להקליט מיד (בקשת הרשאת מיקרופון אם עוד לא ניתנה). עד אנדרואיד 10 `start` מתחיל ישירות מהרקע.

## JSON של הקלטה
```json
{"id": "הקלטה 20261210_101500.m4a", "name": "הקלטה 20261210_101500.m4a", "title": "הקלטה 20261210_101500",
 "path": "/sdcard/Ozer/recordings/הקלטה 20261210_101500.m4a", "uri": "",
 "size": 123456, "date": 1765354500000, "duration_ms": 61000,
 "format": "m4a", "source": "own", "bookmarks": [1000, 25000]}
```
- `id` - מזהה יציב לשימוש ב-`delete`: שם הקובץ; להקלטות המקליט המקורי `"stock/" + שם`.
- `path` ריק כשיש רק `uri` (content:// של MediaStore, אנדרואיד 10+). `uri` ריק כשיש נתיב.
- `date` במילישניות (epoch). `duration_ms` = ‏-1 כשעוד לא חושב.
- `format`: `m4a` / `wav` / `amr` (המקליט המקורי) / `3gp`...
- `source`: `own` / `stock`. `bookmarks`: מילישניות מתחילת ההקלטה.

## העוזר כשירות למקליט (הכיוון ההפוך): תמלול
החוזה מוגדר בעוזר (ecosystem 2.3 שלב ב', ‏`LinkProvider.java`). המקליט משתמש בו ב-`OzerLink.java`, ורק ב-`call`:

- Authority: `content://il.ozerishi.link`, מוגן ב-`il.ozerishi.permission.LINK` (אותה הרשאה). בכל קריאה try/catch: עוזר ישן בלי Provider, או בלי הרשאה, פשוט לא מציע תמלול.
- `info` -> `ok`, `api`, `version`, `transcribe` (boolean). הכפתור "תמלל" ברשימה מוצג רק כש-`transcribe=true` וההקלטה היא שלנו (לא של המקליט המקורי).
- `transcript` (extras: `path`) -> `ok`, `ready`, `text`, `out`. נשאל לפני השליחה: אם התמלול כבר מוכן, מציגים אותו.
- `transcribe` (extras: `path` - נתיב מלא לקובץ; WAV מונו 16kHz הכי מהיר) -> מיד: `ok`, `queued` (כמה לפניו בתור), `out` (נתיב ה-txt, `Ozer/תמלולים/<שם>.txt`). בכישלון `ok=false` ו-`error` בעברית.
- בסיום, broadcast ‏`il.ozerishi.action.TRANSCRIBED` עם `receiverPermission=il.ozerishi.permission.LINK`: `path`, `out`, `ok`, `text` (עד 4000 תווים), `error`. המקליט מאזין לו (receiver דינמי) כל עוד רשימת ההקלטות פתוחה, ומציג את התוצאה.
- הקלטה בלי נתיב קובץ (אנדרואיד 10 ומעלה, רק `content://`) לא נשלחת: מוצגת הודעה שאי אפשר כרגע.
- הקריאות רצות ברקע (לא בתהליכון הראשי).
