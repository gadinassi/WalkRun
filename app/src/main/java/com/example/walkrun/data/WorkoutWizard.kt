package com.example.walkrun.data

import com.example.walkrun.tracking.HrZones
import com.example.walkrun.tracking.Intervals
import com.example.walkrun.tracking.Metrics
import com.example.walkrun.util.TimeText
import com.example.walkrun.util.t
import kotlin.math.roundToInt

/** The goals the wizard offers, after the time is chosen. */
enum class WizardGoal(val icon: String) {
    BURN("🔥"),
    FITNESS("❤️"),
    SPEED("⚡"),
    START_RUN("🏃"),
    K5("🎯"),
    K10("🎯"),
    HALF("🏅"),
    MARATHON("🏆"),
    RECOVERY("🧘");

    val label: String
        get() = when (this) {
            BURN -> t("שריפת קלוריות", "Burn calories")
            FITNESS -> t("שיפור כושר אירובי", "Improve aerobic fitness")
            SPEED -> t("שיפור מהירות", "Improve speed")
            START_RUN -> t("להתחיל לרוץ", "Start running")
            K5 -> t("הכנה ל-5 ק\"מ", "Train for a 5K")
            K10 -> t("הכנה ל-10 ק\"מ", "Train for a 10K")
            HALF -> t("הכנה לחצי מרתון", "Train for a half marathon")
            MARATHON -> t("הכנה למרתון", "Train for a marathon")
            RECOVERY -> t("התאוששות", "Recovery")
        }

    val about: String
        get() = when (this) {
            BURN -> t("זמן ארוך באזור דופק 2–3, עם האצות קצרות", "Long time in heart rate zone 2–3, with short pickups")
            FITNESS -> t("קטעים מאומצים באזור 3–4 ומנוחה פעילה", "Hard efforts in zone 3–4 with active rest")
            SPEED -> t("קטעים קצרים ומהירים, מנוחה ארוכה", "Short, fast efforts with long rests")
            START_RUN -> t("ריצה והליכה לסירוגין, מותאם לרמה שלך", "Alternate running and walking, matched to your level")
            K5 -> t("ריצה בקצב המטרה, עם הפסקות קצרות", "Running at goal pace, with short breaks")
            K10 -> t("קטעי קצב ארוכים, סיבולת", "Long tempo efforts, endurance")
            HALF -> t("ריצה ארוכה בקצב קל", "Long run at an easy pace")
            MARATHON -> t("סיבולת ארוכה בקצב קל מאוד", "Long endurance at a very easy pace")
            RECOVERY -> t("הליכה קלה באזור 1–2, אחרי ימים עמוסים", "Easy walk in zone 1–2, after busy days")
        }
}

/**
 * The work/rest names of wizard workouts. They are stored in the workout key in Hebrew (the
 * original, language-neutral id: old keys keep decoding) and translated only when shown or spoken.
 */
object WizardNames {
    fun show(id: String): String = when (id) {
        "ריצה" -> t("ריצה", "Run")
        "הליכה" -> t("הליכה", "Walk")
        "הליכה קלה" -> t("הליכה קלה", "Easy walk")
        "הליכה מהירה" -> t("הליכה מהירה", "Brisk walk")
        "הליכה מהירה מאוד" -> t("הליכה מהירה מאוד", "Very brisk walk")
        "ריצה קלה" -> t("ריצה קלה", "Easy run")
        "ריצה קלה מאוד" -> t("ריצה קלה מאוד", "Very easy run")
        "ריצה בקצב" -> t("ריצה בקצב", "Tempo run")
        "ריצה מהירה" -> t("ריצה מהירה", "Fast run")
        "ריצה בקצב 5 ק\"מ" -> t("ריצה בקצב 5 ק\"מ", "5K-pace run")
        "ריצה בקצב 10 ק\"מ" -> t("ריצה בקצב 10 ק\"מ", "10K-pace run")
        else -> id
    }
}

/**
 * A workout made by the wizard: warm-up, [repeats] rounds of work and rest, cool-down.
 * It runs on the interval engine, with its own names for the work and the rest ("ריצה", "הליכה מהירה"...).
 * [workId]/[restId] are the stored (Hebrew) names; [workName]/[restName] are them in the app language.
 */
data class WizardWorkout(
    val goal: WizardGoal,
    val type: WorkoutType,
    val workSec: Int,
    val restSec: Int,
    val repeats: Int,
    val warmupSec: Int,
    val cooldownSec: Int,
    val workId: String,
    val restId: String,
    /** Target pace (s/km) of the work, the rest and the warm-up/cool-down walk. */
    val workPace: Int,
    val restPace: Int,
    val easyPace: Int,
    /** Heart rate range of the work, bpm. */
    val workHr: IntRange,
    val distanceM: Double,
    val kcal: Double,
    val notes: List<String>,
    /** The session of a wizard program ("2-3" = week 2, workout 3). Null = a single workout. */
    val programId: String? = null,
    /** For example "שבוע 2 · אימון קל". Empty for a single workout. */
    val sessionTitle: String = ""
) {
    val totalSec: Int get() = warmupSec + repeats * workSec + (repeats - 1) * restSec + cooldownSec

    /** The work/rest names in the app language. */
    val workName: String get() = WizardNames.show(workId)
    val restName: String get() = WizardNames.show(restId)

    fun intervals() = Intervals(
        workSec * 1000L, restSec * 1000L, repeats, warmupSec * 1000L, cooldownSec * 1000L,
        workName = workName, restName = restName
    )

    /** The key the workout service gets (it rebuilds the workout from it). Holds the stored (Hebrew) names. */
    val key: String
        get() = (listOf(PREFIX, goal.name, type.name, workSec, restSec, repeats, warmupSec, cooldownSec, workId, restId) +
            listOfNotNull(programId)).joinToString("|")

    /** For example "6 × ריצה 1:00 / הליכה 2:00" or "ריצה 30:00 ברצף". */
    val main: String
        get() = if (repeats == 1) t("$workName ${TimeText.mmss(workSec)} ברצף", "$workName ${TimeText.mmss(workSec)} continuous")
        else "$repeats × $workName ${TimeText.mmss(workSec)} / $restName ${TimeText.mmss(restSec)}"

    companion object {
        const val PREFIX = "wiz"

        /** The workout settings from a key; the paces and estimates are not in the key. */
        fun decode(key: String?): WizardWorkout? {
            val p = key?.split("|") ?: return null
            if (p.size !in 10..11 || p[0] != PREFIX) return null
            return runCatching {
                WizardWorkout(
                    WizardGoal.valueOf(p[1]), WorkoutType.valueOf(p[2]), p[3].toInt(), p[4].toInt(), p[5].toInt(),
                    p[6].toInt(), p[7].toInt(), p[8], p[9], 0, 0, 0, 0..0, 0.0, 0.0, emptyList(), p.getOrNull(10)
                )
            }.getOrNull()
        }
    }
}

/** Builds a workout from the time, the goal, the workout history, the age and the weight. */
object WorkoutWizard {
    val MINUTES = listOf(20, 30, 45, 60, 75, 90)

    /** What the history says about the user. */
    data class Level(
        /** Typical walk and run pace, s/km. */
        val walkPace: Int,
        val runPace: Int,
        /** Ran at least twice in the last 6 weeks. */
        val runner: Boolean,
        /** Longest workout of the last 6 weeks, minutes. */
        val longestMin: Int,
        /** Load of the last 7 days against the usual week (null = not enough history). */
        val loadRatio: Double?
    )

    fun level(workouts: List<WorkoutEntity>, maxHr: Int, now: Long = System.currentTimeMillis()): Level {
        val recent = workouts.filter { it.startTime >= now - 42L * 24 * 3600_000 && it.distanceM >= 500 }
        fun median(l: List<Int>) = l.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
        fun pace(w: WorkoutEntity) = (w.durationMs / 1000.0 / (w.distanceM / 1000.0)).roundToInt()
        val walks = recent.filter { it.type == WorkoutType.WALK.name }.map(::pace).filter { it in 420..1200 }
        val runs = recent.filter { it.type == WorkoutType.RUN.name }.map(::pace).filter { it in 200..540 }
        val walkPace = median(walks) ?: 600
        val runPace = median(runs) ?: (walkPace * 0.72).roundToInt().coerceIn(330, 480)
        return Level(
            walkPace, runPace, runs.size >= 2,
            (recent.maxOfOrNull { it.durationMs } ?: 0L).div(60_000).toInt(),
            Training.status(workouts, maxHr, now).ratio
        )
    }

    /** Goals that fit [level], the best fit first (recovery first after a very heavy week). */
    fun recommended(level: Level): WizardGoal? = when {
        (level.loadRatio ?: 1.0) > 1.4 -> WizardGoal.RECOVERY
        !level.runner -> WizardGoal.BURN
        else -> null
    }

    /**
     * [intensity]: 1 = the normal workout; lower = shorter efforts and longer rests (easy days,
     * early weeks of a program), higher = longer efforts (later weeks).
     */
    fun build(minutes: Int, goal: WizardGoal, level: Level, profile: UserProfile, intensity: Double = 1.0): WizardWorkout {
        val maxHr = HrZones.maxHr(profile.age)
        val bmi = profile.weightKg / Math.pow(profile.heightCm / 100.0, 2.0)
        val older = profile.age >= 60
        val heavy = bmi >= 30
        val tired = (level.loadRatio ?: 1.0) > 1.3
        val notes = mutableListOf<String>()

        val w = level.walkPace
        val r = level.runPace
        val easyWalk = (w * 1.06).roundToInt()
        val briskWalk = (w * 0.94).roundToInt()
        val fastWalk = (w * 0.86).roundToInt()
        val easyRun = (r * 1.10).roundToInt()
        val tempoRun = (r * 0.96).roundToInt()
        val fastRun = (r * 0.88).roundToInt()

        // Warm-up: at least 5 minutes (the app rule); cool-down 5 minutes, 3 in short workouts.
        val warm = Intervals.MIN_WARMUP_SEC
        val cool = if (minutes <= 20) 180 else 300
        val middle = minutes * 60 - warm - cool

        class Shape(val type: WorkoutType, val work: Int, val rest: Int, val workName: String, val restName: String,
                    val workPace: Int, val restPace: Int, val zone: IntRange)

        // Running goals for someone who does not run yet, or with a high BMI: run/walk with short runs.
        fun runWalk(runSec: Int, walkSec: Int, pace: Int) =
            Shape(WorkoutType.RUN, runSec, walkSec, "ריצה", "הליכה", pace, easyWalk, 3..3)

        val shape = when (goal) {
            WizardGoal.RECOVERY -> Shape(WorkoutType.WALK, middle, 0, "הליכה קלה", "", easyWalk, easyWalk, 1..2)
            WizardGoal.BURN ->
                if (level.runner && !heavy && !older && minutes <= 45)
                    Shape(WorkoutType.RUN, 300, 60, "ריצה קלה", "הליכה", easyRun, easyWalk, 2..3)
                else Shape(WorkoutType.WALK, 60, 240, "הליכה מהירה מאוד", "הליכה מהירה", fastWalk, briskWalk, 2..3)
            WizardGoal.FITNESS ->
                if (level.runner && !heavy) Shape(WorkoutType.RUN, 240, 120, "ריצה בקצב", "הליכה", tempoRun, easyWalk, 3..4)
                else Shape(WorkoutType.WALK, 180, 120, "הליכה מהירה מאוד", "הליכה קלה", fastWalk, easyWalk, 3..4)
            WizardGoal.SPEED ->
                if (level.runner && !heavy) Shape(WorkoutType.RUN, if (older) 45 else 60, 90, "ריצה מהירה", "הליכה", fastRun, easyWalk, 4..4)
                else Shape(WorkoutType.WALK, 60, 90, "הליכה מהירה מאוד", "הליכה קלה", fastWalk, easyWalk, 3..4)
            WizardGoal.START_RUN ->
                if (level.runner) runWalk(180, 60, easyRun) else runWalk(if (heavy || older) 45 else 60, 120, easyRun)
            WizardGoal.K5 ->
                if (level.runner && !heavy) Shape(WorkoutType.RUN, 480, 90, "ריצה בקצב 5 ק\"מ", "הליכה", tempoRun, easyWalk, 3..4)
                else runWalk(90, 90, easyRun)
            WizardGoal.K10 ->
                if (level.runner && !heavy) Shape(WorkoutType.RUN, 720, 120, "ריצה בקצב 10 ק\"מ", "הליכה", (r * 1.0).roundToInt(), easyWalk, 3..3)
                else runWalk(120, 90, easyRun)
            WizardGoal.HALF ->
                if (level.runner && !heavy) Shape(WorkoutType.RUN, 900, 60, "ריצה קלה", "הליכה", easyRun, easyWalk, 2..3)
                else runWalk(180, 60, easyRun)
            WizardGoal.MARATHON ->
                if (level.runner && !heavy) Shape(WorkoutType.RUN, 1200, 60, "ריצה קלה מאוד", "הליכה", (r * 1.15).roundToInt(), easyWalk, 2..2)
                else runWalk(240, 60, (r * 1.15).roundToInt())
        }

        // Rounds that fit the time; the seconds left over go to the cool-down.
        // Whole 5 seconds ("1:10", not "1:08").
        fun round5(sec: Double) = ((sec / 5).roundToInt() * 5)
        var work = round5(shape.work * intensity).coerceIn(20, middle)
        var rest = if (shape.rest == 0) 0 else round5(shape.rest / intensity).coerceAtLeast(30)
        if (tired && goal != WizardGoal.RECOVERY) {
            // A heavy week: shorter efforts, longer rests.
            work = (work * 0.8).roundToInt()
            rest = (rest * 1.3).roundToInt()
            notes += t("השבוע שלך עמוס מהרגיל, לכן הקטעים קצרים יותר והמנוחה ארוכה יותר.",
                "Your week is busier than usual, so the efforts are shorter and the rests longer.")
        }
        val repeats = if (rest == 0) 1 else ((middle + rest) / (work + rest)).coerceAtLeast(1)
        if (repeats == 1) { work = middle; rest = 0 }
        // The time left over is spread over the rests (whole seconds); only the remainder goes to the cool-down.
        if (repeats > 1) rest = ((middle - repeats * work) / (repeats - 1)) / 5 * 5
        val used = repeats * work + (repeats - 1) * rest
        val cooldown = cool + (middle - used)

        // Distance and calories, phase by phase.
        val parts = listOf(
            Triple(warm, easyWalk, WorkoutType.WALK),
            Triple(repeats * work, shape.workPace, shape.type),
            Triple((repeats - 1) * rest, shape.restPace, WorkoutType.WALK),
            Triple(cooldown, easyWalk, WorkoutType.WALK)
        )
        var dist = 0.0
        var kcal = Metrics.restingKcal(profile, (minutes * 60_000).toLong())
        for ((sec, pace, type) in parts) {
            if (sec <= 0 || pace <= 0) continue
            val speed = 1000.0 / pace
            dist += speed * sec
            kcal += Metrics.activeKcal(type, speed, 0.0, sec.toDouble(), profile.weightKg)
        }

        val zoneLow = (maxHr * (0.4 + shape.zone.first * 0.1)).roundToInt()
        val zoneHigh = (maxHr * (0.5 + shape.zone.last * 0.1)).roundToInt()

        when (goal) {
            WizardGoal.MARATHON -> notes += t("הכנה למרתון לוקחת 16 שבועות ויותר, עם 4 אימונים בשבוע. אימון ארוך אחד בשבוע הוא הבסיס.",
                "Marathon training takes 16 weeks or more, with 4 workouts a week. One long workout a week is the core.")
            WizardGoal.HALF -> notes += t("לחצי מרתון כדאי 10–12 שבועות הכנה. אימון ארוך אחד בשבוע מאריך את הסיבולת.",
                "A half marathon needs 10–12 weeks of training. One long workout a week builds endurance.")
            WizardGoal.BURN -> notes += t("שריפת שומן טובה ביותר באזור דופק 2–3: אפשר לדבר, אבל במאמץ.",
                "Fat burning works best in heart rate zone 2–3: you can talk, but with effort.")
            WizardGoal.RECOVERY -> notes += t("הקצב קל בכוונה: המטרה לתת לגוף להתאושש.",
                "The pace is easy on purpose: the goal is to let your body recover.")
            else -> {}
        }
        if ((goal == WizardGoal.HALF || goal == WizardGoal.MARATHON) && minutes < 60) {
            notes += t("לאימון סיבולת אמיתי בחר 60 דקות או יותר.", "For a real endurance workout, choose 60 minutes or more.")
        }
        if (heavy && shape.type == WorkoutType.RUN) notes += t("הריצות קצרות כדי לשמור על הברכיים. אפשר להאריך בהדרגה.",
            "The runs are short to protect your knees. You can lengthen them gradually.")
        if (older) notes += t("בגיל ${profile.age} חשוב חימום מלא ולהישאר בטווח הדופק.",
            "At age ${profile.age}, a full warm-up and staying in your heart rate range matter.")
        if (!level.runner && shape.type == WorkoutType.RUN) notes += t("אין עדיין ריצות בהיסטוריה, לכן הקצב מוערך מההליכות שלך.",
            "No runs in your history yet, so the pace is estimated from your walks.")

        return WizardWorkout(
            goal, shape.type, work, rest, repeats, warm, cooldown, shape.workName,
            if (rest == 0) "" else shape.restName, shape.workPace, shape.restPace, easyWalk,
            zoneLow..zoneHigh, dist, kcal, notes
        )
    }
}

/**
 * A program of [weeks] weeks with [perWeek] workouts a week, made by the wizard. The workouts are
 * built again when they start, from the current history: the program follows the user's progress.
 */
data class WizardProgram(val goal: WizardGoal, val minutes: Int, val weeks: Int, val perWeek: Int, val startEpochDay: Long) {
    fun encode() = listOf(goal.name, minutes, weeks, perWeek, startEpochDay).joinToString("|")

    /** Session ids in order: "1-1", "1-2", ... */
    val ids: List<String> get() = (1..weeks).flatMap { w -> (1..perWeek).map { d -> "$w-$d" } }

    fun next(done: Set<String>): String? = ids.firstOrNull { it !in done }

    val title: String get() = t("${goal.label} · $weeks שבועות", "${goal.label} · $weeks weeks")

    companion object {
        val WEEKS = listOf(4, 8, 12)
        val PER_WEEK = listOf(2, 3, 4)

        fun decode(s: String?): WizardProgram? {
            val p = s?.split("|") ?: return null
            if (p.size != 5) return null
            return runCatching { WizardProgram(WizardGoal.valueOf(p[0]), p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toLong()) }.getOrNull()
        }

        private val RACES = setOf(WizardGoal.K5, WizardGoal.K10, WizardGoal.HALF, WizardGoal.MARATHON)

        /** How hard week [week] is: up from 0.75 to 1.25, an easier week every 4th week, a taper before a race. */
        fun weekFactor(week: Int, weeks: Int, goal: WizardGoal): Double {
            var f = 0.75 + 0.5 * (week - 1) / (weeks - 1).coerceAtLeast(1)
            if (week % 4 == 0 && week < weeks) f *= 0.85
            if (goal in RACES && week == weeks && weeks >= 4) f *= 0.75
            return f
        }
    }

    /** The workout of session [id] ("2-3"), built for today's level. */
    fun session(id: String, level: WorkoutWizard.Level, profile: UserProfile): WizardWorkout {
        val (w, d) = id.split("-").map { it.toInt() }
        var f = weekFactor(w, weeks, goal)
        var mins = minutes
        var g = goal
        var kind = ""
        when {
            // One easy workout in the middle of the week (with 3-4 workouts a week).
            perWeek >= 3 && d == 2 -> { f *= 0.7; kind = t(" · אימון קל", " · easy workout"); if (g == WizardGoal.SPEED) g = WizardGoal.BURN }
            // The last workout of the week is the long one, for a race.
            goal in RACES && perWeek >= 3 && d == perWeek -> {
                mins = (minutes + 15 + (w - 1) * 5).coerceAtMost(150); f *= 0.9; kind = t(" · אימון ארוך", " · long workout")
            }
        }
        if (w % 4 == 0 && w < weeks) kind += t(" · שבוע קל", " · easy week")
        if (goal in RACES && w == weeks && weeks >= 4) kind += t(" · לפני המרוץ", " · race week")
        // Whole 5 minutes, so the rounds fit nicely.
        mins = (mins / 5) * 5
        return WorkoutWizard.build(mins, g, level, profile, f).copy(programId = id, sessionTitle = t("שבוע $w$kind", "Week $w$kind"))
    }
}
