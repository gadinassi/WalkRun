package com.example.walkrun.report

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.walkrun.MainActivity
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.AiDay
import com.example.walkrun.data.AiPlan
import com.example.walkrun.data.DayForecast
import com.example.walkrun.data.Outdoor
import com.example.walkrun.util.t
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The reminder on each workout day of the plan from an AI app, and one after the last day, to ask for a new plan. */
object PlanReminders {
    const val ACTION = "com.example.walkrun.PLAN_REMINDER"
    private const val REQUEST = 2
    private const val NOTIFY_ID = 30

    /** Sets the next reminder, or removes it when there is nothing to remind. Call after every change of the plan or the time. */
    suspend fun schedule(app: WalkRunApp) {
        val alarms = app.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            app, REQUEST, Intent(app, WeeklyReportReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val reminder = app.settings.aiPlanReminder.first()
        val next = app.settings.aiPlan.first()?.takeIf { reminder.on }?.nextReminder(LocalDateTime.now(), reminder.minuteOfDay)
        if (next == null) {
            alarms.cancel(pi)
            return
        }
        // Not an exact alarm, so no special permission is needed. It also comes while the phone rests overnight.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi)
    }

    /** Today's reminder. Nothing on a rest day, or when the workout of today is already done. */
    suspend fun notifyToday(app: WalkRunApp) {
        if (!app.settings.aiPlanReminder.first().on) return
        val plan = app.settings.aiPlan.first() ?: return
        when (val r = plan.reminderOn(LocalDate.now())) {
            null -> return
            is AiPlan.Reminder.Workout -> {
                if (plan.done(r.day, app.workouts.all.first())?.complete == true) return
                // The phone gives a job like this about 10 seconds. Without an answer by then, the reminder comes without the weather.
                val weather = withTimeoutOrNull(7000) { PlanWeather.forecast(app, background = true) }?.get(LocalDate.now())
                val (title, text) = text(r.day, weather)
                show(app, title, text)
            }
            AiPlan.Reminder.Finished -> show(
                app, t("התוכנית מה-AI הסתיימה", "The AI plan is finished"),
                t("אפשר לבקש תוכנית חדשה, לפי מה שביצעת.", "You can ask for a new one, based on what you did.")
            )
        }
    }

    /** The title and the text of a workout day. When the weather is not fit all day, that comes first. */
    internal fun text(day: AiDay, weather: DayForecast?): Pair<String, String> =
        if (weather?.level == Outdoor.BAD) t("⚠️ ${weather.reason} היום, עדיף לדחות את האימון", "⚠️ ${weather.reason} today, better to postpone the workout") to
            t("בתוכנית: ${day.summary}. לחיצה מציגה מתי מתאים יותר.", "In the plan: ${day.summary}. Tap to see when it suits better.")
        else t("היום: ${day.summary}", "Today: ${day.summary}") to
            listOfNotNull(day.note.ifEmpty { null }, weather?.short).joinToString("\n").ifEmpty { t("לחיצה פותחת את האימון.", "Tap to open the workout.") }

    /** False when the phone does not let the app show notifications. */
    fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    private fun show(context: Context, title: String, text: String) {
        if (!allowed(context)) return
        val open = PendingIntent.getActivity(
            context, NOTIFY_ID,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_AI_PLAN, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, WalkRunApp.PLAN_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(NOTIFY_ID, n)
    }
}
