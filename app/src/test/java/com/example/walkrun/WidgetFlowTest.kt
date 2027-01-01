package com.example.walkrun

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Looper
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.walkrun.data.*
import com.example.walkrun.report.WalkRunWidget
import com.example.walkrun.report.Weather
import com.example.walkrun.tracking.TrackingService
import com.example.walkrun.util.Lang
import com.example.walkrun.util.t
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.io.File

/** The real widget with the real settings: what it shows in each size, after each change, and what a tap opens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w392dp-h850dp-xhdpi", application = WalkRunApp::class)
class WidgetFlowTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WalkRunApp>()
    private val today = LocalDate.now()
    private val manager get() = AppWidgetManager.getInstance(app)
    private val dp get() = app.resources.displayMetrics.density

    private fun remote(id: Int): RemoteViews? {
        val sh = shadowOf(manager)
        val infos = sh.javaClass.declaredFields.first { Map::class.java.isAssignableFrom(it.type) && it.name.contains("widgetInfo", true) }.apply { isAccessible = true }.get(sh) as Map<*, *>
        val info = infos[id]!!
        return info.javaClass.declaredFields.first { it.type == RemoteViews::class.java }.apply { isAccessible = true }.get(info) as RemoteViews?
    }
    private fun text(id: Int, res: Int): String? = shadowOf(manager).getViewFor(id).findViewById<TextView>(res)?.takeIf { it.visibility == View.VISIBLE }?.text?.toString()
    private fun waitFor(id: Int, res: Int, want: (String?) -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (want(text(id, res))) return
            if (System.currentTimeMillis() > end) fail("the widget shows: ${text(id, res)}")
            Thread.sleep(30)
        }
    }
    private val plan get() = AiPlan(listOf(
        AiDay(today, WorkoutType.RUN, rounds = AiDay.Rounds(6, 60, 120, 6, 5), paceSec = 390, slowSec = 630),
        AiDay(today.plusDays(1), WorkoutType.WALK, km = 5.0, paceSec = 540, slowSec = 600),
        AiDay(today.plusDays(2), null),
        AiDay(today.plusDays(3), WorkoutType.WALK, minutes = 40)
    ))
    /** Without today, and with only the last day. */
    private fun from(i: Int) = AiPlan(plan.days.drop(i))
    private fun remind(minute: Int) = runBlocking { app.settings.setAiPlanReminder(PlanReminder(true, minute)) }

    private fun prepare(days: Long = 12) = runBlocking {
        app.settings.saveAccount(Account("Gadi", "local"))
        app.settings.saveReports(app.settings.reports.first().copy(weeklyGoalKm = 20.0))
        for (i in 1L..days step 2) app.database.workoutDao().insertWorkout(TestData.workout(id = i, distanceM = 4200.0, durationMs = 41 * 60_000L,
            startTime = today.minusDays(i).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()))
        val place = Weather.Place("32.08", "34.78")
        app.settings.setForecastPlace(place)
        val entries = (0L..40L).joinToString(",") { i ->
            val at = today.atStartOfDay().plusHours(i * 6)
            val rain = java.time.temporal.ChronoUnit.DAYS.between(today, at.toLocalDate()) == 3L
            """{"time":"${at.toInstant(ZoneOffset.UTC)}","data":{"instant":{"details":{"air_temperature":${if (at.hour == 12) 19.0 else 13.0},"relative_humidity":60.0,"wind_speed":2.0}},"next_6_hours":{"summary":{"symbol_code":"${if (rain) "heavyrain" else "partlycloudy_day"}"},"details":{"precipitation_amount":${if (rain) 14.0 else 0.0}}}}}"""
        }
        // The answer is no longer valid by the service, but it is only an hour old: the widget keeps it.
        File(app.cacheDir, "forecast.txt").writeText(listOf("$place", 1L, System.currentTimeMillis() - 3_600_000, "", """{"properties":{"timeseries":[$entries]}}""").joinToString("\n"))
    }

    /** All the sizes one under the other, on a gray wallpaper. */
    private fun shot(name: String, views: RemoteViews, heights: List<Int>) {
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(200, 206, 214)); setPadding(40, 30, 40, 30) }
        val hosts = heights.map { h ->
            FrameLayout(activity).also { host ->
                col.addView(host, LinearLayout.LayoutParams((340 * dp).toInt(), (h * dp).toInt()).apply { bottomMargin = 30 })
            }
        }
        activity.setContentView(FrameLayout(activity).apply { addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)) })
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        // As the launcher does: the phone picks the views by the size of the place.
        val apply = RemoteViews::class.java.declaredMethods.first { it.name == "apply" && it.parameterTypes.size == 4 && it.parameterTypes[3] == SizeF::class.java }
        hosts.forEachIndexed { i, host -> host.addView(apply.invoke(views, activity, host, null, SizeF(340f, heights[i].toFloat())) as View) }
        repeat(5) { main.idle(); Thread.sleep(20) }
        hosts.forEachIndexed { i, host ->
            val root = host.getChildAt(0) as LinearLayout
            fun texts(v: View): List<String> = if (v.visibility != View.VISIBLE) emptyList() else if (v is ViewGroup) (0 until v.childCount).flatMap { texts(v.getChildAt(it)) } else listOfNotNull((v as? TextView)?.text?.toString())
            fun cut(v: View): List<String> = if (v.visibility != View.VISIBLE) emptyList() else if (v is ViewGroup) (0 until v.childCount).flatMap { cut(v.getChildAt(it)) } else listOfNotNull((v as? TextView)?.takeIf { it.layout != null && it.layout.getEllipsisCount(0) > 0 }?.text?.toString())
            println("SHOTLOG-TXT $name ${heights[i]}dp: ${texts(root)} cut ${cut(root)}")
            root.measure(View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
            println("SHOTLOG-TXT    needs ${(root.measuredHeight / dp).toInt()}dp")
            if (root.measuredHeight / dp > heights[i]) println("SHOTLOG-TXT    TOO HIGH")
            root.requestLayout()
        }
        main.idle()
        col.captureRoboImage("shots/$name.png")
    }

    @Test fun sizes() {
        prepare()
        val id = shadowOf(manager).createWidget(WalkRunWidget::class.java, R.layout.widget_walkrun)
        fun draw(name: String, heights: List<Int> = listOf(80, 129, 163, 184)) { WalkRunWidget.refresh(app); Thread.sleep(1500); shadowOf(Looper.getMainLooper()).idle(); shot(name, remote(id)!!, heights) }
        for (lang in listOf(Lang.HE, Lang.EN)) {
            Lang.force(lang)
            val l = if (lang == Lang.HE) "he" else "en"
            runBlocking { app.settings.setAiPlan(null); app.settings.setPlanActive(false) }
            draw("w_${l}_none")
            remind(18 * 60); runBlocking { app.settings.setAiPlan(from(1)) }
            draw("w_${l}_tomorrow")
            runBlocking { app.settings.setAiPlan(from(2)) }
            draw("w_${l}_days")
            remind(java.time.LocalTime.now().let { (it.hour * 60 + it.minute + 290).coerceAtMost(1439) }); runBlocking { app.settings.setAiPlan(plan) }
            draw("w_${l}_hours")
            remind(java.time.LocalTime.now().let { (it.hour * 60 + it.minute + 50).coerceAtMost(1439) }); draw("w_${l}_soon")
            remind(0); runBlocking { app.settings.setAiPlan(plan) }
            draw("w_${l}_now")
            runBlocking { app.settings.setAiPlan(null); app.settings.setPlanActive(true) }
            draw("w_${l}_plan")
        }
    }

    /** With larger letters, and in a narrow place. */
    @Test @Config(fontScale = 1.3f) fun largeLetters() {
        prepare(); Lang.force(Lang.HE)
        val id = shadowOf(manager).createWidget(WalkRunWidget::class.java, R.layout.widget_walkrun)
        remind(18 * 60); runBlocking { app.settings.setAiPlan(from(2)) }
        WalkRunWidget.refresh(app); Thread.sleep(1500); shadowOf(Looper.getMainLooper()).idle()
        shot("w_large", remote(id)!!, listOf(90, 157, 191, 215))
    }

    /** Before Android 12 the app picks the layout by the height the launcher reports. */
    @Test @Config(sdk = [30]) fun oldPhone() {
        Lang.force(Lang.HE); prepare(); remind(0)
        runBlocking { app.settings.setAiPlan(from(1)) }
        val id = shadowOf(manager).createWidget(WalkRunWidget::class.java, R.layout.widget_walkrun)
        fun height(h: Int) { manager.updateAppWidgetOptions(id, Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h) }); WalkRunWidget.refresh(app); Thread.sleep(1500); shadowOf(Looper.getMainLooper()).idle() }
        height(80)
        assertEquals("מחר 0:00", text(id, R.id.widget_when)); assertNull(text(id, R.id.widget_last))
        height(200)
        assertEquals("האימון הבא · מחר 0:00", text(id, R.id.widget_when)); assertEquals("אחרון: 4.20 ק\"מ · קצב 9:46", text(id, R.id.widget_last))
        println("SHOTLOG-TXT old phone OK")
    }

    private fun tap(id: Int, view: Int): Intent {
        shadowOf(app).clearNextStartedActivities()
        shadowOf(manager).getViewFor(id).findViewById<View>(view).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        return shadowOf(app).nextStartedActivity
    }

    /** With the app open: a plan that is approved, done or deleted changes the widget. */
    @Test fun changes() {
        Lang.force(Lang.HE); prepare(); remind(0)
        val id = shadowOf(manager).createWidget(WalkRunWidget::class.java, R.layout.widget_walkrun)
        fun wait(want: (String?) -> Boolean) = waitFor(id, R.id.widget_text, want)
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitForIdle()
            waitFor(id, R.id.widget_last) { it != null }
            runBlocking { app.settings.setAiPlan(plan) }
            wait { it == "6 × ריצה 1:00 / הליכה 2:00" }
            assertEquals("הגיע הזמן לצאת", text(id, R.id.widget_hero))
            assertTrue(tap(id, R.id.widget_next).getBooleanExtra(MainActivity.EXTRA_AI_PLAN, false))
            assertTrue(tap(id, R.id.widget_play).getBooleanExtra(WalkRunWidget.EXTRA_START, false))
            val alarm = shadowOf(app.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.map { java.time.Instant.ofEpochMilli(it.triggerAtMs) }
            println("SHOTLOG-TXT alarms $alarm")
            // The hour changed to the end of the day: the clock comes.
            remind(23 * 60 + 59)
            waitFor(id, R.id.widget_hero) { it != null && it.startsWith("עוד ") }
            println("SHOTLOG-TXT left ${text(id, R.id.widget_hero)} ${text(id, R.id.widget_when)}")
            // Done: the next one. Deleted from the history: back.
            val w = TestData.workout(id = 99, distanceM = 5000.0, durationMs = 50 * 60_000L, startTime = today.atTime(0, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
            runBlocking { app.database.workoutDao().insertWorkout(w) }
            wait { it == "הליכה · 5 ק\"מ · קצב 9:00-10:00" }
            runBlocking { app.workouts.delete(99) }
            wait { it != null && it.startsWith("6 ×") }
            runBlocking { app.settings.setPlanActive(true); app.settings.setAiPlan(null) }
            wait { it == "8 × ריצה 1:00 / הליכה 1:30" }
            assertEquals("שבוע 1 · אימון 1", text(id, R.id.widget_hero))
            assertFalse(tap(id, R.id.widget_next).hasExtra(MainActivity.EXTRA_AI_PLAN))
            runBlocking { app.settings.setPlanActive(false) }
            waitFor(id, R.id.widget_last) { it != null }
            println("SHOTLOG-TXT changes OK")
        }
    }

    /** The ▶: the workout of today with its guidance. Without one, a free walk. */
    private fun started(p: AiPlan?): android.os.Bundle {
        Lang.force(Lang.HE); prepare()
        runBlocking { app.settings.setAiPlan(p) }
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACTIVITY_RECOGNITION, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra(WalkRunWidget.EXTRA_START, true)).use {
            val end = System.currentTimeMillis() + 15_000
            while (System.currentTimeMillis() < end) {
                rule.mainClock.advanceTimeBy(50); shadowOf(Looper.getMainLooper()).idle()
                val s = shadowOf(app).nextStartedService
                if (s?.component?.className == TrackingService::class.java.name) return s.extras!!.also { b -> println("SHOTLOG-TXT started ${b.keySet().associateWith { k -> b.get(k) }}") }
                Thread.sleep(30)
            }
        }
        throw AssertionError("no workout started")
    }
    @Test fun playToday() { rule.mainClock.autoAdvance = false; assertTrue(started(plan).let { b -> b.keySet().any { b.get(it) == plan.days[0].key } }) }
    @Test fun playFree() { rule.mainClock.autoAdvance = false; assertTrue(started(from(1)).let { b -> b.keySet().none { b.get(it) == plan.days[1].key } && b.keySet().any { b.get(it) == "WALK" } }) }
}
