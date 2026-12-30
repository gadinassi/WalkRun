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
        val answer = "הערכה: מצוין.\n```\nWALKRUN-PLAN\n$today | WALK | 4 km | 9:30 | הליכה קלה\n${today.plusDays(1)} | REST | - | - | -\n${today.plusDays(2)} | RUN | 6x1:00/2:00 | - | לא מהר מדי\nEND\n```\nבהצלחה!"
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
}
