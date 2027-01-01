package com.example.walkrun.report

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableString
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.example.walkrun.MainActivity
import com.example.walkrun.R
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.Countdown
import com.example.walkrun.data.Forecast
import com.example.walkrun.data.NextWorkout
import com.example.walkrun.data.Week
import com.example.walkrun.util.Format
import com.example.walkrun.util.Lang
import com.example.walkrun.util.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Home screen widget: a clock that counts down to the next workout of the plan, its weather, the days of this week, the weekly
 * goal and the last workout, as much as its size allows. The ▶ opens the app and starts the workout there: a location workout
 * must start from a visible screen, the widget alone is not allowed to start one.
 */
class WalkRunWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = renderNow(context)

    /** The size changed: there may be room for more, or for less. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = renderNow(context)

    private fun renderNow(context: Context) {
        val pending: PendingResult? = goAsync()
        scope.launch {
            try {
                render(context)
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        const val EXTRA_START = "start_workout"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** One at a time, so the last call shows the newest data. */
        private val mutex = Mutex()

        /** The last forecast, so the widget does not wait for the internet. */
        private var forecast: Forecast? = null
        private const val KEEP_FORECAST_MS = 3 * 3_600_000L

        /** Call after a workout is saved, or the goal or the plan changed. Does nothing when no widget is placed. */
        fun refresh(context: Context) {
            scope.launch { runCatching { render(context) } }
        }

        private suspend fun render(context: Context) {
            val dated = mutex.withLock { draw(context) }
            if (!dated) return
            // A receiver has about 10 seconds.
            val f = withTimeoutOrNull(7000) { PlanWeather.forecast(context.applicationContext as WalkRunApp, background = true, keep = KEEP_FORECAST_MS) }
            if (f != null && f != forecast) mutex.withLock { forecast = f; draw(context) }
        }

        /** True when the next workout has a date, so its weather matters. */
        private suspend fun draw(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WalkRunWidget::class.java))
            if (ids.isEmpty()) return false
            val app = context.applicationContext as WalkRunApp
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now()
            val now = Instant.now()
            val (from, to) = Week.currentRange()
            val week = app.workouts.between(from, to)
            val km = week.sumOf { it.distanceM } / 1000.0
            val goal = app.settings.reports.first().weeklyGoalKm
            val workouts = app.workouts.allOnce()
            val last = workouts.lastOrNull()?.let {
                t(
                    "אחרון: ${Format.km(it.distanceM)} ק\"מ · קצב ${Format.pace(Format.avgPace(it.durationMs, it.distanceM))}",
                    "Last: ${Format.km(it.distanceM)} km · pace ${Format.pace(Format.avgPace(it.durationMs, it.distanceM))}"
                )
            } ?: t("עדיין אין אימונים", "No workouts yet")
            val next = app.nextWorkout(workouts, today)
            val plan = app.settings.aiPlan.first()
            val minute = app.settings.aiPlanReminder.first().minuteOfDay
            val target = next?.date?.atTime(minute / 60, minute % 60)?.atZone(zone)?.toInstant()
            val left = target?.let { Countdown.of(it, now) }
            val weather = next?.date?.let { forecast?.get(it)?.at(minute / 60) }

            val whenText = next?.whenText(today, minute)
            val title = when {
                next == null -> t("השבוע", "This week")
                whenText == null -> t("האימון הבא", "Next workout")
                else -> t("האימון הבא · $whenText", "Next workout · $whenText")
            }
            // The large text, when there is no clock.
            val hero = when {
                left != null -> null
                target != null -> t("הגיע הזמן לצאת", "Time to go")
                next != null -> next.step.orEmpty().split('-').let { (w, d) -> t("שבוע $w · אימון $d", "Week $w · Workout $d") }
                else -> String.format(Locale.US, t("%.1f ק\"מ", "%.1f km"), km)
            }

            fun activity(request: Int, intent: Intent) =
                PendingIntent.getActivity(context, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val open = activity(10, Intent(context, MainActivity::class.java))
            val start = activity(
                11, Intent(context, MainActivity::class.java).putExtra(EXTRA_START, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
            // The AI plan has its own screen with the details. The other plans show their next workout on the home screen.
            val openNext = if (next?.from == NextWorkout.From.AI)
                activity(12, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_AI_PLAN, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            else open

            // All the layouts use the same ids. A text that a layout does not have is skipped.
            fun views(layout: Int, strip: Boolean = false, showLast: Boolean = false) = RemoteViews(context.packageName, layout).apply {
                fun show(id: Int, on: Boolean) = setViewVisibility(id, if (on) View.VISIBLE else View.GONE)
                fun text(id: Int, text: String?) { setTextViewText(id, text.orEmpty()); show(id, text != null) }
                setInt(R.id.widget_root, "setLayoutDirection", if (Lang.isHebrew) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR)
                text(R.id.widget_when, if (layout == R.layout.widget_next_low) whenText ?: title else title)
                text(R.id.widget_days, left?.days?.takeIf { it > 0 }?.let {
                    when (it) { 1 -> t("יום", "1 day"); 2 -> t("יומיים", "2 days"); else -> t("$it ימים", "$it days") }
                })
                show(R.id.widget_clock, left != null)
                setChronometerCountDown(R.id.widget_clock, true)
                setChronometer(R.id.widget_clock, SystemClock.elapsedRealtime() + (left?.ms ?: 0), null, left != null)
                text(R.id.widget_hero, hero)
                text(R.id.widget_text, next?.text ?: last)
                text(R.id.widget_weather, weather)
                text(
                    R.id.widget_week, when {
                        next == null && layout == R.layout.widget_next_tall -> String.format(Locale.US, t("יעד שבועי: %.0f ק\"מ", "Weekly goal: %.0f km"), goal).takeIf { goal > 0 }
                        goal > 0 -> String.format(Locale.US, t("השבוע %.1f / %.0f ק\"מ", "This week %.1f / %.0f km"), km, goal)
                        else -> String.format(Locale.US, t("השבוע %.1f ק\"מ · %d אימונים", "This week %.1f km · %d workouts"), km, week.size)
                    }
                )
                setProgressBar(R.id.widget_progress, 100, if (goal > 0) ((km / goal) * 100).toInt().coerceIn(0, 100) else 0, false)
                show(R.id.widget_progress, goal > 0)
                text(R.id.widget_last, last.takeIf { showLast })
                // What the ▶ starts: see AppNav.
                val play = if (next?.isFor(today) == true) t("התחלה", "Start") else t("אימון חופשי", "Free workout")
                text(R.id.widget_play_label, play)
                setContentDescription(R.id.widget_play, play)
                show(R.id.widget_strip, strip)
                if (strip) {
                    val first = Week.startOf(today)
                    val done = workouts.map { Instant.ofEpochMilli(it.startTime).atZone(zone).toLocalDate() }.toSet()
                    val letters = t("אבגדהוש", "SMTWTFS")
                    DAYS.forEachIndexed { i, id ->
                        val day = first.plusDays(i.toLong())
                        val planned = day >= today && plan?.on(day)?.rest == false
                        setTextViewText(id, SpannableString(letters.substring(i, i + 1)).apply {
                            if (day == today) { setSpan(StyleSpan(Typeface.BOLD), 0, 1, 0); setSpan(UnderlineSpan(), 0, 1, 0) }
                        })
                        setInt(id, "setBackgroundResource", when { day in done -> R.drawable.widget_day_done; planned -> R.drawable.widget_day_planned; else -> R.drawable.widget_day })
                        setTextColor(id, when { day in done -> DONE_TEXT; planned || day == today -> Color.WHITE; else -> DIM_TEXT })
                    }
                }
                setOnClickPendingIntent(R.id.widget_root, open)
                setOnClickPendingIntent(R.id.widget_next, openNext)
                setOnClickPendingIntent(R.id.widget_play, start)
            }

            // The more room, the more it shows. The heights are in dp, and the lines of text grow with the font size of the phone.
            val font = context.resources.configuration.fontScale
            val byHeight = listOf(
                1f to if (next == null) views(R.layout.widget_walkrun, showLast = true) else views(R.layout.widget_next_low),
                32f + 97f * font to views(R.layout.widget_next_tall),
                66f + 97f * font to views(R.layout.widget_next_tall, strip = true),
                68f + 114f * font to views(R.layout.widget_next_tall, strip = true, showLast = next != null)
            )
            if (Build.VERSION.SDK_INT >= 31) {
                // The phone picks by the size, also when the screen turns.
                manager.updateAppWidget(ids, RemoteViews(byHeight.associate { (height, v) -> SizeF(1f, height) to v }))
            } else ids.forEach { id ->
                val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                manager.updateAppWidget(id, (byHeight.lastOrNull { it.first <= height } ?: byHeight.first()).second)
            }
            drawAgainAt(context, ids, Countdown.nextChange(target, now, today.plusDays(1).atStartOfDay(zone).toInstant()))
            return next?.date != null
        }

        /** The clock runs by itself. This is for the texts around it. It does not wake the phone, and needs no permission. */
        private fun drawAgainAt(context: Context, ids: IntArray, at: Instant) {
            val again = PendingIntent.getBroadcast(
                context, 13,
                Intent(context, WalkRunWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            context.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, at.toEpochMilli(), 10 * 60_000L, again)
        }

        private val DAYS = listOf(
            R.id.widget_day0, R.id.widget_day1, R.id.widget_day2, R.id.widget_day3, R.id.widget_day4, R.id.widget_day5, R.id.widget_day6
        )
        private const val DONE_TEXT = 0xFF0A2F7A.toInt()
        private const val DIM_TEXT = 0xFFA9C4EA.toInt()
    }
}
