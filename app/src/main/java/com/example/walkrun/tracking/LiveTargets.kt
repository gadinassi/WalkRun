package com.example.walkrun.tracking

import com.example.walkrun.data.AiDay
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
 * Decides when to speak about something that is out of its range: only after it stayed there for [holdMs], at most once
 * in [gapMs], and once more when it is back.
 */
class Nudge(private val holdMs: Long, private val gapMs: Long) {
    enum class Say { NOTHING, OUT, BACK }

    private var side = 0
    private var since = 0L
    private var spokeAt: Long? = null
    private var waiting = false

    /** [side]: 0 = in the range, any other number = out of it, on that side. */
    fun check(side: Int, now: Long): Say {
        if (side != this.side) {
            this.side = side
            since = now
        }
        if (now - since < holdMs) return Say.NOTHING
        if (side == 0) {
            if (!waiting) return Say.NOTHING
            waiting = false
            return Say.BACK
        }
        if (spokeAt?.let { now - it < gapMs } == true) return Say.NOTHING
        spokeAt = now
        waiting = true
        return Say.OUT
    }

    /** The target changed (another phase): what was said before does not count. */
    fun restart() {
        side = 0
        waiting = false
    }
}
