package com.example.walkrun

import com.example.walkrun.TestData.point
import com.example.walkrun.data.HrMerge
import com.example.walkrun.tracking.IntervalPlanner
import com.example.walkrun.tracking.Intervals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHrAndWarmupTest {
    private val t0 = 1_700_000_000_000

    /** 10 minutes of points every 2 s. */
    private val points = (0..300).map { point(32.0, 34.8, it * 3.0, it * 2_000L) }

    @Test
    fun sparseWatchSamplesAreInterpolated() {
        // A Garmin outside an activity: one value every 2 minutes, 100 -> 140.
        val samples = (0..5).map { t0 + it * 120_000L to 100 + it * 8 }
        val r = HrMerge.apply(points, samples)!!
        assertTrue(r.points.all { it.heartRate != null })
        assertEquals(104, r.points.first { it.elapsedMs == 60_000L }.heartRate) // Half-way 100 -> 108.
        assertEquals(140, r.max)
        assertEquals(120.0, r.avg.toDouble(), 1.0)
    }

    @Test
    fun strapValuesAreKept() {
        val withStrap = points.map { it.copy(heartRate = 150) }
        val r = HrMerge.apply(withStrap, listOf(t0 to 90, t0 + 300_000 to 90))!!
        assertTrue(r.points.all { it.heartRate == 150 })
    }

    @Test
    fun noSampleNearTheWorkoutGivesNull() {
        assertNull(HrMerge.apply(points, listOf(t0 - 3_600_000 to 100)))
        assertNull(HrMerge.apply(points, emptyList()))
    }

    @Test
    fun fixedRoundsGetFiveMinutesWarmup() {
        val iv = Intervals(30_000, 180_000, 8).withMinWarmup()
        assertTrue(iv.at(0).warmup)
        assertTrue(iv.at(299_000).warmup)
        assertTrue(iv.at(300_000).work)
    }

    @Test
    fun timeModeWarmupIsAtLeastFiveMinutes() {
        val p = IntervalPlanner.plan(30 * 60, 45, warmupSec = 60)!!
        assertEquals(300, p.warmupSec)
        assertEquals(30 * 60, p.totalSec)
    }
}
