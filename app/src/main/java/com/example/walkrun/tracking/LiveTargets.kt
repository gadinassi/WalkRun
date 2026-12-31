package com.example.walkrun.tracking

import com.example.walkrun.data.AiDay
import com.example.walkrun.util.Format
import com.example.walkrun.util.t
import kotlin.math.roundToInt

/**
 * What a workout of the AI plan is measured against while it runs: the pace and the heart rate, as they are right now.
 * In a workout with rounds the pace changes with the phase.
 */
data class LiveTargets(
    /** Faster than this (seconds per km) is too fast. Null = no limit. */
    val fastSec: Int? = null,
    /** Slower than this is too slow. Null = no limit. */
    val slowSec: Int? = null,
    val pulseMin: Int? = null,
    val pulseMax: Int? = null
) {
    val hasPace: Boolean get() = fastSec != null || slowSec != null
    val hasPulse: Boolean get() = pulseMin != null || pulseMax != null

    /** 1 = too fast, -1 = too slow, 0 = as planned. */
    fun paceSide(secPerKm: Double): Int = when {
        fastSec != null && secPerKm < fastSec -> 1
        slowSec != null && secPerKm > slowSec -> -1
        else -> 0
    }

    /** 1 = too high, -1 = too low, 0 = as planned. */
    fun pulseSide(bpm: Int): Int = when {
        pulseMax != null && bpm > pulseMax -> 1
        pulseMin != null && bpm < pulseMin -> -1
        else -> 0
    }

    companion object {
        /** A single target pace is a range around it. GPS cannot tell less than this from the target. */
        private const val AROUND = 0.07

        /** [phase]: where the rounds are now. Null = a workout without rounds. */
        fun of(day: AiDay, phase: Intervals.Phase?): LiveTargets {
            val pace = day.paceSec
            val slow = day.slowSec
            if (phase == null) return LiveTargets(
                fastSec = if (slow != null) pace else pace?.let { faster(it) },
                slowSec = slow ?: pace?.let { slower(it) },
                pulseMin = day.pulse?.min, pulseMax = day.pulse?.max
            )
            // After the rounds there is nothing left to follow. Between them the heart rate goes up and down, so it only has a top.
            if (phase.remainingMs == null) return LiveTargets()
            return if (phase.work) LiveTargets(pace?.let { faster(it) }, pace?.let { slower(it) }, pulseMax = day.pulse?.max)
            // The easy part can be as slow as the user likes.
            else LiveTargets(fastSec = slow?.let { faster(it) }, pulseMax = day.pulse?.max)
        }

        private fun faster(sec: Int) = (sec * (1 - AROUND)).roundToInt()
        private fun slower(sec: Int) = (sec * (1 + AROUND)).roundToInt()
    }
}

/**
 * Decides when to speak about something that is out of its range: only after it stayed there for [holdMs], and once more
 * when it is back. Between two times there is at least [gapMs], and each time it is longer, up to 4 times [gapMs].
 */
class Nudge(private val holdMs: Long, private val gapMs: Long) {
    enum class Say { NOTHING, OUT, BACK }

    private var out = false
    private var since = 0L
    private var spokeAt = 0L
    /** Times it was said without a return to the range. */
    private var times = 0

    fun check(out: Boolean, now: Long): Say {
        if (out != this.out) {
            this.out = out
            since = now
        }
        if (now - since < holdMs) return Say.NOTHING
        if (!out) {
            if (times == 0) return Say.NOTHING
            times = 0
            return Say.BACK
        }
        if (times > 0 && now - spokeAt < gapMs * minOf(4, 1 shl (times - 1))) return Say.NOTHING
        spokeAt = now
        times++
        return Say.OUT
    }

    /** The target changed (another phase): what was said before does not count. */
    fun restart() {
        out = false
        times = 0
    }
}

/** What the voice says about the pace and the heart rate while a workout of the plan runs. One thing at a time, and never two opposite ones. */
class LiveGuide {
    private val hard = Nudge(10_000, 60_000)
    private val slow = Nudge(10_000, 60_000)
    private val low = Nudge(60_000, 180_000)
    private var pulseOnly = false

    /** [pace]: seconds per km, null = not known now. [pulse]: null = no sensor. Returns the sentence to say, or null. */
    fun check(target: LiveTargets, pace: Double?, pulse: Int?, now: Long): String? {
        val paceSide = if (pace != null && target.hasPace) target.paceSide(pace) else 0
        val pulseSide = if (pulse != null) target.pulseSide(pulse) else 0
        val tooHard = paceSide > 0 || pulseSide > 0
        // With a high heart rate, "speed up" is wrong even when the pace is slow.
        val tooSlow = paceSide < 0 && pulseSide <= 0
        val hardSay = hard.check(tooHard, now)
        val slowSay = slow.check(tooSlow, now)
        // The pace of the plan comes first: a low heart rate is mentioned only when the plan has no pace.
        val lowSay = low.check(pulseSide < 0 && !target.hasPace, now)
        val spoken = pace?.let { Format.paceSpeech(it) }
        return when {
            hardSay == Nudge.Say.OUT -> {
                pulseOnly = paceSide <= 0
                when {
                    pulseOnly -> t("הדופק $pulse, גבוה מהתוכנית. כדאי להאט.", "Heart rate $pulse, higher than planned. Slow down.")
                    pulseSide > 0 -> t("מהר מהתוכנית, $spoken לקילומטר, והדופק $pulse, גבוה. כדאי להאט.", "Faster than planned, $spoken per kilometer, and the heart rate is $pulse, too high. Slow down.")
                    else -> t("מהר מהתוכנית, $spoken לקילומטר. כדאי להאט.", "Faster than planned, $spoken per kilometer. Slow down.")
                }
            }
            slowSay == Nudge.Say.OUT -> t("לאט מהתוכנית, $spoken לקילומטר. אפשר להגביר.", "Slower than planned, $spoken per kilometer. Speed up.")
            lowSay == Nudge.Say.OUT -> t("הדופק $pulse, נמוך מהתוכנית. אפשר להגביר קצת.", "Heart rate $pulse, lower than planned. You can go a bit faster.")
            tooHard || tooSlow -> null
            hardSay == Nudge.Say.BACK && pulseOnly -> t("הדופק חזר לטווח.", "Heart rate is back in range.")
            hardSay == Nudge.Say.BACK || slowSay == Nudge.Say.BACK -> t("הקצב טוב, ממשיכים ככה.", "Good pace, keep it up.")
            else -> null
        }
    }

    fun restart() {
        hard.restart()
        slow.restart()
        low.restart()
    }
}
