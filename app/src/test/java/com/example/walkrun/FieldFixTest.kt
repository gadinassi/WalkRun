package com.example.walkrun

import com.example.walkrun.TestData.point
import com.example.walkrun.TestData.workout
import com.example.walkrun.data.StatsRecalc
import com.example.walkrun.data.TrendCalculator
import com.example.walkrun.tracking.SpeedWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

/** Problems found in the outdoor walk of 28.11.2026 (workout 11). */
class FieldFixTest {

    @Test
    fun aSingleGpsJumpDoesNotBecomeMaxSpeed() {
        // Walking 1.5 m/s, one point every 2 s, with one 16 m jump (8 m/s between two points).
        val w = SpeedWindow(20_000)
        var d = 0.0
        for (i in 1..60) {
            d += if (i == 30) 16.0 else 3.0
            w.add(i * 2_000L, d)
        }
        assertTrue("max ${w.max}", w.max < 2.2)
        assertTrue(w.max > 1.4)
    }

    @Test
    fun speedIsNotMeasuredAcrossAPause() {
        // Segment 0: 1 m/s. Segment 1 starts after a pause, active time continues; no jump across it.
        val pts = (0..20).map { Triple(it * 2_000L, it * 2.0, 0) } +
            (21..40).map { Triple(it * 2_000L, 40.0 + 500.0 + (it - 21) * 2.0, 1) }
        assertEquals(1.0, SpeedWindow.of(pts), 0.05)
    }

    @Test
    fun barometerNoiseIsNotClimb() {
        // Flat walk: altitude wobbles ±1.4 m around 50 m, 1000 points.
        val pts = (0 until 1000).map { i -> point(32.0, 34.8, i * 3.0, i * 2_000L, alt = 50.0 + 1.4 * sin(i * 0.7)) }
        val w = StatsRecalc.apply(workout(), pts)
        assertEquals(0.0, w.elevationGainM, 0.001)
    }

    @Test
    fun aRealHillIsStillCounted() {
        // 20 m up, then 20 m down.
        val alts = (0..100).map { 40.0 + it * 0.2 } + (99 downTo 0).map { 40.0 + it * 0.2 }
        val pts = alts.mapIndexed { i, a -> point(32.0, 34.8, i * 3.0, i * 2_000L, alt = a) }
        assertEquals(20.0, StatsRecalc.apply(workout(), pts).elevationGainM, 3.0)
    }

    @Test
    fun partlyWalkedRouteIsNotShownAsFasterRouteTime() {
        val prev = workout(id = 9, distanceM = 5880.0, durationMs = 3_077_000, routeId = 9, calories = 483.0)
        val cur = workout(id = 11, distanceM = 3870.0, durationMs = 1_882_000, routeId = 9, calories = 293.0)
        val text = TrendCalculator.compare(cur, prev).second
        assertTrue(text, text.contains("המסלול לא הושלם: 3.87 מתוך 5.88"))
        assertFalse(text, text.contains("זמן המסלול"))
        assertFalse(text, text.contains("קלוריות"))
    }

    @Test
    fun fullRouteStillComparesTime() {
        val prev = workout(id = 9, distanceM = 5880.0, durationMs = 3_077_000, routeId = 9)
        val cur = workout(id = 11, distanceM = 5800.0, durationMs = 2_900_000, routeId = 9)
        val text = TrendCalculator.compare(cur, prev).second
        assertTrue(text, text.contains("זמן המסלול: -177 שניות"))
        assertTrue(text, text.contains("קלוריות"))
    }
}
