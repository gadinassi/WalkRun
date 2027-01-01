package com.example.walkrun.report

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.example.walkrun.MainActivity
import com.example.walkrun.R
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.NextWorkout
import com.example.walkrun.data.Week
import com.example.walkrun.util.Format
import com.example.walkrun.util.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.util.Locale

/**
 * Home screen widget: this week, the next workout of the plan, and the last workout. The ▶ opens the app and starts a
 * workout there: a location workout must start from a visible screen, the widget alone is not allowed to start one.
 */
class WalkRunWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = renderNow(context)

    /** The size changed: there may be room for another line. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = renderNow(context)

    private fun renderNow(context: Context) {
        val pending = goAsync()
        scope.launch {
            try {
                render(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_START = "start_workout"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** One at a time, so the last call shows the newest data. */
        private val mutex = Mutex()

        /** Call after a workout is saved, or the goal or the plan changed. Does nothing when no widget is placed. */
        fun refresh(context: Context) {
            scope.launch { runCatching { render(context) } }
        }

        private suspend fun render(context: Context) = mutex.withLock { draw(context) }

        private suspend fun draw(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WalkRunWidget::class.java))
            if (ids.isEmpty()) return
            val app = context.applicationContext as WalkRunApp
            val (from, to) = Week.currentRange()
            val week = app.workouts.between(from, to)
            val km = week.sumOf { it.distanceM } / 1000.0
            val goal = app.settings.reports.first().weeklyGoalKm
            val workouts = app.workouts.allOnce()
            val last = workouts.lastOrNull()
            val s = app.settings
            val today = LocalDate.now()
            val next = NextWorkout.of(
                s.aiPlan.first(), s.wizardProgram.first(), s.wizardDone.first(), s.planActive.first(), s.planDone.first(),
                workouts, s.profile.first(), today
            )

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

            fun views(showLast: Boolean, nextLines: Int) = RemoteViews(context.packageName, R.layout.widget_walkrun).apply {
                setTextViewText(
                    R.id.widget_week,
                    if (goal > 0) String.format(Locale.US, t("השבוע %.1f / %.0f ק\"מ", "This week %.1f / %.0f km"), km, goal)
                    else String.format(Locale.US, t("השבוע %.1f ק\"מ · %d אימונים", "This week %.1f km · %d workouts"), km, week.size)
                )
                setProgressBar(R.id.widget_progress, 100, if (goal > 0) ((km / goal) * 100).toInt().coerceIn(0, 100) else 0, false)
                setViewVisibility(R.id.widget_progress, if (goal > 0) View.VISIBLE else View.GONE)
                setTextViewText(R.id.widget_next, next?.line(today).orEmpty())
                setViewVisibility(R.id.widget_next, if (next != null) View.VISIBLE else View.GONE)
                setInt(R.id.widget_next, "setMaxLines", nextLines)
                setTextViewText(
                    R.id.widget_last,
                    last?.let {
                        t(
                            "אחרון: ${Format.km(it.distanceM)} ק\"מ · קצב ${Format.pace(Format.avgPace(it.durationMs, it.distanceM))}",
                            "Last: ${Format.km(it.distanceM)} km · pace ${Format.pace(Format.avgPace(it.durationMs, it.distanceM))}"
                        )
                    }
                        ?: t("עדיין אין אימונים", "No workouts yet")
                )
                setViewVisibility(R.id.widget_last, if (showLast) View.VISIBLE else View.GONE)
                setOnClickPendingIntent(R.id.widget_root, open)
                setOnClickPendingIntent(R.id.widget_next, openNext)
                setOnClickPendingIntent(R.id.widget_play, start)
            }
            if (next == null) {
                manager.updateAppWidget(ids, views(showLast = true, nextLines = 1))
                return
            }
            // In a low widget (one row) the next workout takes the place of the last one. A higher one has both, then also room for a long text.
            val font = context.resources.configuration.fontScale
            val both = SPACES_DP + THREE_LINES_DP * font
            val byHeight = listOf(
                1f to views(showLast = false, nextLines = 1),
                both to views(showLast = true, nextLines = 1),
                both + LINE_DP * font to views(showLast = true, nextLines = 2)
            )
            if (Build.VERSION.SDK_INT >= 31) {
                // The phone picks by the size, also when the screen turns.
                manager.updateAppWidget(ids, RemoteViews(byHeight.associate { (height, v) -> SizeF(1f, height) to v }))
            } else ids.forEach { id ->
                val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                manager.updateAppWidget(id, (byHeight.lastOrNull { it.first <= height } ?: byHeight.first()).second)
            }
        }

        /** The heights in widget_walkrun.xml: the spaces with the progress bar, and the lines of text at the normal font size. */
        private const val SPACES_DP = 38f
        private const val THREE_LINES_DP = 58f
        private const val LINE_DP = 19f
    }
}
