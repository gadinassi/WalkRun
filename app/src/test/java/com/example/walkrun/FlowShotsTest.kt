package com.example.walkrun

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.walkrun.data.*
import com.example.walkrun.report.AiCoach
import com.example.walkrun.report.PlanReminders
import com.example.walkrun.util.Lang
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

/** The real app: an answer is shared to it, approved, and the reminder comes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w392dp-h850dp-xhdpi", application = WalkRunApp::class)
class FlowShotsTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WalkRunApp>()

    @Test fun sharedAnswerToReminder() {
        Lang.force(Lang.HE)
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking {
            app.settings.saveAccount(Account("גדי", "local"))
            for (i in 1L..9L) app.database.workoutDao().insertWorkout(TestData.workout(id = i, distanceM = 5000.0, durationMs = 45 * 60_000L,
                startTime = today.minusDays(i * 3).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()))
        }
        val answer = "הערכה: מצוין.\n```\nAI-WALKING-PLAN\n$today | WALK | 4 km | 9:30 | הליכה קלה\n${today.plusDays(1)} | REST | - | - | -\n${today.plusDays(2)} | RUN | 6x1:00/2:00 | - | לא מהר מדי\nEND\n```\nבהצלחה!"
        val share = Intent(Intent.ACTION_SEND).setComponent(ComponentName(app.packageName, "com.example.walkrun.AiPlanShare")).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, answer).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        assertEquals("com.example.walkrun.AiPlanShare", app.packageManager.resolveActivity(share, 0)!!.activityInfo.name)
        val direct = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, answer)
        ActivityScenario.launch<MainActivity>(direct).use {
            rule.waitUntil(20_000) { runCatching { rule.onNodeWithText("אישור התוכנית").assertExists() }.isSuccess }
            rule.onRoot().captureRoboImage("shots/flow1_draft.png")
            rule.onNodeWithText("אישור התוכנית").performScrollTo().performClick()
            rule.waitUntil(20_000) { runBlocking { app.settings.aiPlan.first() } != null }
            rule.waitUntil(20_000) { runCatching { rule.onNodeWithText("תוכנית חדשה").assertExists() }.isSuccess }
            rule.waitForIdle()
            rule.onRoot().captureRoboImage("shots/flow2_plan.png")
            rule.waitUntil(20_000) { shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.any { it.operation != null && shadowOf(it.operation).savedIntent.action == PlanReminders.ACTION } }
            rule.onNodeWithText("חזרה").performClick()
            rule.waitForIdle(); Thread.sleep(500); rule.waitForIdle()
            rule.onRoot().captureRoboImage("shots/flow3_home.png")
        }
        runBlocking { PlanReminders.notifyToday(app) }
        val n = shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications.single()
        println("SHOTLOG " + n.extras.getCharSequence("android.title") + " // " + n.extras.getCharSequence("android.text"))
        assertEquals("היום: הליכה · 4 ק\"מ · קצב 9:30", n.extras.getCharSequence("android.title").toString())
        println("SHOTLOG-PROMPT")
        println(runBlocking { AiCoach.prompt(app.workouts.all.first(), UserProfile(), ReportSettings(), TrainingSettings(), AiCoach.Options(), lastPlan = app.settings.aiPlan.first()) })
        println("SHOTLOG-END")
    }

    private fun planScreen(lang: String, name: String, notes: List<String>) {
        Lang.force(lang)
        val d = LocalDate.now()
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        runBlocking {
            app.settings.saveAccount(Account("Gadi", "local")); app.settings.setAiPlan(AiPlan(listOf(
                AiDay(d, WorkoutType.WALK, km = 4.0, paceSec = 540, note = notes[0]), AiDay(d.plusDays(1), null),
                AiDay(d.plusDays(2), WorkoutType.RUN, rounds = AiDay.Rounds(6, 60, 120), note = notes[1]),
                AiDay(d.plusDays(3), WorkoutType.WALK, km = 5.5, paceSec = 570, note = notes[2]),
                AiDay(d.plusDays(4), null), AiDay(d.plusDays(5), WorkoutType.WALK, minutes = 40))))
        }
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_AI_PLAN, true)).use {
            rule.waitUntil(20_000) { runCatching { rule.onNodeWithText(notes[1]).assertExists() }.isSuccess }
            rule.waitForIdle(); Thread.sleep(500); rule.waitForIdle()
            rule.onRoot().captureRoboImage("shots/$name.png")
        }
    }

    @Test @Config(qualifiers = "iw-rIL-w392dp-h790dp-xhdpi") fun siteHe() = planScreen(Lang.HE, "site_he", listOf("הליכה קלה, קצב שאפשר לדבר בו", "לא לרוץ מהר מדי", "האימון הארוך של השבוע"))
    @Test @Config(qualifiers = "en-rUS-w392dp-h790dp-xhdpi") fun siteEn() = planScreen(Lang.EN, "site_en", listOf("Easy walk, a pace you can talk at", "Do not run too fast", "The long workout of the week"))

    @Test fun login() {
        Lang.force(Lang.HE)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use {
            rule.waitUntil(20_000) { runCatching { rule.onNodeWithText("AI Walking").assertExists() }.isSuccess }
            rule.waitForIdle()
            rule.onRoot().captureRoboImage("shots/login.png")
        }
    }

    @Test fun about() {
        Lang.force(Lang.HE)
        captureRoboImage("shots/about.png") {
            com.example.walkrun.ui.WalkRunTheme(ThemeMode.DARK) {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
                    androidx.compose.material3.Surface { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier) { com.example.walkrun.ui.AboutSection() } }
                }
            }
        }
    }

    @Test fun pictures() = runBlocking {
        Lang.force(Lang.HE)
        val w = TestData.workout(distanceM = 5640.0, durationMs = 44 * 60_000L)
        com.example.walkrun.report.ShareCard.image(app, w, TestData.track(5.0, listOf(480.0))).copyTo(java.io.File("shots/share.png"), overwrite = true)
        Unit
    }

    private fun wishes(lang: String, name: String, ask: String, goals: List<String>, days: List<String>) {
        Lang.force(lang)
        val zone = ZoneId.systemDefault()
        runBlocking {
            app.settings.saveAccount(Account("Gadi", "local"))
            for (i in 1L..6L) app.database.workoutDao().insertWorkout(TestData.workout(id = i, distanceM = 5000.0, durationMs = 45 * 60_000L,
                startTime = LocalDate.now().minusDays(i * 3).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()))
        }
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_AI_PLAN, true)).use {
            rule.waitUntil(20_000) { runCatching { rule.onNodeWithText(ask).assertExists() }.isSuccess }
            rule.onNodeWithText(ask).performScrollTo().performClick()
            try { rule.waitUntil(8_000) { runCatching { rule.onNodeWithText(goals[0]).assertExists() }.isSuccess } } catch (e: Throwable) {
                runCatching { com.github.takahirom.roborazzi.captureScreenRoboImage("shots/${name}_debug.png") }
                println("SHOTLOG-TREE"); val roots = rule.onAllNodes(androidx.compose.ui.test.isRoot())
                for (i in 0 until roots.fetchSemanticsNodes().size) println(roots[i].printToString(12))
                println("SHOTLOG-END"); throw e
            }
            goals.forEach { g -> rule.onNodeWithText(g).performScrollTo().performClick() }
            days.forEach { d -> rule.onNode(androidx.compose.ui.test.hasContentDescription(d)).performScrollTo().performClick() }
            rule.onNodeWithText(goals[0]).performScrollTo()
            rule.waitForIdle()
            com.github.takahirom.roborazzi.captureScreenRoboImage("shots/${name}1.png")
            rule.onNode(androidx.compose.ui.test.hasText("WALKING-PLAN", substring = true)).performScrollTo()
            rule.waitForIdle()
            com.github.takahirom.roborazzi.captureScreenRoboImage("shots/${name}2.png")
            rule.waitUntil(20_000) { runBlocking { app.settings.aiWishes.first() }.let { it.goals.size == goals.size && it.days.size == days.size } }
            val text = rule.onNode(androidx.compose.ui.test.hasText("WALKING-PLAN", substring = true)).fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("")
            println("SHOTLOG-PROMPT"); println(text.lines().filter { "##" in it || "מטרות" in it || "ימים" in it || "goals" in it || "days" in it || "תאריכים" in it }.joinToString("\n")); println("SHOTLOG-END")
        }
    }

    @Test @Config(qualifiers = "iw-rIL-w392dp-h790dp-xhdpi") fun wishesHe() = wishes(Lang.HE, "wishes_he", "הכנת הנתונים ל-AI", listOf("שיפור הכושר", "ריצת 5 ק\"מ"), listOf("ראשון", "שלישי", "חמישי"))
    @Test @Config(qualifiers = "en-rUS-w392dp-h790dp-xhdpi") fun wishesEn() = wishes(Lang.EN, "wishes_en", "Prepare data for AI", listOf("Better fitness", "Run a 5K"), listOf("Sunday", "Tuesday", "Thursday"))
}
