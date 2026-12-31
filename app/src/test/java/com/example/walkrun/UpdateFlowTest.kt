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
import com.example.walkrun.tracking.TrackingSnapshot
import com.example.walkrun.tracking.TrackingStore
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

/** After a workout: the summary, the request for an update, what changes, the approval, and the plan after it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w392dp-h850dp-xhdpi", application = WalkRunApp::class)
class UpdateFlowTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WalkRunApp>()
    private val today = LocalDate.now()
    private val key = "AQ.fake-key-for-the-test_0123456789"

    private fun day(i: Long, type: String, he: String, en: String, vararg v: Pair<String, Any>) = JSONObject()
        .put("date", "${today.plusDays(i)}").put("type", type).put("note", if (Lang.isHebrew) he else en).apply { v.forEach { put(it.first, it.second) } }

    private fun answer(): String {
        val he = Lang.isHebrew
        val days = listOf(
            // Shorter and easier after a hard workout.
            day(1, "WALK", "להתאושש אחרי הסבבים", "Recover after the rounds", "minutes" to 30, "fast_pace" to "10:00", "slow_pace" to "11:30", "zone_from" to 1, "zone_to" to 2, "report_every_minutes" to 10),
            day(2, "REST", "", ""),
            // The storm of the 4th day: that walk moved to the 5th, and the walk of the 3rd stays (its heart rate comes as a zone).
            day(3, "WALK", "עדיף בצהריים", "Better at noon", "km" to 5, "fast_pace" to "9:00", "slow_pace" to "10:00", "zone_from" to 2, "zone_to" to 2, "report_every_km" to 1),
            day(4, "REST", "", ""),
            day(5, "WALK", "האימון הארוך של השבוע", "The long workout of the week", "km" to 6.5, "fast_pace" to "9:15", "slow_pace" to "10:15", "zone_from" to 2, "zone_to" to 3, "report_every_km" to 1),
            day(6, "REST", "", ""),
            day(7, "RUN", "סבב אחד פחות", "One round less", "repeats" to 5, "fast_part_seconds" to 60, "easy_part_seconds" to 120, "warmup_minutes" to 6, "cooldown_minutes" to 5,
                "fast_pace" to "6:40", "slow_pace" to "10:30", "zone_from" to 3, "zone_to" to 4, "report_every_km" to 1)
        )
        return JSONObject().put("summary", if (he) "סיימת את כל הסבבים, אבל הדופק היה גבוה מהמתוכנן." else "You finished all the rounds, but your heart rate was higher than planned.")
            .put("good", JSONArray(if (he) listOf("השלמת את כל 6 הסבבים.") else listOf("You completed all 6 rounds.")))
            .put("improve", JSONArray(if (he) listOf("הסבבים הראשונים היו מהירים מדי.") else listOf("The first rounds were too fast.")))
            .put("changes", JSONArray(if (he) listOf("מחר הליכה קצרה וקלה, כדי להתאושש.", "ההליכה הארוכה עברה ביום אחד בגלל הסופה.") else listOf("A short, easy walk tomorrow, to recover.", "The long walk moved by one day because of the storm.")))
            .put("care", JSONArray(if (he) listOf("אם יש כאב, לנוח יום נוסף.") else listOf("If something hurts, rest one more day.")))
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
            val (code, mm) = when { n == 4L -> "heavyrainandthunder" to 12.0; n == 5L -> "clearsky_day" to 0.0; else -> "partlycloudy_day" to 0.0 }
            """{"time":"${at.toInstant(ZoneOffset.UTC)}","data":{"instant":{"details":{"air_temperature":${if (at.hour == 12) 19.0 else 13.0},"relative_humidity":60.0,"wind_speed":2.0}},"next_6_hours":{"summary":{"symbol_code":"$code"},"details":{"precipitation_amount":$mm}}}}"""
        }
        File(app.cacheDir, "forecast.txt").writeText(listOf("$place", Long.MAX_VALUE, System.currentTimeMillis(), "", """{"properties":{"timeseries":[$entries]}}""").joinToString("\n"))
        runBlocking {
            app.settings.saveAccount(Account("Gadi", "local")); app.settings.setForecastPlace(place)
            app.settings.saveProfile(UserProfile(170, 80.0, today.minusYears(51), Sex.MALE))
            app.settings.setAiWishes(AiWishes(setOf(AiGoal.HEALTH, AiGoal.FITNESS), emptySet(), "SECRETNOTE knee"))
            for (i in 0L..24L) app.database.workoutDao().insertWorkout(TestData.workout(id = i + 1, distanceM = 5000.0, durationMs = 48 * 60_000L,
                startTime = today.minusDays(i * 7 / 3).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()).let { if (i == 0L) it.copy(type = "RUN", distanceM = 3600.0, durationMs = 27 * 60_000L, avgHr = 158, maxHr = 171) else it.copy(avgHr = 117) })
            val m = if (Lang.isHebrew) "" else ""
            app.settings.setAiPlan(AiPlan(listOf(
                AiDay(today.minusDays(2), WorkoutType.WALK, km = 5.0, paceSec = 540, slowSec = 600, pulse = AiDay.Pulse(101, 118), voice = AiDay.Voice(km = 1.0)),
                AiDay(today.minusDays(1), null),
                AiDay(today, WorkoutType.RUN, rounds = AiDay.Rounds(6, 60, 120, 6, 5), paceSec = 390, slowSec = 630, pulse = AiDay.Pulse(118, 152), voice = AiDay.Voice(km = 1.0)),
                AiDay(today.plusDays(1), WorkoutType.WALK, km = 5.0, paceSec = 540, slowSec = 600, pulse = AiDay.Pulse(101, 118), voice = AiDay.Voice(km = 1.0), note = m),
                AiDay(today.plusDays(2), null),
                AiDay(today.plusDays(3), WorkoutType.WALK, km = 5.0, paceSec = 540, slowSec = 600, pulse = AiDay.Pulse(101, 118), voice = AiDay.Voice(km = 1.0)),
                AiDay(today.plusDays(4), WorkoutType.WALK, km = 6.5, paceSec = 555, slowSec = 615, pulse = AiDay.Pulse(101, 135), voice = AiDay.Voice(km = 1.0))
            )))
        }
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }
    private fun has(s: String) = runCatching { rule.onAllNodes(hasText(s, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        .onFailure { println("SHOTLOG-HAS $s ${System.currentTimeMillis()} ${it.toString().take(1500)}") }.getOrDefault(false)
    private fun wait(s: String) = try { rule.waitUntil(20_000) { has(s) } } catch (e: Throwable) { runCatching { captureScreenRoboImage("shots/debug.png") }; throw AssertionError("no: $s", e) }
    /** Dialogs with a text field have a blinking cursor, so the time is moved by hand. */
    private fun waitTicking(s: String) { rule.mainClock.autoAdvance = false; tick(20); captureScreenRoboImage("shots/tmp.png"); val end = System.currentTimeMillis() + 20_000; while (!has(s)) { if (System.currentTimeMillis() > end) { runCatching { captureScreenRoboImage("shots/debug.png") }; throw AssertionError("no: $s") }; tick(10) }; tick(10) }
    private fun tick(n: Int = 15) { repeat(n) { rule.mainClock.advanceTimeBy(100); Thread.sleep(20) }; captureScreenRoboImage("shots/tmp.png") }

    private fun step(name: String) { captureScreenRoboImage("shots/$name.png"); println("SHOTLOG-STEP $name ${System.currentTimeMillis() % 1000000}") }

    /** The app opens the summary by itself when a workout is saved. */
    private fun finish() = TrackingStore.update(TrackingSnapshot(lastSavedWorkoutId = 1L))

    private fun flow(lang: String, name: String, title: String, button: String, send: String, answer: String, approve: String, after: String, paid: Boolean) {
        prepare(lang)
        GeminiKey.save(app, GeminiKey.Saved(key, paid))
        runBlocking { app.settings.setGeminiSend(setOf("heart")) }
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use {
            rule.waitForIdle(); finish()
            wait(title); rule.waitForIdle(); step("${name}_1summary")
            rule.mainClock.autoAdvance = false
            rule.onNodeWithText(button).performClick()
            waitTicking(send); step("${name}_2send")
            rule.onNodeWithText(send).performClick(); tick(5); step("${name}_3wait")
            rule.mainClock.autoAdvance = true
            wait(answer); rule.waitForIdle(); step("${name}_4answer")
            // Nothing changes before the approval.
            assertEquals(today.plusDays(4), runBlocking { app.settings.aiPlan.first() }!!.last)
            rule.onNodeWithText(approve).performScrollTo().performClick()
            rule.waitUntil(20_000) { runBlocking { app.settings.aiPlan.first() }!!.last == today.plusDays(7) }
            wait(after); rule.waitForIdle(); Thread.sleep(300); rule.waitForIdle(); step("${name}_5plan")
        }
        val plan = runBlocking { app.settings.aiPlan.first() }!!
        println("SHOTLOG-PLAN"); plan.days.forEach { println(it.encode()) }
        assertEquals(10, plan.days.size)
        assertEquals(today.minusDays(2), plan.days.first().date)
        assertEquals(AiDay.Pulse(101, 118), plan.on(today.plusDays(3))!!.pulse)
        val prompt = JSONObject(sent).getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        println("SHOTLOG-PROMPT"); println(prompt); println("SHOTLOG-END")
        // The choices of the last time: the heart rate yes, the note and the personal details no.
        assertTrue("158" in prompt)
        listOf("SECRETNOTE", "BMI", "```", key, "Gadi").forEach { assertFalse(it, it in prompt) }
    }

    @Test(timeout = 300_000) @Config(qualifiers = "iw-rIL-w392dp-h2300dp-xhdpi") fun he() =
        flow(Lang.HE, "upd_he", "עדכון התוכנית לפי האימון", "עדכון עם Gemini", "שליחה ל-Gemini", "איך היה", "אישור העדכון", "השבוע במבט אחד", false)
    @Test(timeout = 300_000) @Config(qualifiers = "en-rUS-w392dp-h2300dp-xhdpi") fun en() =
        flow(Lang.EN, "upd_en", "Update the plan by this workout", "Update with Gemini", "Send to Gemini", "How it went", "Approve the update", "The week at a glance", true)

    /** The other way: the share sheet opens with the update request, and the copied answer is compared with the plan. */
    @Test(timeout = 300_000) @Config(qualifiers = "iw-rIL-w392dp-h2300dp-xhdpi") fun share() {
        prepare(Lang.HE)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use {
            rule.waitForIdle(); finish()
            wait("עדכון התוכנית לפי האימון"); rule.mainClock.autoAdvance = false
            rule.onNodeWithText("דרך אפליקציית AI אחרת").performClick()
            waitTicking("שליחה לאפליקציית AI")
            rule.onNodeWithText("שליחה לאפליקציית AI").performClick(); tick()
            var next = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
            while (next != null && next.action != Intent.ACTION_CHOOSER) next = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
            val text = next!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getStringExtra(Intent.EXTRA_TEXT)!!
            assertTrue("סיימתי אימון" in text && "איך לעדכן את התוכנית" in text && "```" in text)
            // The answer comes back by sharing it to the app.
            rule.mainClock.autoAdvance = true
            val reply = "הנה העדכון:\n```\nAI-WALKING-PLAN\n${today.plusDays(1)} | WALK | 30 min | 10:00-11:30 | Z1-Z2 | 10 min | להתאושש\n${today.plusDays(2)} | REST | - | - | - | - | -\n${today.plusDays(3)} | WALK | 5 km | 9:00-10:00 | Z2 | 1 km | -\nEND\n```"
            AiPlanRequest.pending.value = AiPlanRequest.Open(reply)
            wait("מה משתנה"); rule.waitForIdle(); step("upd_share")
assertTrue(has("קצר ב-")); assertFalse(has("יום חדש"))
            // The zone was turned into the heart rate of this user, not of the default age.
            assertTrue(has("דופק 84-118"))
            rule.onNodeWithText("אישור התוכנית").performScrollTo().performClick()
            rule.waitUntil(20_000) { runBlocking { app.settings.aiPlan.first() }!!.on(today.plusDays(1))!!.minutes == 30 }
            // A new screen with a shared text, from another place in the app.
            rule.onNodeWithText("חזרה").performClick(); wait("סיכום פעילות"); rule.waitUntil(20_000) { !has("השבוע במבט אחד") }
            AiPlanRequest.pending.value = AiPlanRequest.Open(reply.replace("30 min", "20 min"))
            println("SHOTLOG-NAV set ${AiPlanRequest.pending.value?.text?.length}")
            val t0 = System.currentTimeMillis(); try { wait("20 דקות") } finally { println("SHOTLOG-NAV waited ${System.currentTimeMillis() - t0} at clock ${rule.mainClock.currentTime}") }; assertTrue(has("דופק 84-118"))
        }
    }
}
