package com.example.walkrun

import com.example.walkrun.TestData.workout
import com.example.walkrun.data.Training
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadPredictTest {
    private val day = 24L * 3600_000
    private val now = 1_800_000_000_000L

    @Test
    fun loadFromHeartRateAndFromSpeed() {
        // 30 min at 65% of max (zone 2) = 60.
        val w = workout(durationMs = 1_800_000).copy(avgHr = 117)
        val l = Training.load(w, 180)
        assertTrue(l.fromHr)
        assertEquals(60.0, l.value, 0.5)
        // No heart rate: 5 km in 30 min walk = 10 km/h -> capped at 75% -> intensity 3.
        val e = Training.load(workout(), 180)
        assertTrue(!e.fromHr)
        assertEquals(90.0, e.value, 0.5)
    }

    @Test
    fun adviceFollowsTheRatio() {
        // 4 weeks of 3 easy workouts a week, then a heavy week.
        val easy = (8..28).filter { it % 2 == 0 }.map { workout(startTime = now - it * day, durationMs = 1_800_000).copy(avgHr = 110) }
        val heavy = (1..6).map { workout(startTime = now - it * day, durationMs = 5_400_000).copy(avgHr = 150) }
        val st = Training.status(easy + heavy, 180, now)
        assertNotNull(st.ratio)
        assertTrue(st.ratio!! > 1.5)
        assertTrue(st.advice.startsWith("עומס חריג"))
        // Too little history: no ratio.
        assertNull(Training.status(heavy.take(1), 180, now).ratio)
    }

    @Test
    fun riegelPrediction() {
        // 5 km in 25:00 -> 10 km in about 52:07.
        assertEquals(3_127_000.0, Training.riegel(1_500_000, 5000.0, 10000.0).toDouble(), 2000.0)
        val w = workout(type = "RUN", distanceM = 5000.0, durationMs = 1_500_000, startTime = now - 10 * day)
        assertEquals(1_500_000L, Training.predict(listOf(w), 5000.0, now = now))
        // An old workout is not used.
        assertNull(Training.predict(listOf(w.copy(startTime = now - 200 * day)), 5000.0, now = now))
        // A 1 km effort is too short for a half marathon.
        assertNull(Training.predict(listOf(workout(distanceM = 1000.0, durationMs = 300_000, startTime = now)), 21097.5, now = now))
    }

    @Test
    fun cadenceOnlyFromTheSensor() {
        assertEquals(200, Training.cadence(workout(durationMs = 1_800_000)))
        assertNull(Training.cadence(workout().copy(stepsEstimated = true)))
    }
}
