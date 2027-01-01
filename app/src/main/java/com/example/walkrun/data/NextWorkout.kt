package com.example.walkrun.data

import com.example.walkrun.tracking.HrZones
import com.example.walkrun.util.t
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The next workout, for the home screen and the widget: of the AI plan (today's, or the next one that was not done), else of
 * the wizard program, else of the 0-to-5 km plan.
 */
data class NextWorkout(
    val from: From,
    /** What to do, for example "ריצה · 5 ק"מ · קצב 6:30". */
    val text: String,
    val type: WorkoutType,
    /** What the workout service gets to start it. */
    val key: String,
    /** Only the AI plan has dates. */
    val date: LocalDate? = null,
    /** Where it is in a plan without dates, for example "שבוע 2 · אימון קל, אימון 2". */
    val place: String = "",
    /** The same, only the week and the workout: "2-2". */
    val step: String? = null
) {
    enum class From { AI, PROGRAM, PLAN }

    /** It can be started now: the workout of today, or of a plan without dates. */
    fun isFor(today: LocalDate): Boolean = date == null || date == today

    /** For the widget, for example "מחר 8:00" or "שלישי 5/1 · 8:00". Null for a plan without dates. */
    fun whenText(today: LocalDate, minuteOfDay: Int): String? = date?.let {
        val time = "${minuteOfDay / 60}:${"%02d".format(Locale.US, minuteOfDay % 60)}"
        when (it) {
            today -> t("היום $time", "today $time")
            today.plusDays(1) -> t("מחר $time", "tomorrow $time")
            else -> "${dayName(it)} · $time"
        }
    }

    companion object {
        /** Null = there is no active plan, or all of it was done. */
        fun of(
            aiPlan: AiPlan?, program: WizardProgram?, programDone: Set<String>, planActive: Boolean, planDone: Set<String>,
            workouts: List<WorkoutEntity>, profile: UserProfile, today: LocalDate
        ): NextWorkout? {
            aiPlan?.next(workouts, today)?.let { return NextWorkout(From.AI, it.summary, it.type ?: WorkoutType.WALK, it.key, date = it.date) }
            program?.next(programDone)?.let { id ->
                val w = program.session(id, WorkoutWizard.level(workouts, HrZones.maxHr(profile.age)), profile)
                val n = id.substringAfter('-')
                return NextWorkout(From.PROGRAM, w.main, w.type, w.key, place = t("${w.sessionTitle}, אימון $n", "${w.sessionTitle}, workout $n"), step = id)
            }
            return TrainingPlan.next(planDone)?.takeIf { planActive }?.let {
                NextWorkout(
                    From.PLAN, it.description, WorkoutType.RUN, it.key,
                    place = t("שבוע ${it.week}, אימון ${it.day}", "week ${it.week}, workout ${it.day}"), step = it.key
                )
            }
        }

        /** For example "שלישי 5/1". */
        fun dayName(d: LocalDate): String = "${YearReview.DAYS[d.dayOfWeek]} ${d.dayOfMonth}/${d.monthValue}"
    }
}

/** The time left to a workout: in days, and in the last day in hours. Less than an hour = both are 0. */
data class TimeLeft(val days: Int, val hours: Int) {
    val text: String
        get() = when {
            days == 1 -> t("עוד יום", "in 1 day")
            days == 2 -> t("עוד יומיים", "in 2 days")
            days > 2 -> t("עוד $days ימים", "in $days days")
            hours == 0 -> t("עוד פחות משעה", "in under an hour")
            hours == 1 -> t("עוד שעה", "in 1 hour")
            hours == 2 -> t("עוד שעתיים", "in 2 hours")
            else -> t("עוד $hours שעות", "in $hours hours")
        }

    companion object {
        /** Null = the time has come. */
        fun of(target: ZonedDateTime, now: ZonedDateTime): TimeLeft? {
            val minutes = ChronoUnit.MINUTES.between(now, target)
            return when {
                now >= target -> null
                // Days as in the calendar: on Friday evening, a workout on Monday morning is 3 days away.
                minutes >= DAY -> TimeLeft(ChronoUnit.DAYS.between(now.toLocalDate(), target.toLocalDate()).toInt(), 0)
                minutes < 60 -> TimeLeft(0, 0)
                else -> TimeLeft(0, ((minutes + 30) / 60).toInt())
            }
        }

        /** When the text has to change. Without a [target], and after it: at midnight, for the day in the texts around it. */
        fun nextChange(target: ZonedDateTime?, now: ZonedDateTime): ZonedDateTime {
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            val left = target?.let { of(it, now) } ?: return midnight
            val next = when {
                left.days > 0 -> target.minusMinutes(DAY - 1)
                left.hours > 1 -> target.minusMinutes(left.hours * 60L - 31)
                left.hours == 1 -> target.minusMinutes(59)
                else -> target
            }
            return if (next < midnight) next else midnight
        }

        private const val DAY = 24 * 60L
    }
}
