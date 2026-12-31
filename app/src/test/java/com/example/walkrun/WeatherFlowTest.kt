package com.example.walkrun

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.walkrun.data.*
import com.example.walkrun.report.PlanReminders
import com.example.walkrun.report.PlanWeather
import com.example.walkrun.report.Weather
import com.example.walkrun.util.Lang
import com.github.takahirom.roborazzi.captureScreenRoboImage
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
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w392dp-h1000dp-xhdpi", application = WalkRunApp::class)
class WeatherFlowTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WalkRunApp>()

    /** The real service, with the code of the app. */
    @Test fun real() = runBlocking {
        Lang.force(Lang.HE)
        val f = File(app.cacheDir, "real.txt")
        val place = Weather.Place.of(32.0853, 34.7818)
        val a = Weather.forecast(place, f)!!
        println("SHOTLOG-PROMPT"); println(place); a.days.values.forEach { println("${it.date} ${it.level}: ${it.line} || ${it.short}") }
        val head = f.readText().split('\n').take(4); println(head); println("SHOTLOG-END")
        assertTrue(a.days.size >= 7)
        val stamp = f.lastModified(); Thread.sleep(1100)
        assertEquals(a, Weather.forecast(place, f)); assertEquals(stamp, f.lastModified()) // Kept until it expires.
        // Expired: asked again with If-Modified-Since, and the answer is still good.
        f.writeText(f.readText().split('\n', limit = 5).let { listOf(it[0], "0", it[2], it[3], it[4]).joinToString("\n") })
        assertEquals(a.days.keys, Weather.forecast(place, f)!!.days.keys)
        assertTrue(f.readText().split('\n')[1].toLong() > System.currentTimeMillis())
    }

    private fun flow(lang: String, name: String, ask: String, forecastLabel: String, moveWord: String) {
        Lang.force(lang)
        val today = LocalDate.now()
        val place = Weather.Place("32.08", "34.78")
        val entries = (0L..40L).joinToString(",") { i ->
            val at = today.atStartOfDay().plusHours(i * 6)
            val n = java.time.temporal.ChronoUnit.DAYS.between(today, at.toLocalDate())
            val (code, mm) = when { n == 1L -> "heavyrainshowersandthunder_day" to 14.0; n == 3L && at.hour < 12 -> "rain" to 5.0; n == 5L -> "clearsky_day" to 0.0; else -> "partlycloudy_day" to 0.0 }
            """{"time":"${at.toInstant(ZoneOffset.UTC)}","data":{"instant":{"details":{"air_temperature":${if (at.hour == 12) 19.0 else 13.0},"relative_humidity":60.0,"wind_speed":2.0}},"next_6_hours":{"summary":{"symbol_code":"$code"},"details":{"precipitation_amount":$mm}}}}"""
        }
        File(app.cacheDir, "forecast.txt").writeText(listOf("$place", Long.MAX_VALUE, System.currentTimeMillis(), "", """{"properties":{"timeseries":[$entries]}}""").joinToString("\n"))
        val he = lang == Lang.HE
        runBlocking {
            app.settings.saveAccount(Account("Gadi", "local")); app.settings.setForecastPlace(place)
            app.settings.setAiPlan(AiPlan(listOf(
                AiDay(today, null), AiDay(today.plusDays(1), WorkoutType.WALK, km = 5.0, paceSec = 570, note = if (he) "הליכה קלה" else "Easy walk"),
                AiDay(today.plusDays(2), null), AiDay(today.plusDays(3), WorkoutType.RUN, rounds = AiDay.Rounds(6, 60, 120)),
                AiDay(today.plusDays(4), null), AiDay(today.plusDays(5), WorkoutType.WALK, minutes = 40))))
        }
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_AI_PLAN, true)).use {
            fun wait(s: String) = rule.waitUntil(20_000) { runCatching { rule.onAllNodes(hasText(s, substring = true)).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) }
            wait(moveWord); rule.waitForIdle(); captureScreenRoboImage("shots/${name}_plan.png")
            rule.onNode(hasText(moveWord, substring = true)).performClick()
            rule.waitUntil(20_000) { runBlocking { app.settings.aiPlan.first() }!!.on(today.plusDays(1))!!.rest }
            rule.waitForIdle(); captureScreenRoboImage("shots/${name}_moved.png")
            rule.onNodeWithText(ask).performScrollTo().performClick()
            wait(forecastLabel); rule.waitForIdle()
            rule.onNodeWithText(forecastLabel).performScrollTo(); rule.waitForIdle(); captureScreenRoboImage("shots/${name}_ask.png")
            val text = rule.onNode(hasText("WALKING-PLAN", substring = true)).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("")
            println("SHOTLOG-PROMPT"); println(text.substring(text.indexOf(if (he) "## תחזית" else "## Weather"))); println("SHOTLOG-END")
        }
        // The reminder of a stormy day and of a dry one.
        runBlocking {
            shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
            app.settings.setAiPlan(AiPlan(listOf(AiDay(today, WorkoutType.WALK, km = 5.0), AiDay(today.plusDays(1), null))))
            PlanReminders.notifyToday(app)
        }
        val n = shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications.single()
        println("SHOTLOG " + n.extras.getCharSequence("android.title") + " // " + n.extras.getCharSequence("android.bigText"))
    }

    @Test fun he() = flow(Lang.HE, "wx_he", "הכנת הנתונים ל-AI", "תחזית מזג האוויר לשבוע", "העברה ליום")
    @Test @Config(qualifiers = "en-rUS-w392dp-h1000dp-xhdpi") fun en() = flow(Lang.EN, "wx_en", "Prepare data for AI", "Weather forecast for the week", "Move to")
}
