# WalkRun – Google Play upload kit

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
| Weather service | you decide | Open-Meteo free API is for non-commercial use; with ads the app is commercial. Either a paid Open-Meteo plan, or I switch to another source. |
| AdMob | you, after publishing | AdMob → Apps → WalkRun → link to the Play listing. |

---

## 1. Create app

- App name: **WalkRun – הליכה וריצה**
- Default language: **Hebrew (iw-IL)**
- App or game: App · Free · Contains ads: **Yes**

## 2. Store listing

**Short description (he, ≤80):**
מעקב הליכה וריצה: מסלול, קצב, דופק, אינטרוולים, יעדים ושיאים אישיים.

**Full description (he):**
WalkRun מקליטה את ההליכה או הריצה שלך ומראה לך איך אתה משתפר.

• מסלול על המפה, מרחק, קצב, צעדים, קלוריות וטיפוס
• הודעות קוליות בעברית: זמן, קצב וסיכום לכל קילומטר
• אינטרוולים ותוכנית אימונים, עם חימום של 5 דקות
• דופק מרצועת Bluetooth או משעון דרך Health Connect, עם אזורי דופק
• חזרה על מסלול קודם והשוואה אליו בזמן אמת, ומסגרת התקדמות סביב המסך
• מסלולים מתוכננים עם ניווט
• שיאים אישיים, זמן צפוי ל-5 ול-10 ק"מ, עומס אימונים והמלצת התאוששות
• יעדים שבועיים וחודשיים, לוח שנה ורצף ימים
• מזג אוויר ואזהרת חום, שיתוף ב-WhatsApp, ייצוא GPX ל-Strava
• שליטה במוזיקה מתוך מסך האימון
• גיבוי ל-Google Drive שלך

הנתונים נשמרים במכשיר שלך. נתוני בריאות לא נשלחים לאף אחד.

**Short description (en):** Walk and run tracker: route, pace, heart rate, intervals, goals and records.

**Full description (en):**
WalkRun records your walks and runs and shows you how you improve.
• Route map, distance, pace, steps, calories and climb
• Voice updates: time, pace and a summary of every kilometer
• Intervals and a training plan, with a 5-minute warm-up
• Heart rate from a Bluetooth strap or a watch via Health Connect, with zones
• Repeat a past route and race it live, with a progress frame around the screen
• Planned routes with turn-by-turn guidance
• Personal records, predicted 5 and 10 km times, training load and recovery advice
• Weekly and monthly goals, calendar and streaks
• Weather and heat warning, WhatsApp sharing, GPX export for Strava
• Music controls on the workout screen
• Backup to your own Google Drive
Your data stays on your device. Health data is never shared.

**Category:** Health & Fitness · **Email:** gnassi@gmail.com · **Privacy policy:** the Pages URL above.

**Graphics:** `graphics/icon-512.png`, `graphics/feature-1024x500.png`, `graphics/screen-*.png` (phone, 1080×2424).

## 3. App content

**Privacy policy:** URL above.

**App access:** All functionality is available without special access. Sign-in is optional ("המשך בלי חשבון" on the first screen).

**Ads:** Yes, the app contains ads (one app-open ad, Google AdMob).

**Content rating (IARC):** Category "All other app types" / utility-fitness. No violence, sexuality, language, drugs, gambling. Users do not interact or share content with each other (WhatsApp share is the user's own action through the share sheet). Shares location? → **No** (location is not shared with other users). Expected rating: Everyone / 3+.

**Target audience:** 18 and over (avoids the Families policy; ads are not certified for children).

**News app:** No. **COVID app:** No. **Government app:** No. **Financial features:** None.

**Health apps declaration:** Yes – Activity and fitness tracking. Not a medical device.

### Data safety

Encrypted in transit: **Yes** (all network calls are HTTPS). Users can request deletion: **Yes** (delete workouts in the app, uninstall, delete the Drive backup).

| Data type | Collected | Shared | Optional | Purpose | Notes |
|---|---|---|---|---|---|
| Location → Approximate | Yes | Yes (Open-Meteo weather, AdMob by IP) | No | App functionality; Advertising | Weather request is processed ephemerally |
| Location → Precise | Yes | No | Yes (only during a workout) | App functionality | Only to the user's own Drive backup |
| Personal info → Name, Email | Yes | No | Yes | Account management; App functionality | Only when signing in / backup |
| Health and fitness → Health info (weight), Fitness info (heart rate, steps, workouts) | Yes | No | Yes | App functionality | Only to the user's own Drive backup |
| App activity → App interactions | Yes | Yes (AdMob) | No | Advertising; Analytics | Collected by the ads SDK |
| App info and performance → Diagnostics | Yes | Yes (AdMob) | No | Advertising; Fraud prevention | Collected by the ads SDK |
| Device or other IDs | Yes | Yes (AdMob) | No | Advertising; Fraud prevention | Advertising ID |

(Data that never leaves the phone does not need to be declared. Precise location and health data are declared only because of the optional Drive backup – the conservative answer.)

**Advertising ID declaration:** Yes, the app uses the advertising ID – Advertising.

### Health Connect permissions (Play Console → App content → Health apps)

| Permission | Justification |
|---|---|
| WRITE_EXERCISE, WRITE_DISTANCE, WRITE_STEPS, WRITE_TOTAL_CALORIES_BURNED | Saves each workout the user records in WalkRun (walk or run session, distance, steps, calories) so it appears in their other health apps. |
| READ_HEART_RATE | Shows heart rate measured by the user's watch (for example Garmin) during a WalkRun workout, with heart rate zones and averages in the workout summary. |
| READ_WEIGHT | Uses the user's latest weight from a smart scale or health app to calculate workout calories. |

Data from Health Connect is not shared and not used for ads (Limited Use).

### Foreground service – location (Play Console → App content → Foreground service permissions)

- Type: **location**. Task: recording a walk or run the user started, with the screen off. The user sees an ongoing notification with pause/stop, and the service stops when the workout ends.
- No background location permission is requested.
- **Video:** you record it (≤ 30 s): open WalkRun → ▶ → lock the screen → show the notification → unlock → ■ stop → summary. Upload to YouTube as unlisted and paste the link.

### Activity recognition

Used for the phone step counter during a workout (steps and cadence).

## 4. Testing (required for new personal accounts)

Closed testing track → create an email list with **at least 12 testers** → upload the AAB → testers opt in from the link and keep the app for **14 days in a row**. Then "Apply for production".

## 5. Every release

1. Raise `versionCode` (and `versionName`) in `app/build.gradle.kts`, and in `wear/build.gradle.kts` (watch = 1,000,000 + phone).
2. `.\gradlew.bat :app:bundleRelease :wear:bundleRelease` → upload `app/build/outputs/bundle/release/app-release.aab`, and the watch bundle `wear/.../wear-release.aab` in the Wear OS form factor track.
3. Release notes (he): short "מה חדש".
