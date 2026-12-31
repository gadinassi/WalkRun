package com.example.walkrun

import android.content.Intent
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.walkrun.data.*
import com.example.walkrun.report.Gemini
import com.example.walkrun.report.Weather
import com.example.walkrun.util.Lang
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** The whole way in the real app, with a fake Gemini: a key, a request, the answer, the approval, and what changed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w392dp-h850dp-xhdpi", application = WalkRunApp::class)
class CoachFlowTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WalkRunApp>()
    private val today = LocalDate.now()
    private val key = "AQ.fake-key-for-the-test_0123456789"

    private fun day(i: Long, type: String, he: String, en: String, vararg v: Pair<String, Any>) = JSONObject()
        .put("date", "${today.plusDays(i)}").put("type", type).put("note", if (Lang.isHebrew) he else en).apply { v.forEach { put(it.first, it.second) } }

    private fun answer(): String {
        val he = Lang.isHebrew
        val days = listOf(
            day(1, "WALK", "קצב שבו אפשר לדבר", "A pace you can talk at", "km" to 5, "fast_pace" to "9:00", "slow_pace" to "10:00", "zone_from" to 2, "zone_to" to 2, "report_every_km" to 1),
            day(2, "REST", "", ""),
            day(3, "RUN", "לא למהר בסבבים הראשונים", "Do not rush the first rounds", "repeats" to 6, "fast_part_seconds" to 60, "easy_part_seconds" to 120, "warmup_minutes" to 6, "cooldown_minutes" to 5,
                "fast_pace" to "6:30", "slow_pace" to "10:30", "zone_from" to 3, "zone_to" to 4, "report_every_km" to 1),
            day(4, "REST", "", ""),
            day(5, "WALK", "האימון הארוך של השבוע", "The long workout of the week", "km" to 6.5, "fast_pace" to "9:15", "slow_pace" to "10:15", "zone_from" to 2, "zone_to" to 3, "report_every_km" to 1),
            day(6, "REST", "", ""),
            day(7, "WALK", "הליכה קלה, להתאושש", "Easy walk, to recover", "minutes" to 35, "fast_pace" to "10:00", "slow_pace" to "11:30", "zone_from" to 1, "zone_to" to 2, "report_every_minutes" to 10)
        )
        return JSONObject().put("summary", if (he) "בסיס טוב והתמדה יפה: 3 אימונים בשבוע. הגיע הזמן להוסיף מעט עצימות." else "A good base and steady training: 3 workouts a week. It is time to add a little intensity.")
            .put("good", JSONArray(if (he) listOf("אתה מתאמן בקביעות כבר חודשיים.", "הקצב יציב לאורך האימון.") else listOf("You have trained regularly for two months.", "Your pace is steady along the workout.")))
            .put("improve", JSONArray(if (he) listOf("כל האימונים באותו קצב. אימון סבבים אחד בשבוע ישפר את הכושר.") else listOf("All workouts are at the same pace. One interval workout a week will improve your fitness.")))
            .put("care", JSONArray(if (he) listOf("להתחיל בחימום, ולעצור אם יש כאב.", "לשתות לפני האימון ואחריו.") else listOf("Start with a warm-up, and stop if something hurts.", "Drink before and after the workout.")))
            .put("days", JSONArray(days)).toString()
    }

    private var sent = ""
    private fun prepare(lang: String) {
        Lang.force(lang)
        GeminiKey.vault = object : GeminiKey.Vault { override fun seal(plain: ByteArray) = plain.reversedArray(); override fun open(sealed: ByteArray) = sealed.reversedArray() }
        Gemini.http = Gemini.Http { _, k, body ->
            if (k != key) 400 to """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT"}}"""
            else if (body == null) 200 to """{"models":[{"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent"]}]}"""
            else { sent = body; Thread.sleep(1500); 200 to JSONObject().put("candidates", JSONArray().put(JSONObject().put("finishReason", "STOP").put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", answer())))))).toString() }
        }
        val place = Weather.Place("32.08", "34.78")
        val entries = (0L..40L).joinToString(",") { i ->
            val at = today.atStartOfDay().plusHours(i * 6)
            val n = java.time.temporal.ChronoUnit.DAYS.between(today, at.toLocalDate())
            val (code, mm) = when { n == 3L && at.hour < 12 -> "rain" to 5.0; n == 5L -> "clearsky_day" to 0.0; else -> "partlycloudy_day" to 0.0 }
            """{"time":"${at.toInstant(ZoneOffset.UTC)}","data":{"instant":{"details":{"air_temperature":${if (at.hour == 12) 19.0 else 13.0},"relative_humidity":60.0,"wind_speed":2.0}},"next_6_hours":{"summary":{"symbol_code":"$code"},"details":{"precipitation_amount":$mm}}}}"""
        }
        File(app.cacheDir, "forecast.txt").writeText(listOf("$place", Long.MAX_VALUE, System.currentTimeMillis(), "", """{"properties":{"timeseries":[$entries]}}""").joinToString("\n"))
        runBlocking {
            app.settings.saveAccount(Account("Gadi", "local")); app.settings.setForecastPlace(place)
            app.settings.saveProfile(UserProfile(170, 80.0, today.minusYears(51), Sex.MALE))
            app.settings.setAiWishes(AiWishes(setOf(AiGoal.HEALTH, AiGoal.FITNESS), emptySet(), "SECRETNOTE knee"))
            for (i in 0L..24L) app.database.workoutDao().insertWorkout(TestData.workout(id = i + 1, distanceM = 5000.0, durationMs = 48 * 60_000L,
                startTime = today.minusDays(i * 7 / 3).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()).copy(avgHr = 117))
        }
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }
    private fun has(s: String) = runCatching { rule.onAllNodes(hasText(s, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        .onFailure { if (!rule.mainClock.autoAdvance) println("SHOTLOG-HAS $s ${System.currentTimeMillis()} ${it.toString().take(1500)}") }.getOrDefault(false)
    private fun wait(s: String) = try { rule.waitUntil(20_000) { has(s) } } catch (e: Throwable) { runCatching { captureScreenRoboImage("shots/debug.png") }; throw AssertionError("no: $s", e) }
    /** Dialogs with a text field have a blinking cursor, so the time is moved by hand. */
    private fun waitTicking(s: String) { rule.mainClock.autoAdvance = false; tick(20); captureScreenRoboImage("shots/tmp.png"); val end = System.currentTimeMillis() + 20_000; while (!has(s)) { if (System.currentTimeMillis() > end) { runCatching { captureScreenRoboImage("shots/debug.png") }; throw AssertionError("no: $s") }; tick(10) }; tick(10) }
    private fun tick(n: Int = 15) { repeat(n) { rule.mainClock.advanceTimeBy(100); Thread.sleep(20) }; captureScreenRoboImage("shots/tmp.png") }

    private fun step(name: String) { captureScreenRoboImage("shots/$name.png"); println("SHOTLOG-STEP $name ${System.currentTimeMillis() % 1000000}") }

    @Test(timeout = 240_000) @Config(qualifiers = "iw-rIL-w392dp-h1500dp-xhdpi") fun connectHe() {
        prepare(Lang.HE)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_AI_PLAN, true)).use {
            wait("הזנת מפתח וחיבור"); rule.waitForIdle(); step("coach_1start")
            // The link opens the page of Google where a key is made.
            rule.onNodeWithText("אין לך מפתח? קבלת מפתח מ-Google ↗").performClick()
            var next = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
            while (next != null && next.action != Intent.ACTION_VIEW) next = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
            assertEquals("https://aistudio.google.com/apikey", next!!.dataString)
            rule.mainClock.autoAdvance = false
            fun open() { rule.onNodeWithText("הזנת מפתח וחיבור").performClick(); tick(20) }
            open(); step("coach_2key")
            rule.onNode(hasSetTextAction()).performTextInput("a-wrong-key-that-is-long-enough"); tick()
            rule.onNode(hasText("אני בן 18", substring = true)).performClick(); tick()
            rule.onNodeWithText("בדיקה ושמירה").performClick(); tick(40); step("coach_3wrong")
            assertTrue(has("Google לא קיבלה את המפתח"))
            assertNull(GeminiKey.load(app))
            rule.onNodeWithText("ביטול").performClick(); tick(20)
            open()
            rule.onNode(hasSetTextAction()).performTextInput(key); tick()
            rule.onNode(hasText("אני בן 18", substring = true)).performClick(); tick()
            rule.onNodeWithText("בדיקה ושמירה").performClick(); tick(40); step("coach_4ready")
            assertFalse(has("אין לך מפתח?"))
            assertEquals(GeminiKey.Saved(key, false), GeminiKey.load(app))
            assertFalse(File(app.noBackupFilesDir, "gemini.key").readText().contains(key))
            // The key is nowhere in the settings, which are in the backup.
            assertTrue(File(app.filesDir, "datastore").walk().filter { it.isFile }.none { key in it.readBytes().decodeToString() })
            rule.onNodeWithText("קבלת המלצה").performClick(); tick(30); step("coach_5send")
            rule.onNodeWithText("שליחה ל-Gemini").performClick(); tick(5); step("coach_6wait")
            Thread.sleep(2500); tick(30); step("coach_7answer")
            assertTrue(has("ההערכה שלך"))
        }
        val prompt = JSONObject(sent).getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        println("SHOTLOG-PROMPT"); println(prompt); println("SHOTLOG-END")
        // A free key: nothing personal without a choice.
        listOf("SECRETNOTE", "גיל 51", "BMI", "דופק ממוצע", "ק\"ג", "```", key, "Gadi").forEach { assertFalse(it, it in prompt) }
    }

    private fun result(lang: String, name: String, get: String, send: String, title: String, approve: String, today1: String, dark: Boolean) {
        prepare(lang)
        runBlocking { app.settings.saveDisplay(DisplaySettings(theme = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) }
        GeminiKey.save(app, GeminiKey.Saved(key, true))
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_AI_PLAN, true)).use {
            wait(get); rule.mainClock.autoAdvance = false; rule.onNodeWithText(get).performScrollTo().performClick()
            waitTicking(send); rule.onNodeWithText(send).performClick(); tick()
            rule.mainClock.autoAdvance = true
            wait(title); rule.waitForIdle(); captureScreenRoboImage("shots/${name}_answer.png")
            rule.onNodeWithText(approve).performScrollTo().performClick()
            rule.waitUntil(20_000) { runBlocking { app.settings.aiPlan.first() } != null }
            wait(today1); rule.waitForIdle(); Thread.sleep(300); rule.waitForIdle(); captureScreenRoboImage("shots/${name}_plan.png")
        }
        runBlocking {
            val t = app.settings.training.first()
            val a = app.settings.announce.first()
            println("SHOTLOG $t"); println("SHOTLOG $a")
            assertEquals(listOf(60, 120, 6), listOf(t.workSec, t.restSec, t.repeats))
            assertEquals(540 to 690, t.fastPaceSec to t.slowPaceSec)
            assertFalse(t.intervals || t.paceAlert)
            assertEquals(1.0, a.distanceKm, 0.0)
            assertNotNull(app.settings.aiAdvice.first())
            assertEquals(7, app.settings.aiPlan.first()!!.days.size)
        }
    }

    private fun site(lang: String, name: String, get: String, send: String, title: String) {
        prepare(lang)
        runBlocking { app.settings.saveDisplay(DisplaySettings(theme = ThemeMode.LIGHT)) }
        GeminiKey.save(app, GeminiKey.Saved(key, true))
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_AI_PLAN, true)).use {
            wait(get); rule.mainClock.autoAdvance = false; rule.onNodeWithText(get).performScrollTo().performClick()
            waitTicking(send); rule.onNodeWithText(send).performClick(); tick()
            rule.mainClock.autoAdvance = true
            wait(title); rule.waitForIdle(); captureScreenRoboImage("shots/${name}.png")
        }
    }
    @Test @Config(qualifiers = "iw-rIL-w392dp-h790dp-xhdpi") fun siteHe() = site(Lang.HE, "gem_he", "קבלת המלצה", "שליחה ל-Gemini", "ההערכה שלך")
    @Test @Config(qualifiers = "en-rUS-w392dp-h790dp-xhdpi") fun siteEn() = site(Lang.EN, "gem_en", "Get advice", "Send to Gemini", "Your assessment")

    @Test @Config(qualifiers = "iw-rIL-w392dp-h2700dp-xhdpi") fun resultHe() = result(Lang.HE, "res_he", "קבלת המלצה", "שליחה ל-Gemini", "ההערכה שלך", "אישור התוכנית", "השבוע במבט אחד", false)
    @Test @Config(qualifiers = "en-rUS-w392dp-h2700dp-xhdpi") fun resultEn() = result(Lang.EN, "res_en", "Get advice", "Send to Gemini", "Your assessment", "Approve the plan", "The week at a glance", false)
}
