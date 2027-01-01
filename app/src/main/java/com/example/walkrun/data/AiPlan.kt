package com.example.walkrun.data

import com.example.walkrun.tracking.Intervals
import com.example.walkrun.util.Format
import com.example.walkrun.util.TimeText
import com.example.walkrun.util.t
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** One day of a plan from an AI app. [type] null = a rest day. One of [km], [minutes] and [rounds] is the goal. */
data class AiDay(
    val date: LocalDate,
    val type: WorkoutType?,
    val km: Double? = null,
    val minutes: Int? = null,
    val rounds: Rounds? = null,
    /** Target pace, seconds per km. With [slowSec] it is the fast end of the range. In a day with rounds: the fast part. */
    val paceSec: Int? = null,
    val note: String = "",
    /** The slow end of the pace range. In a day with rounds: the easy part. */
    val slowSec: Int? = null,
    /** Target heart rate. */
    val pulse: Pulse? = null,
    /** How often the voice tells the distance, the time and the pace. Null = as in the settings. */
    val voice: Voice? = null
) {
    /** [repeats] times [workSec] of effort, with [restSec] easy between them, after a warm-up and before a cool-down. */
    data class Rounds(
        val repeats: Int, val workSec: Int, val restSec: Int,
        val warmupMin: Int = Intervals.MIN_WARMUP_SEC / 60, val cooldownMin: Int = Intervals.MIN_WARMUP_SEC / 60
    ) {
        private val usual get() = warmupMin == Intervals.MIN_WARMUP_SEC / 60 && cooldownMin == Intervals.MIN_WARMUP_SEC / 60
        fun encode() = "${repeats}x${TimeText.mmss(workSec)}/${TimeText.mmss(restSec)}".let { if (usual) it else "$warmupMin+$it+$cooldownMin" }
        /** Warm-up and cool-down included. */
        val totalSec: Int get() = warmupMin * 60 + repeats * workSec + (repeats - 1) * restSec + cooldownMin * 60
    }

    data class Pulse(val min: Int, val max: Int) {
        /** The nearest heart rate zones, for example "Z2" or "Z2-Z3" (the opposite of [AiPlan.zones]). They do not tell the age. */
        fun zones(maxHr: Int): String {
            val a = ((min * 100.0 / maxHr - 40) / 10).roundToInt().coerceIn(1, 5)
            val b = ((max * 100.0 / maxHr - 50) / 10).roundToInt().coerceIn(a, 5)
            return if (a == b) "Z$a" else "Z$a-Z$b"
        }
    }

    /** One of the two: every [km], or every [minutes]. */
    data class Voice(val km: Double? = null, val minutes: Int? = null) {
        val label: String
            get() = when {
                km == 1.0 -> t("כל ק\"מ", "every km")
                km != null -> t("כל ${num(km)} ק\"מ", "every ${num(km)} km")
                minutes == 1 -> t("כל דקה", "every minute")
                else -> t("כל $minutes דקות", "every $minutes min")
            }
        fun encode() = if (km != null) "${num(km)} km" else "$minutes min"
    }

    val rest: Boolean get() = type == null

    /** The goal of the day, for example "5 ק"מ" or "6 × ריצה 1:00 / הליכה 2:00". Empty when the plan gave none. */
    val amount: String
        get() = when {
            rounds != null -> "${rounds.repeats} × $workName ${TimeText.mmss(rounds.workSec)} / $restName ${TimeText.mmss(rounds.restSec)}"
            km != null -> t("${num(km)} ק\"מ", "${num(km)} km")
            minutes != null -> t("$minutes דקות", "$minutes min")
            else -> ""
        }

    /** One line, for example "הליכה · 5 ק"מ · קצב 9:30". */
    val summary: String
        get() = if (type == null) t("מנוחה", "Rest") else listOfNotNull(
            type.label.takeIf { rounds == null || type == WorkoutType.WALK },
            amount.takeIf { it.isNotEmpty() },
            paceText?.takeIf { rounds == null || slowSec == null }?.let { t("קצב $it", "pace $it") }
        ).joinToString(" · ")

    /** For example "9:30", "9:00-10:00", or "מהר 6:30, קל 11:00" in a day with rounds. Null = the plan gave no pace. */
    val paceText: String?
        get() = when {
            paceSec == null -> null
            slowSec == null -> TimeText.mmss(paceSec)
            rounds != null -> t("מהר ${TimeText.mmss(paceSec)}, קל ${TimeText.mmss(slowSec)}", "fast ${TimeText.mmss(paceSec)}, easy ${TimeText.mmss(slowSec)}")
            else -> "${TimeText.mmss(paceSec)}-${TimeText.mmss(slowSec)}"
        }

    /** What else the voice follows, for example "דופק 110-130 · דיווח כל ק"מ". The two paces of the rounds are here too. Empty = nothing. */
    val guide: String
        get() = listOfNotNull(
            paceText?.takeIf { rounds != null && slowSec != null },
            pulse?.let { t("דופק ${it.min}-${it.max}", "heart rate ${it.min}-${it.max}") },
            voice?.let { t("דיווח ${it.label}", "voice ${it.label}") }
        ).joinToString(" · ")

    private val workName get() = if (type == WorkoutType.WALK) t("הליכה מהירה", "Brisk walk") else t("ריצה", "Run")
    private val restName get() = if (type == WorkoutType.WALK) t("הליכה קלה", "Easy walk") else t("הליכה", "Walk")

    /** The voice prompts of a day with rounds: a warm-up walk, the rounds, a cool-down walk. */
    fun intervals(): Intervals? = rounds?.let {
        Intervals(it.workSec * 1000L, it.restSec * 1000L, it.repeats, it.warmupMin * 60_000L, it.cooldownMin * 60_000L, workName, restName)
    }

    val targetM: Double? get() = km?.times(1000)
    val targetMs: Long? get() = minutes?.times(60_000L) ?: intervals()?.totalMs

    /** A usual pace of the day, for the estimates. */
    private val typicalSec: Int get() = if (paceSec != null && slowSec != null) (paceSec + slowSec) / 2 else paceSec ?: if (type == WorkoutType.RUN) 420 else 600

    /** The distance the day adds, for the comparison with a usual week. An estimate for a goal in minutes. */
    val estimatedKm: Double
        get() = if (type == null) 0.0 else km ?: ((targetMs ?: 0L) / 1000.0 / typicalSec)

    /** How long the day takes. An estimate for a goal in km. */
    val estimatedMinutes: Int
        get() = if (type == null) 0 else rounds?.let { it.totalSec / 60 } ?: minutes ?: ((km ?: 0.0) * typicalSec / 60).roundToInt()

    /** One line of the plan, in the format the AI is asked for. It is also how the plan is saved. */
    fun encode(): String = line(pulse?.let { "${it.min}-${it.max}" })

    /** The same line with the heart rate as [pulse]. */
    internal fun line(pulse: String?): String = listOf(
        date.toString(), type?.name ?: "REST",
        rounds?.encode() ?: km?.let { "${num(it)} km" } ?: minutes?.let { "$it min" } ?: "-",
        paceSec?.let { TimeText.mmss(it) + (slowSec?.let { s -> (if (rounds != null) "/" else "-") + TimeText.mmss(s) } ?: "") } ?: "-",
        pulse ?: "-", voice?.encode() ?: "-", note
    ).joinToString(" | ")

    /** The same training as [o], also when the heart rate was written as a zone. */
    fun sameWorkout(o: AiDay, maxHr: Int): Boolean = copy(note = "", pulse = null) == o.copy(note = "", pulse = null) && pulse?.zones(maxHr) == o.pulse?.zones(maxHr)

    /** What the workout service gets when this workout starts. */
    val key: String get() = PREFIX + encode()

    companion object {
        const val PREFIX = "ai:"
        fun byKey(key: String?): AiDay? = key?.takeIf { it.startsWith(PREFIX) }?.let { AiPlan.parseLine(it.removePrefix(PREFIX), null) }
        internal fun num(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.1f", v)
    }
}

/**
 * A plan of a few days that an AI app wrote. The app asks for it in a fixed format ([request]), the user copies the
 * answer back, checks it and approves it. Then there is a reminder on each workout day.
 */
data class AiPlan(val days: List<AiDay>) {
    val last: LocalDate get() = days.last().date

    fun on(date: LocalDate): AiDay? = days.firstOrNull { it.date == date }

    /** The first workout from [today] on that was not done. */
    fun next(workouts: List<WorkoutEntity>, today: LocalDate): AiDay? =
        days.firstOrNull { !it.rest && it.date >= today && done(it, workouts)?.complete != true }

    fun encode(): String = days.joinToString("\n") { it.encode() }

    /** Are there days of the plan from [today] on? Then it can be updated. */
    fun active(today: LocalDate): Boolean = last >= today

    /**
     * This plan as the next part of [old], for the user to check. A workout that did not really change stays as it was: the AI
     * writes the heart rate as a zone, so it comes back a little different. [from]: this is an update of [old] from that date on,
     * and a day that the answer left out stays in the plan. Null = a new plan, and the days of the old one do not count.
     */
    fun onto(old: AiPlan?, maxHr: Int, from: LocalDate? = null): AiPlan {
        if (old == null) return this
        val new = (if (from == null) days else days.filter { it.date >= from }).map { d ->
            old.on(d.date)?.takeIf { it.sameWorkout(d, maxHr) }?.let { it.copy(note = d.note.ifEmpty { it.note }) } ?: d
        }
        val left = if (from == null) emptyList() else old.days.filter { o -> o.date >= from && new.none { it.date == o.date } }
        return AiPlan((new + left).sortedBy { it.date })
    }

    /** With the last days of [old] before this plan, so what was done this week stays in sight and in the next request. */
    fun withPast(old: AiPlan?): AiPlan {
        val first = days.first().date
        return AiPlan(old?.days.orEmpty().filter { it.date < first && it.date >= first.minusDays(DAYS.toLong()) } + days)
    }

    /** A day that is not as it was in the last plan. [before] null = the last plan had no such day. */
    data class Change(val before: AiDay?, val after: AiDay) {
        /** Minutes more or less than before, about. */
        val minutes: Int get() = after.estimatedMinutes - (before?.estimatedMinutes ?: 0)
    }

    /** Only the workouts count: another tip for the day is not a change. */
    fun changesFrom(old: AiPlan): List<Change> = days.mapNotNull { d ->
        val b = old.on(d.date)
        if (b != null && b.copy(note = "") == d.copy(note = "")) null else Change(b, d)
    }

    /** What was done on the date of [day], against its goal. */
    data class Done(val meters: Double, val ms: Long, val complete: Boolean)

    fun done(day: AiDay, workouts: List<WorkoutEntity>, zone: ZoneId = ZoneId.systemDefault()): Done? {
        val l = workouts.filter { Instant.ofEpochMilli(it.startTime).atZone(zone).toLocalDate() == day.date }
        if (l.isEmpty()) return null
        val m = l.sumOf { it.distanceM }
        val ms = l.sumOf { it.durationMs }
        val targetM = day.targetM
        val targetMs = day.targetMs
        return Done(m, ms, when {
            targetM != null -> m >= targetM * ENOUGH
            targetMs != null -> ms >= targetMs * ENOUGH
            else -> true
        })
    }

    /** What the reminder of a day is about. */
    sealed interface Reminder {
        data class Workout(val day: AiDay) : Reminder
        /** The plan is over: time to ask for the next one. */
        data object Finished : Reminder
    }

    fun reminderOn(date: LocalDate): Reminder? = when {
        date == last.plusDays(1) -> Reminder.Finished
        else -> on(date)?.takeIf { !it.rest }?.let { Reminder.Workout(it) }
    }

    /**
     * A better day for the workout of [day], when the weather is not fit all day: a rest day of the plan with better
     * weather, one of the [preferred] days if there is one, and the nearest. Null = none.
     */
    fun betterDay(day: AiDay, forecast: Forecast, preferred: Set<DayOfWeek>, today: LocalDate): AiDay? = days
        .filter { it.rest && it.date >= today && (forecast[it.date]?.level ?: Outdoor.BAD) != Outdoor.BAD }
        .sortedWith(compareBy({ it.date.dayOfWeek !in preferred }, { forecast[it.date]!!.level }, { kotlin.math.abs(ChronoUnit.DAYS.between(day.date, it.date)) }))
        .firstOrNull()

    /** The plan after the days [a] and [b] changed places. */
    fun swap(a: AiDay, b: AiDay): AiPlan =
        AiPlan(days.map { when (it.date) { a.date -> b.copy(date = a.date); b.date -> a.copy(date = b.date); else -> it } })

    /** The next reminder after [now]: a workout day, or the day after the plan. Null = there are no more. */
    fun nextReminder(now: LocalDateTime, minuteOfDay: Int): LocalDateTime? {
        val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
        return (0..ChronoUnit.DAYS.between(now.toLocalDate(), last.plusDays(1)))
            .map { now.toLocalDate().plusDays(it) }
            .firstOrNull { reminderOn(it) != null && it.atTime(time) > now }?.atTime(time)
    }

    /** How much longer the plan is than a usual week: 1.5 = half as much again. Null = too little history. */
    fun againstUsual(workouts: List<WorkoutEntity>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Double? {
        val from = today.minusDays(USUAL_DAYS).atStartOfDay(zone).toInstant().toEpochMilli()
        val until = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val l = workouts.filter { it.startTime in from until until }
        if (l.size < 3) return null
        val perDay = l.sumOf { it.distanceM } / 1000 / USUAL_DAYS
        val length = ChronoUnit.DAYS.between(days.first().date, last) + 1
        return if (perDay <= 0) null else days.sumOf { it.estimatedKm } / maxOf(length, 7L) / perDay
    }

    companion object {
        /** A workout of 80% of the goal counts as done. */
        private const val ENOUGH = 0.8
        private const val USUAL_DAYS = 28L
        const val DAYS = 7
        private const val MAX_DAYS = 14
        private const val MAX_NOTE = 160
        /** A plan this much longer than a usual week gets a warning. */
        const val MUCH_MORE = 1.4
        private const val START = "AI-WALKING-PLAN"

        /** The next [DAYS] days: from today, or from tomorrow in the evening or after a workout today. */
        fun firstDay(now: LocalDateTime, workoutToday: Boolean): LocalDate =
            if (workoutToday || now.hour >= 17) now.toLocalDate().plusDays(1) else now.toLocalDate()

        /**
         * The part of the request that asks for the plan in a format the app can read. [preferred]: train only on these days; empty = any day.
         * [block]: ask for a block of lines to copy. False when the answer comes back to the app by itself, in fields ([AiAnswer.schema]).
         * [update]: the plan of now goes on, and only what needs to change does ([progress] is in the request too).
         */
        fun request(first: LocalDate, preferred: Set<DayOfWeek> = emptySet(), forecast: Forecast? = null, block: Boolean = true, update: Boolean = false): String = buildString {
            if (update) {
                appendLine(t("## איך לעדכן את התוכנית", "## How to update the plan"))
                appendLine(t(
                    "השאר כל יום שעדיין מתאים בדיוק כמו שהוא, עם אותם ערכים. שנה רק מה שצריך בגלל האימון שהיה, אימון שלא בוצע או התחזית.\n" +
                        "אחרי אימון קשה או ארוך מהמתוכנן, היום שאחריו קל או מנוחה. אימון שלא בוצע: העבר ליום מתאים או ותר עליו, ואל תוסיף אותו מעל אימון אחר.\n" +
                        "השלם את הימים שעדיין אין להם תוכנית, כך שיהיו 7 ימים מלאים.",
                    "Keep each day that still fits exactly as it is, with the same values. Change only what is needed because of the workout I did, a workout I missed or the forecast.\n" +
                        "After a workout that was hard or longer than planned, the next day is easy or a rest day. A missed workout: move it to a day that fits or drop it, and do not add it on top of another one.\n" +
                        "Fill in the days that have no plan yet, so there are 7 full days."
                ))
                appendLine()
            }
            val weather = (0L until DAYS).mapNotNull { forecast?.get(first.plusDays(it)) }
            if (weather.isNotEmpty()) {
                appendLine(t("## תחזית מזג האוויר (טמפרטורה מורגשת)", "## Weather forecast (felt temperature)"))
                weather.forEach { appendLine("${it.date} (${YearReview.DAYS[it.date.dayOfWeek]}): ${it.line}.") }
                appendLine(t(
                    "התחשב בתחזית: אל תתכנן אימון בחוץ בזמן שמסומן \"לא מתאים\". אם כל היום לא מתאים, העבר את האימון ליום אחר וכתוב REST. " +
                        "ביום חם, גשום או עם רוח חזקה, קצר או הקל את האימון. בהערה של כל יום אימון כתוב באיזה חלק של היום עדיף לצאת.",
                    "Take the forecast into account: do not plan a workout outside at a time marked \"not fit\". If the whole day is not fit, move the workout to another day and write REST. " +
                        "On a hot, rainy or very windy day, make the workout shorter or easier. In the note of each workout day, write which part of the day is better."
                ))
                appendLine()
            }
            appendLine(t("## פורמט התוכנית", "## Plan format"))
            if (block) {
                appendLine(t(
                    "בסוף התשובה כתוב את התוכנית שוב, לבדה, בתוך בלוק קוד נפרד (```), כדי שאוכל להעתיק רק אותה בלחיצה אחת ולהדביק באפליקציה. " +
                        "בתוך הבלוק: שורה אחת לכל יום, בדיוק בפורמט הזה, בלי שום טקסט אחר:",
                    "At the end of the answer, write the plan again, on its own, in a separate code block (```), so I can copy only it with one tap and paste it in the app. " +
                        "Inside the block: one line for each day, in exactly this format, with no other text:"
                ))
                appendLine("```")
                appendLine(START)
                appendLine(t("YYYY-MM-DD | WALK או RUN או REST | כמות | קצב | דופק | דיווח | הערה קצרה", "YYYY-MM-DD | WALK or RUN or REST | amount | pace | heart rate | voice | short note"))
                appendLine("END")
                appendLine("```")
                appendLine(t(
                    "את ההערכה וההסברים כתוב לפני הבלוק, לא בתוכו. מה שלא רלוונטי: -.\n" +
                        "כמות: \"5 km\", או \"40 min\", או סבבים \"5+6x1:00/2:00+5\" (5 דקות חימום, 6 פעמים דקה מהר ושתי דקות קל, 5 דקות שחרור).\n" +
                        "קצב: דקות לק\"מ, מהקצב המהיר לאיטי, כמו 9:00-10:00. בסבבים: קצב החלק המהיר / קצב החלק הקל, כמו 6:30/11:00.\n" +
                        "דופק: טווח כמו 110-130, או אזור כמו Z2.\n" +
                        "דיווח: כל כמה לדווח לי בקול על המרחק, הזמן והקצב, כמו 1 km או 5 min.",
                    "Write the assessment and the explanations before the block, not in it. Write - for what is not relevant.\n" +
                        "Amount: \"5 km\", or \"40 min\", or rounds \"5+6x1:00/2:00+5\" (5 minutes of warm-up, 6 times 1 minute fast and 2 minutes easy, 5 minutes of cool-down).\n" +
                        "Pace: minutes per km, from the fast to the slow one, like 9:00-10:00. In rounds: the pace of the fast part / the pace of the easy part, like 6:30/11:00.\n" +
                        "Heart rate: a range like 110-130, or a zone like Z2.\n" +
                        "Voice: how often to tell me the distance, the time and the pace, like 1 km or 5 min."
                ))
            } else appendLine(t(
                "מלא את שדות התשובה. כתוב טקסט קצר ופשוט. לכל יום ב-days תאריך אחד מהרשימה, לפי הסדר.",
                "Fill in the fields of the answer. Write short, simple text. Each day in days is one date of the list, in order."
            ))
            appendLine(t(
                "האפליקציה מנחה אותי בקול בזמן האימון לפי הערכים האלה (סבבים, קצב מהיר ואיטי, דופק ותדירות הדיווח), לכן מלא אותם בכל יום אימון, לפי האימונים שלי.",
                "The app guides me by voice during the workout by these values (rounds, fast and slow pace, heart rate and how often to report), so fill them in for each workout day, based on my workouts."
            ))
            appendLine(t("התאריכים: ", "The dates: ") + (0L until DAYS).joinToString(", ") {
                val d = first.plusDays(it)
                "$d (${YearReview.DAYS[d.dayOfWeek]}${if (d.dayOfWeek in preferred) t(", יום אימון", ", training day") else ""})"
            } + ".")
            if (preferred.isNotEmpty()) appendLine(
                t("תכנן אימונים רק בימים שמסומנים \"יום אימון\". בשאר הימים כתוב REST.", "Plan workouts only on the dates marked \"training day\". Write REST for the other dates.") +
                    if (weather.isEmpty()) "" else t(" רק אם מזג האוויר ביום כזה לא מתאים, מותר להעביר את האימון ליום סמוך.",
                        " Only when the weather of such a day is not fit, the workout may move to a nearby day.")
            )
            append(t("השאר לפחות יום מנוחה אחד, ואל תוסיף יותר מכ-10% לעומת השבוע הרגיל שלי.",
                "Keep at least one rest day, and do not add more than about 10% to my usual week."))
        }

        /**
         * The plan of now for an update: each day as it is in the plan, and what was done of it. The heart rate is written as zones,
         * and the tips of the days are left out when [notes] is false, because they can tell what the user wrote about himself.
         */
        fun progress(plan: AiPlan, workouts: List<WorkoutEntity>, today: LocalDate, maxHr: Int, notes: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
            val lines = plan.days.filter { it.date >= today.minusDays(DAYS.toLong()) }.map { d ->
                val done = plan.done(d, workouts, zone)
                val result = when {
                    done != null -> "${Format.km(done.meters)} ${t("ק\"מ", "km")}, ${Format.duration(done.ms)}" + if (d.rest) t(" (לא תוכנן)", " (not planned)") else ""
                    d.date >= today -> t("עוד לא", "not yet")
                    d.rest -> t("מנוחה", "rested")
                    else -> t("לא בוצע", "not done")
                }
                "${d.copy(note = if (notes) d.note else "").line(d.pulse?.zones(maxHr)).trimEnd(' ', '|')} ← $result"
            }
            return (listOf(t("## התוכנית שלי עכשיו, ומה ביצעתי (תאריך | סוג | כמות | קצב | דופק | דיווח | הערה ← ביצוע)",
                "## My plan now, and what I did (date | type | amount | pace | heart rate | voice | note ← done)")) + lines).joinToString("\n")
        }

        /** How the last plan went, for the next request. Empty when none of its workout days has passed yet. */
        fun report(plan: AiPlan, workouts: List<WorkoutEntity>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
            val lines = plan.days.filter { !it.rest && it.date <= today }.mapNotNull { d ->
                val done = plan.done(d, workouts, zone)
                when {
                    done != null -> "${d.date}: ${d.summary} ← ${Format.km(done.meters)} ${t("ק\"מ", "km")}, ${Format.duration(done.ms)}"
                    d.date == today -> null // There is still time today.
                    else -> "${d.date}: ${d.summary} ← ${t("לא בוצע", "not done")}"
                }
            }
            return if (lines.isEmpty()) "" else (listOf(t("## התוכנית הקודמת, ומה ביצעתי", "## The last plan, and what I did")) + lines).joinToString("\n")
        }

        /**
         * The plan in the answer that was copied from the AI app. Only days from [today] on.
         * It reads the fixed format, and also a table with dates, in Hebrew or English.
         * [maxHr]: turns a heart rate zone into beats per minute. Null = a zone is left out.
         */
        fun parse(text: String, today: LocalDate, maxHr: Int? = null): Parsed {
            val copied = text.takeLast(MAX_TEXT)
            // After the last mark: a whole chat can hold older plans too. Without a plan there, look everywhere.
            val all = listOf(copied.substringAfterLast(START), copied)
                .map { part -> part.lines().mapNotNull { parseLine(it, today, maxHr) } }.firstOrNull { it.isNotEmpty() }.orEmpty()
            val days = all.filter { it.date >= today && it.date <= today.plusDays(60) }
                .associateBy { it.date }.values.sortedBy { it.date }.take(MAX_DAYS)
            return when {
                days.any { !it.rest } -> Parsed.Found(AiPlan(days))
                all.any { it.date < today } -> Parsed.Past
                else -> Parsed.Nothing
            }
        }

        sealed interface Parsed {
            data class Found(val plan: AiPlan) : Parsed
            /** There is a plan, but its dates have passed. */
            data object Past : Parsed
            data object Nothing : Parsed
        }

        /** The saved plan. */
        fun decode(s: String?): AiPlan? =
            s?.lines()?.mapNotNull { parseLine(it, null) }?.sortedBy { it.date }?.takeIf { it.isNotEmpty() }?.let { AiPlan(it) }

        private const val MAX_TEXT = 40_000
        private val MARKS = Regex("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069*`]")
        private val ISO = Regex("(20\\d\\d)-(\\d{1,2})-(\\d{1,2})")
        private val DAY_FIRST = Regex("(\\d{1,2})[./](\\d{1,2})(?:[./](20\\d\\d|\\d\\d))?")
        /** "6x1:00/2:00", also with a warm-up and a cool-down in minutes: "5+6x1:00/2:00+5". */
        private val ROUNDS = Regex("(?:(\\d{1,2})\\s*\\+\\s*)?(\\d{1,2})\\s*[x×X]\\s*(\\d{1,2}(?::\\d{2})?)\\s*/\\s*(\\d{1,2}(?::\\d{2})?)(?:\\s*\\+\\s*(\\d{1,2}))?")
        private val KM = Regex("(\\d{1,2}(?:[.,]\\d{1,2})?)\\s*(?:km|KM|Km|ק[\"״'׳”]{0,2}מ|קילומטר)")
        private val MIN = Regex("(\\d{1,3})\\s*(?:min|MIN|דק)")
        private val PACE = Regex("(\\d{1,2}:\\d{2})(?:\\s*[-–/]\\s*(\\d{1,2}:\\d{2}))?")
        private val PULSE = Regex("(?:דופק|HR)?\\s*(\\d{2,3})\\s*[-–]\\s*(\\d{2,3})\\s*(?:bpm|פעימות.*)?", RegexOption.IGNORE_CASE)
        private val ZONE = Regex("(?:z|zone|אזור)\\s*([1-5])(?:\\s*[-–]\\s*z?([1-5]))?", RegexOption.IGNORE_CASE)
        private val VOICE = Regex("(?:every|כל)?\\s*(\\d{1,4}(?:[.,]\\d{1,2})?)\\s*(km|ק[\"״'׳”]{0,2}מ|קילומטר.*|min.*|דק.*)", RegexOption.IGNORE_CASE)
        private val PACES = 150..1500

        /** One line. [today] is for dates without a year; null = only the saved format. */
        internal fun parseLine(raw: String, today: LocalDate?, maxHr: Int? = null): AiDay? {
            val cells = raw.replace(MARKS, "").trim().trim('|').split('|').map { it.trim() }
            if (cells.size < 2) return null
            val date = date(cells[0], today) ?: return null
            // A table can have the name of the day in the second column.
            val typeAt = cells.indices.drop(1).firstOrNull { kind(cells[it]) != null } ?: return null
            val kind = kind(cells[typeAt])!!
            if (kind == Kind.REST) return AiDay(date, null, note = note(cells.drop(typeAt + 1)))
            val type = if (kind == Kind.RUN) WorkoutType.RUN else WorkoutType.WALK
            val rest = cells.drop(typeAt + 1)
            val amount = rest.getOrElse(0) { "" }
            val rounds = ROUNDS.find(amount)?.destructured?.let { (warm, n, w, r, cool) ->
                val work = TimeText.parse(w) ?: 0
                val easy = TimeText.parse(r) ?: 0
                AiDay.Rounds(n.toInt(), work, easy, (warm.toIntOrNull() ?: 5).coerceIn(5, 30), (cool.toIntOrNull() ?: 5).coerceIn(0, 30))
                    .takeIf { n.toInt() in 1..40 && work in 10..3600 && easy in 10..1800 }
            }
            val km = if (rounds == null) KM.find(amount)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it in 0.3..60.0 } else null
            val minutes = if (rounds == null && km == null) MIN.find(amount)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 5..400 } else null
            val paces = PACE.find(rest.getOrElse(1) { "" })?.groupValues?.drop(1)?.mapNotNull { TimeText.parse(it) }?.filter { it in PACES }?.distinct()?.sorted().orEmpty()
            // The heart rate and the voice are missing in a plan of an older version, and in a table: then these cells are the note.
            var pulse: AiDay.Pulse? = null
            var voice: AiDay.Voice? = null
            var at = 2
            while (at < 4 && at < rest.size) {
                val cell = rest[at]
                // An impossible value is left out, and does not become a note.
                if (cell.isNotEmpty() && cell != "-" && cell != "–" && listOf(PULSE, ZONE, VOICE).none { it.matches(cell) }) break
                pulse = pulse ?: pulse(cell, maxHr)
                voice = voice ?: voice(cell)
                at++
            }
            return AiDay(date, type, km?.let { (it * 10).roundToInt() / 10.0 }, minutes, rounds, paces.firstOrNull(), note(rest.drop(at)), paces.getOrNull(1), pulse, voice)
        }

        private fun pulse(cell: String, maxHr: Int?): AiDay.Pulse? {
            PULSE.matchEntire(cell)?.destructured?.let { (a, b) ->
                val low = minOf(a.toInt(), b.toInt())
                val high = maxOf(a.toInt(), b.toInt())
                return AiDay.Pulse(low, high).takeIf { low >= 60 && high <= 210 && high - low >= 5 }
            }
            val (a, b) = ZONE.matchEntire(cell)?.destructured ?: return null
            return zones(a.toInt(), b.toIntOrNull() ?: a.toInt(), maxHr ?: return null)
        }

        /** The heart rate of the zones [a] to [b] (1..5: from 50% of the maximum, 10% each). */
        fun zones(a: Int, b: Int, maxHr: Int): AiDay.Pulse =
            AiDay.Pulse(maxHr * (40 + 10 * minOf(a, b)) / 100, maxHr * (50 + 10 * maxOf(a, b)) / 100)

        private fun voice(cell: String): AiDay.Voice? {
            val (n, unit) = VOICE.matchEntire(cell)?.destructured ?: return null
            val v = n.replace(',', '.').toDouble()
            return if (unit.lowercase().let { it.startsWith("min") || it.startsWith("דק") }) AiDay.Voice(minutes = v.roundToInt()).takeIf { v in 1.0..60.0 }
            else AiDay.Voice(km = (v * 10).roundToInt() / 10.0).takeIf { v in 0.2..20.0 }
        }

        private enum class Kind { WALK, RUN, REST }

        private fun kind(cell: String): Kind? {
            val c = cell.lowercase()
            return when {
                "rest" in c || "מנוחה" in c || "חופש" in c -> Kind.REST
                "run" in c || "ריצ" in c || "jog" in c -> Kind.RUN
                "walk" in c || "הליכ" in c -> Kind.WALK
                else -> null
            }
        }

        private fun date(cell: String, today: LocalDate?): LocalDate? {
            ISO.find(cell)?.destructured?.let { (y, m, d) -> return runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull() }
            if (today == null) return null
            val (d, m, y) = DAY_FIRST.find(cell)?.destructured ?: return null
            return runCatching {
                if (y.isNotEmpty()) LocalDate.of(if (y.length == 2) 2000 + y.toInt() else y.toInt(), m.toInt(), d.toInt())
                // No year: the date nearest to today ("2/1" at the end of December is next year).
                else (-1L..1L).map { LocalDate.of(today.year + it.toInt(), m.toInt(), d.toInt()) }.minBy { kotlin.math.abs(ChronoUnit.DAYS.between(today, it)) }
            }.getOrNull()
        }

        private fun note(cells: List<String>) =
            cells.filter { it.isNotEmpty() && it != "-" && it != "–" }.joinToString(", ").replace(Regex("\\s+"), " ").take(MAX_NOTE)
    }
}
