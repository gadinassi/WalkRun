package com.example.walkrun

import android.appwidget.AppWidgetManager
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
    private fun waitNext(id: Int, want: (String?) -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (want(text(id, R.id.widget_next))) return
            if (System.currentTimeMillis() > end) fail("the widget shows: ${text(id, R.id.widget_next)}")
            Thread.sleep(30)
        }
    }
    private val longPlan get() = AiPlan(listOf(
        AiDay(today, WorkoutType.RUN, rounds = AiDay.Rounds(6, 60, 120, 6, 5), paceSec = 390, slowSec = 630),
        AiDay(today.plusDays(1), null),
        AiDay(today.plusDays(2), WorkoutType.WALK, km = 5.0, paceSec = 540, slowSec = 600)
    ))
    private val shortPlan get() = AiPlan(listOf(AiDay(today, null), AiDay(today.plusDays(1), WorkoutType.WALK, km = 5.0, paceSec = 540, slowSec = 600)))

    private fun prepare() = runBlocking {
        app.settings.saveAccount(Account("Gadi", "local"))
        for (i in 1L..8L) app.database.workoutDao().insertWorkout(TestData.workout(id = i, distanceM = 4200.0, durationMs = 41 * 60_000L,
            startTime = today.minusDays(i).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()))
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
            val root = host.findViewById<LinearLayout>(R.id.widget_root)
            val texts = root.getChildAt(0) as LinearLayout
            val next = host.findViewById<TextView>(R.id.widget_next); val last = host.findViewById<TextView>(R.id.widget_last)
            texts.measure(View.MeasureSpec.makeMeasureSpec(texts.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
            println("SHOTLOG-TXT $name ${heights[i]}dp: needs ${(texts.measuredHeight / dp).toInt() + 16}dp · last ${last.visibility == View.VISIBLE} · next lines ${next.lineCount}/${next.maxLines} '${next.text}'")
            assertTrue("$name ${heights[i]}: ${texts.measuredHeight / dp}", texts.measuredHeight / dp + 16 <= heights[i])
            // The measure above changed the sizes: back to the real ones.
            root.requestLayout()
        }
        main.idle()
        col.captureRoboImage("shots/$name.png")
    }

    @Test fun sizes() {
        prepare()
        val id = shadowOf(manager).createWidget(WalkRunWidget::class.java, R.layout.widget_walkrun)
        for (lang in listOf(Lang.HE, Lang.EN)) {
            Lang.force(lang)
            val l = if (lang == Lang.HE) "he" else "en"
            runBlocking { app.settings.setAiPlan(null); app.settings.setPlanActive(false); app.settings.saveReports(app.settings.reports.first().copy(weeklyGoalKm = 20.0)) }
            WalkRunWidget.refresh(app); waitNext(id) { it == null && text(id, R.id.widget_week).orEmpty().contains(t("השבוע", "This week")) }
            shot("w_${l}_none", remote(id)!!, listOf(80, 110))
            runBlocking { app.settings.setAiPlan(shortPlan) }
            WalkRunWidget.refresh(app); waitNext(id) { it != null && t("מחר", "tomorrow") in it }
            shot("w_${l}_short", remote(id)!!, listOf(80, 97, 120))
            runBlocking { app.settings.setAiPlan(longPlan) }
            WalkRunWidget.refresh(app); waitNext(id) { it != null && t("היום", "today") in it }
            shot("w_${l}_long", remote(id)!!, listOf(80, 97, 120))
            runBlocking { app.settings.setAiPlan(null); app.settings.setPlanActive(true) }
            WalkRunWidget.refresh(app); waitNext(id) { it != null && "8 ×" in it }
            shot("w_${l}_plan", remote(id)!!, listOf(80, 97, 120))
        }
    }

    /** Before Android 12 the app picks the lines by the height the launcher reports. */
    @Test @Config(sdk = [30]) fun oldPhone() {
        Lang.force(Lang.HE); prepare()
        runBlocking { app.settings.setAiPlan(shortPlan) }
        val id = shadowOf(manager).createWidget(WalkRunWidget::class.java, R.layout.widget_walkrun)
        fun height(h: Int) { manager.updateAppWidgetOptions(id, Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h) }); WalkRunWidget.refresh(app) }
        height(80); waitNext(id) { it != null }
        Thread.sleep(500); shadowOf(Looper.getMainLooper()).idle()
        assertNull(text(id, R.id.widget_last))
        height(100); Thread.sleep(1500); shadowOf(Looper.getMainLooper()).idle()
        assertTrue(text(id, R.id.widget_last)!!.startsWith("אחרון"))
        assertEquals("הבא: מחר · הליכה · 5 ק\"מ · קצב 9:00-10:00", text(id, R.id.widget_next))
        println("SHOTLOG-TXT old phone OK")
    }

    /** With the app open: a plan that is approved, done or deleted changes the widget. */
    @Test fun changes() {
        Lang.force(Lang.HE); prepare()
        val id = shadowOf(manager).createWidget(WalkRunWidget::class.java, R.layout.widget_walkrun)
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitForIdle()
            waitNext(id) { it == null }
            runBlocking { app.settings.setAiPlan(longPlan) }
            waitNext(id) { it != null && it.startsWith("הבא: היום · 6 ×") }
            shadowOf(app).clearNextStartedActivities()
            shadowOf(manager).getViewFor(id).findViewById<View>(R.id.widget_next).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(shadowOf(app).nextStartedActivity.getBooleanExtra(MainActivity.EXTRA_AI_PLAN, false))
            // Done: the next one. Deleted from the history: back.
            val w = TestData.workout(id = 99, distanceM = 5000.0, durationMs = 50 * 60_000L, startTime = today.atTime(0, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
            runBlocking { app.database.workoutDao().insertWorkout(w) }
            waitNext(id) { it != null && it.startsWith("הבא: ${NextWorkout.dayName(today.plusDays(2))} · הליכה") }
            runBlocking { app.workouts.delete(99) }
            waitNext(id) { it != null && "היום" in it }
            runBlocking { app.settings.setPlanActive(true); app.settings.setAiPlan(null) }
            waitNext(id) { it == "הבא: 8 × ריצה 1:00 / הליכה 1:30" }
            shadowOf(app).clearNextStartedActivities()
            shadowOf(manager).getViewFor(id).findViewById<View>(R.id.widget_next).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(shadowOf(app).nextStartedActivity.hasExtra(MainActivity.EXTRA_AI_PLAN))
            runBlocking { app.settings.markPlanDone("1-1"); app.settings.setPlanActive(false) }
            waitNext(id) { it == null }
            println("SHOTLOG-TXT changes OK")
        }
    }
}
