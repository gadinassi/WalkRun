package com.example.walkrun.tracking

import com.example.walkrun.util.t

/**
 * Interval program on active time (pauses do not count): an optional [warmupMs] walk, then
 * [repeats] rounds of [workMs] effort and [restMs] rest (no rest after the last round), then an
 * optional [cooldownMs] walk.
 */
class Intervals(
    val workMs: Long,
    val restMs: Long,
    val repeats: Int,
    val warmupMs: Long = 0,
    val cooldownMs: Long = 0,
    /** Spoken and shown names of the work and the rest ("ריצה" / "הליכה" unless the wizard chose others). */
    val workName: String = t("ריצה", "Run"),
    val restName: String = t("הליכה", "Walk")
) {

    /**
     * [index]: 0, 1, 2... in order (warm-up when there is one, then work, rest, work...).
     * [round]: 1-based, 0 during the warm-up. Null [remainingMs] = program done.
     */
    data class Phase(
        val index: Int, val round: Int, val work: Boolean, val remainingMs: Long?,
        val warmup: Boolean = false, val cooldown: Boolean = false
    )

    /** Every interval workout starts with at least [MIN_WARMUP_MS] of walking (the user's rule). */
    fun withMinWarmup(): Intervals =
        if (warmupMs >= MIN_WARMUP_MS) this else Intervals(workMs, restMs, repeats, MIN_WARMUP_MS, cooldownMs, workName, restName)

    companion object {
        const val MIN_WARMUP_SEC = 300
        const val MIN_WARMUP_MS = MIN_WARMUP_SEC * 1000L
    }

    /** End of the last round (the cool-down is not included). */
    val totalMs: Long get() = warmupMs + repeats * workMs + (repeats - 1) * restMs

    /** End of the whole program, cool-down included. */
    val endMs: Long get() = totalMs + cooldownMs

    /**
     * When [p] is the walk right after a run (rest or cool-down), how long ago it started on the
     * program clock. Null for any other phase. Used to keep the run going while the user still runs:
     * the walk then starts when the running stops, not when the run time ends.
     */
    fun walkAfterRunStartedAgo(p: Phase): Long? {
        val left = p.remainingMs ?: return null
        if (p.work || p.warmup) return null
        val length = if (p.cooldown) cooldownMs else restMs
        return length - left
    }

    fun at(elapsedMs: Long): Phase {
        val shift = if (warmupMs > 0) 1 else 0
        if (elapsedMs < warmupMs) return Phase(0, 0, false, warmupMs - elapsedMs, warmup = true)
        if (elapsedMs >= totalMs) {
            return if (elapsedMs < endMs) Phase(2 * repeats - 1 + shift, repeats, false, endMs - elapsedMs, cooldown = true)
            else Phase(2 * repeats + shift, repeats, false, null)
        }
        val e = elapsedMs - warmupMs
        val cycle = workMs + restMs
        val k = (e / cycle).toInt()
        val within = e % cycle
        return if (within < workMs) Phase(2 * k + shift, k + 1, true, workMs - within)
        else Phase(2 * k + 1 + shift, k + 1, false, cycle - within)
    }
}

/**
 * Builds an interval workout from its total time: [warmupSec] and [cooldownSec] walks, and in
 * between as many rounds of [workSec] as fit with a suitable rest. Example: 40 minutes, 5 + 5
 * minutes warm-up and cool-down, 45 s runs -> 17 rounds with 1:04 walking between them.
 */
object IntervalPlanner {
    data class Plan(val repeats: Int, val workSec: Int, val restSec: Int, val warmupSec: Int, val cooldownSec: Int) {
        val totalSec: Int get() = warmupSec + repeats * workSec + (repeats - 1) * restSec + cooldownSec
        fun intervals() = Intervals(workSec * 1000L, restSec * 1000L, repeats, warmupSec * 1000L, cooldownSec * 1000L)
    }

    /**
     * Rest per second of work. Short hard efforts need more rest than long, easier ones:
     * up to 30 s -> 2:1, up to 90 s -> 1.5:1, up to 3 min -> 1:1, longer -> 1:2.
     */
    fun restRatio(workSec: Int): Double = when {
        workSec <= 30 -> 2.0
        workSec <= 90 -> 1.5
        workSec <= 180 -> 1.0
        else -> 0.5
    }

    /** Null when the work time does not fit even twice in the time left after warm-up and cool-down. */
    fun plan(totalSec: Int, workSec: Int, warmupSec: Int = 300, cooldownSec: Int = 300): Plan? {
        if (workSec <= 0) return null
        val warmupSec = warmupSec.coerceAtLeast(Intervals.MIN_WARMUP_SEC)
        val middle = totalSec - warmupSec - cooldownSec
        val minRest = maxOf(MIN_REST_SEC, (workSec * restRatio(workSec) / 2).toInt())
        if (middle < 2 * workSec + minRest) return null
        val target = workSec * restRatio(workSec)
        // Rounds closest to the target rest, then the rest that fills the time exactly.
        var n = Math.round((middle + target) / (workSec + target)).toInt().coerceAtLeast(2)
        while (n > 2 && (middle - n * workSec) / (n - 1) < minRest) n--
        val rest = (middle - n * workSec) / (n - 1)
        // Whole seconds: the few seconds left over go to the cool-down.
        val left = middle - n * workSec - (n - 1) * rest
        return Plan(n, workSec, rest, warmupSec, cooldownSec + left)
    }

    private const val MIN_REST_SEC = 15
}
