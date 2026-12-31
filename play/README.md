# AI Walking – Google Play upload kit

Everything to type into Play Console, in the order Play asks for it.
Files: `graphics/` (icon, feature graphic, screenshots), `../docs/privacy.html` (privacy policy page),
the bundle is built to `app/build/outputs/bundle/release/app-release.aab`.

---

## 0. Before the first upload (one time)

| Step | Who | Notes |
|---|---|---|
| Play developer account | you | $25, identity check. Personal account. |
| Privacy policy online | you (or me, with OK) | Publish `docs/privacy.html` (GitHub Pages: repo Settings → Pages → branch `main`, folder `/docs`). URL becomes `https://gadinassi.github.io/WalkRun/privacy.html`. Pages needs the repo public (or a paid plan). |
| Google Cloud OAuth: remove `gmail.send` | you | APIs & Services → OAuth consent screen → Data access: remove the Gmail scope. The app no longer uses it. Keep `drive.appdata`. |
| Google Cloud OAuth: Play signing key | you, after the first upload | Play Console → Test and release → App integrity → App signing: copy the **App signing key SHA-1**. In Google Cloud → Credentials → Create OAuth client ID → Android, package `com.gadinassi.walkrun`, that SHA-1. Also add one for the **upload key** SHA-1 `FE:92:94:D3:BA:0E:AA:56:90:12:CA:D6:DF:B3:78:B2:14:EE:83:03` (for testing a locally built release). Without this, sign-in and Drive backup fail for Play installs. |
| OAuth consent screen → Publish app | you | Status "In production". `drive.appdata` is not a sensitive scope, so no review. |
| AdMob | you, after publishing | AdMob → Apps → AI Walking → link to the Play listing. |

---

## 1. Create app

- App name: **AI Walking – הליכה וריצה**
- Default language: **Hebrew (iw-IL)**
- App or game: App · Free · Contains ads: **Yes**

## 2. Store listing

Two listings: the default (Hebrew) and a translation. Play Console → Grow users → Store presence →
Main store listing → **Manage translations → Add your own translations → English (United States) – en-US**.
Each language has its own name, descriptions and screenshots; the icon and feature graphic can be shared.
The app itself shows English on any phone that is not set to Hebrew (and can be switched in Settings → Display).

### Hebrew (default, iw-IL)

**App name (≤30):** AI Walking – הליכה וריצה

**Short description (≤80):**
מעקב הליכה וריצה: מסלולים, אינטרוולים, תוכניות אימון, דופק, יעדים ושיאים.

**Full description:**
AI Walking מקליטה את ההליכה או הריצה שלך, בונה לך אימונים ומראה איך אתה משתפר.

אימון
• מסלול על המפה, מרחק, קצב, צעדים, קצב צעדים, קלוריות וטיפוס
• הודעות קוליות: זמן, קצב, סיכום לכל קילומטר ותזכורת ליעד השבועי והחודשי
• אינטרוולים חכמים: ממשיכים לרוץ? ההליכה מתחילה כשמפסיקים לרוץ
• דופק מרצועת Bluetooth או משעון דרך Health Connect, עם אזורי דופק
• שליטה במוזיקה ממסך האימון, ושעון Wear OS

אשף ותוכניות
• אשף אימון: בוחרים זמן ומטרה (שריפת קלוריות, כושר, מהירות, 5 ק"מ, 10 ק"מ, חצי מרתון, מרתון ועוד), והאימון נבנה לפי ההיסטוריה, הגיל והמשקל שלך
• תוכנית של כמה שבועות שעולה בהדרגה, עם שבוע קל כל שבוע רביעי
• תוכנית "מ-0 ל-5 ק"מ" למתחילים

מסלולים
• תכנון מסלול כמו באפליקציית ניווט: התחלה מהבית, מהעבודה, מכתובת או מהמיקום שלך, עצירות בדרך וחזרה להתחלה
• סיבוב אוטומטי באורך שבוחרים (2–10 ק"מ)
• הנחיות קוליות בכל פנייה, ומסגרת התקדמות עם האחוז
• חזרה על מסלול קודם והשוואה אליו בזמן אמת

התקדמות
• שיאים אישיים, זמן צפוי ל-5 ק"מ, 10 ק"מ וחצי מרתון
• עומס אימונים והמלצת התאוששות
• יעדים שבועיים וחודשיים, יעד צעדים יומי, לוח שנה ורצף ימים
• 21 הישגים, וסיכום שנה לשיתוף
• המלצה ותוכנית שבועית מ-Gemini בתוך האפליקציה (עם מפתח אישי), או דרך עוזר AI לבחירתך, עם הנחיה בקול לפי הקצב, הסבבים והדופק שבתוכנית, ועדכון התוכנית אחרי כל אימון לפי מה שהיה והתחזית

עוד
• מזג אוויר ואזהרת חום, שיתוף ב-WhatsApp, ייצוא GPX ל-Strava
• גיבוי ל-Google Drive שלך
• עברית ואנגלית, מצב כהה

הנתונים נשמרים במכשיר שלך. נתוני בריאות לא נשלחים לאף אחד.

### English (en-US)

**App name (≤30):** AI Walking: Walk & Run Tracker

**Short description (≤80):**
Walk & run tracker: routes, intervals, training plans, heart rate and goals.

**Full description:**
AI Walking records your walks and runs, builds workouts for you and shows how you improve.

WORKOUTS
• Route map, distance, pace, steps, cadence, calories and climb
• Voice updates: time, pace, a summary of every kilometer, and reminders of your weekly and monthly goals
• Smart intervals: still running when the run ends? The walk starts when you actually stop
• Heart rate from a Bluetooth strap or your watch via Health Connect, with heart rate zones
• Music controls on the workout screen, and a Wear OS watch app

WIZARD AND PLANS
• Workout wizard: pick your time and goal (burn calories, fitness, speed, 5K, 10K, half marathon, marathon and more) and get a workout built from your history, age and weight
• Multi-week programs that build up gradually, with an easy week every fourth week
• A couch-to-5K plan for beginners

ROUTES
• Plan routes like a navigation app: start from home, work, an address or where you are, add stops and return to the start
• Automatic loop routes of the length you choose (2–10 km)
• Spoken turn-by-turn guidance and a progress bar with the percent done
• Repeat a past route and race your earlier self live

PROGRESS
• Personal records and predicted 5K, 10K and half-marathon times
• Training load and recovery advice
• Weekly and monthly goals, a daily step goal, calendar and streaks
• 21 achievements and a shareable year in review
• Advice and a weekly plan from Gemini inside the app (with your own key), or through the AI assistant of your choice, with voice guidance by the pace, rounds and heart rate of the plan, and an update of the plan after each workout by how it went and by the forecast

MORE
• Weather and heat warnings, WhatsApp sharing, GPX export for Strava
• Backup to your own Google Drive
• English and Hebrew, dark mode

Your data stays on your device. Health data is never shared.

### Both

**Category:** Health & Fitness · **Tags:** Running, Walking, Fitness tracking · **Email:** gnassi@gmail.com · **Privacy policy:** the Pages URL above.

**Graphics:** `graphics/icon-512.png`, `graphics/feature-1024x500.png` (shared), phone screenshots 1080×2160:
Hebrew `graphics/screen-*.png`, English `graphics/en/screen-*.png`.

## 3. App content

**Privacy policy:** URL above.

**App access:** All functionality is available without special access. Sign-in is optional ("המשך בלי חשבון" on the first screen).

**Ads:** Yes, the app contains ads (one app-open ad, Google AdMob, from day 20 after install).

**Content rating (IARC):** Category "All other app types" / utility-fitness. No violence, sexuality, language, drugs, gambling. Users do not interact or share content with each other (WhatsApp share is the user's own action through the share sheet). Shares location? → **No** (location is not shared with other users). Expected rating: Everyone / 3+.

**Target audience:** 18 and over (avoids the Families policy; ads are not certified for children).

**News app:** No. **COVID app:** No. **Government app:** No. **Financial features:** None.

**Health apps declaration:** Yes – Activity and fitness tracking. Not a medical device.

### Data safety

Encrypted in transit: **Yes** (all network calls are HTTPS). Users can request deletion: **Yes** (delete workouts in the app, uninstall, delete the Drive backup).

| Data type | Collected | Shared | Optional | Purpose | Notes |
|---|---|---|---|---|---|
| Location → Approximate | Yes | Yes (MET Norway weather, AdMob by IP) | No | App functionality; Advertising | Weather request is processed ephemerally |
| Location → Precise | Yes | Yes (FOSSGIS routing server, when a route follows streets; the phone's address service) | Yes (a route that follows streets, address search, a workout) | App functionality | Routing: the points of a planned route, and the current location when the user leaves such a route during a workout. Sent over HTTPS with no name or id; the routing server keeps request logs, so not "ephemeral". Also in the user's own Drive backup |
| Personal info → Name, Email | Yes | No | Yes | Account management; App functionality | Only when signing in / backup |
| Health and fitness → Health info (weight), Fitness info (heart rate, steps, workouts) | Yes | Yes (Google Gemini API) | Yes | App functionality | The user's own Drive backup. Gemini: only with the user's own key and after a tap on "Send to Gemini", with the text shown first; with a free key Google may use it to improve its products, so weight, age and heart rate are off by default |
| App activity → App interactions | Yes | Yes (AdMob) | No | Advertising; Analytics | Collected by the ads SDK |
| App info and performance → Diagnostics | Yes | Yes (AdMob) | No | Advertising; Fraud prevention | Collected by the ads SDK |
| Device or other IDs | Yes | Yes (AdMob) | No | Advertising; Fraud prevention | Advertising ID |

(Data that never leaves the phone does not need to be declared. Health data is declared only because of the optional Drive backup – the conservative answer. Precise location is declared because it is sent to the routing server.)

**Advertising ID declaration:** Yes, the app uses the advertising ID – Advertising.

### Health Connect permissions (Play Console → App content → Health apps)

| Permission | Justification |
|---|---|
| WRITE_EXERCISE, WRITE_DISTANCE, WRITE_STEPS, WRITE_TOTAL_CALORIES_BURNED | Saves each workout the user records in AI Walking (walk or run session, distance, steps, calories) so it appears in their other health apps. |
| READ_HEART_RATE | Shows heart rate measured by the user's watch (for example Garmin) during an AI Walking workout, with heart rate zones and averages in the workout summary. |
| READ_WEIGHT | Shows the user's weighings of the last year, from a smart scale or health app, in the weight log with a chart and the BMI, and uses the latest one to calculate workout calories. |
| READ_STEPS | Shows the user's steps for the whole day against their daily step goal on the home screen (the phone or watch counts them all day, not only during AI Walking workouts). |

Data from Health Connect is not shared and not used for ads (Limited Use).

### Foreground service – location (Play Console → App content → Foreground service permissions)

- Type: **location**. Task: recording a walk or run the user started, with the screen off. The user sees an ongoing notification with pause/stop, and the service stops when the workout ends.
- No background location permission is requested.
- **Video:** you record it (≤ 30 s): open AI Walking → ▶ → lock the screen → show the notification → unlock → ■ stop → summary. Upload to YouTube as unlisted and paste the link.

### Activity recognition

Used for the phone step counter during a workout (steps and cadence).

## 4. Testing (required for new personal accounts)

Closed testing track → create an email list with **at least 12 testers** → upload the AAB → testers opt in from the link and keep the app for **14 days in a row**. Then "Apply for production".

## 5. Every release

1. Raise `versionCode` (and `versionName`) in `app/build.gradle.kts`, and in `wear/build.gradle.kts` (watch = 1,000,000 + phone).
2. `.\gradlew.bat :app:bundleRelease :wear:bundleRelease` → upload `app/build/outputs/bundle/release/app-release.aab`, and the watch bundle `wear/.../wear-release.aab` in the Wear OS form factor track.
3. Release notes in both languages: a short "מה חדש" (he) and "What's new" (en-US).
