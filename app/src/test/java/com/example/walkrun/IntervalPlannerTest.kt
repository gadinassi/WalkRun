package com.example.walkrun

import com.example.walkrun.tracking.IntervalPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntervalPlannerTest {

    @Test
    fun fortyMinutesWith45SecondRuns() {
        val p = IntervalPlanner.plan(totalSec = 40 * 60, workSec = 45)!!
        assertEquals(17, p.repeats)
        assertEquals(64, p.restSec)            // About 1.5 x 45 s.
        assertEquals(300, p.warmupSec)
        assertEquals(311, p.cooldownSec)       // The 11 leftover seconds.
        assertEquals(40 * 60, p.totalSec)      // Exactly the time asked for.
    }

    @Test
    fun alwaysFillsTheTimeExactly() {
        for (total in listOf(15, 20, 30, 40, 45, 60, 90)) {
            for (work in listOf(15, 30, 45, 60, 90, 120, 180, 300)) {
                val p = IntervalPlanner.plan(total * 60, work) ?: continue
                assertEquals("total $total work $work", total * 60, p.totalSec)
                assertTrue(p.repeats >= 2)
                assertTrue("rest ${p.restSec} for $work", p.restSec >= 15)
                assertTrue(p.cooldownSec - 300 < p.repeats) // Leftover is only a few seconds.
            }
        }
    }

    @Test
    fun restFollowsTheWorkLength() {
        val short = IntervalPlanner.plan(30 * 60, 20)!!
        val long = IntervalPlanner.plan(30 * 60, 240)!!
        assertTrue(short.restSec.toDouble() / short.workSec > 1.5)
        assertTrue(long.restSec.toDouble() / long.workSec < 1.0)
    }

    @Test
    fun tooShortGivesNull() {
        assertNull(IntervalPlanner.plan(12 * 60, 300)) // 2 minutes left after warm-up and cool-down.
        assertNull(IntervalPlanner.plan(40 * 60, 0))
    }

    @Test
    fun phasesIncludeWarmupAndCooldown() {
        val iv = IntervalPlanner.plan(40 * 60, 45)!!.intervals()
        assertTrue(iv.at(10_000).warmup)
        val firstRun = iv.at(300_000)
        assertTrue(firstRun.work)
        assertEquals(1, firstRun.round)
        assertEquals(false, iv.at(345_000).work) // First rest.
        val cool = iv.at(iv.totalMs + 1_000)
        assertTrue(cool.cooldown)
        assertEquals(310_000L, cool.remainingMs)
        assertNull(iv.at(40 * 60_000L).remainingMs)
    }
}
