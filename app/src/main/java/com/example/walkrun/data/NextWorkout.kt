package com.example.walkrun.data

import com.example.walkrun.tracking.HrZones
import com.example.walkrun.util.t
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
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

/** The time left: whole days, and the hours, minutes and seconds that a clock in the widget counts down by itself. */
data class Countdown(val days: Int, val ms: Long) {
    companion object {
        private val DAY = Duration.ofDays(1).toMillis()
        /** Shortly before the number of days goes down, the clock goes on from 24 hours. So it does not pass zero while days are left. */
        private val MARGIN = Duration.ofMinutes(15).toMillis()

        /** Null = the time has come. */
        fun of(target: Instant, now: Instant): Countdown? {
            val left = Duration.between(now, target).toMillis()
            if (left <= 0) return null
            val days = (left - MARGIN).coerceAtLeast(0) / DAY
            return Countdown(days.toInt(), left - days * DAY)
        }

        /** When the widget has to be drawn again: the days go down, the time has come, or a new day starts at [midnight]. */
        fun nextChange(target: Instant?, now: Instant, midnight: Instant): Instant {
            val c = target?.let { of(it, now) } ?: return midnight
            return minOf(midnight, now.plusMillis(if (c.days > 0) c.ms - MARGIN else c.ms))
        }
    }
}
