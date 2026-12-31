package com.example.walkrun

import com.example.walkrun.tracking.Halfway
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HalfwayTest {
    @Test
    fun onceInTheMiddle() {
        val h = Halfway()
        val said = (0..5000 step 10).filter { h.passed(it.toDouble(), 5000.0, Halfway.LEAST_M) }
        assertEquals(listOf(2500), said)
    }

    @Test
    fun aShortGoalHasNoMessage() {
        val h = Halfway()
        assertTrue((0..400).none { h.passed(it.toDouble(), 400.0, Halfway.LEAST_M) })
        assertFalse(h.passed(100.0, 0.0))
    }

    @Test
    fun aNewWayThatIsMuchShorter() {
        val h = Halfway()
        assertFalse(h.passed(0.3, 1.0))
        // From 30% to 90% at once: "halfway" is not true any more, also later.
        assertFalse(h.passed(0.9, 1.0))
        assertFalse(h.passed(0.6, 1.0))
        // A small jump is fine.
        assertTrue(Halfway().passed(0.55, 1.0))
    }

    @Test
    fun whatIsLeft() {
        assertEquals("עברת את מחצית הדרך. נשארו עוד 2.5 קילומטר.", Halfway.distance(2497.0))
        assertEquals("עברת את מחצית הדרך. נשארו עוד 600 מטר.", Halfway.distance(598.0))
        assertEquals("עברת את מחצית הדרך. נשארו עוד 1.0 קילומטר.", Halfway.distance(998.0))
        // No odd seconds.
        assertEquals("עברה מחצית הזמן. נשארו עוד 20 דקות.", Halfway.time(19 * 60_000L + 59_200))
        assertEquals("עברה מחצית הזמן. נשארו עוד 22 דקות ו-30 שניות.", Halfway.time(22 * 60_000L + 29_400))
        assertEquals("עברת את מחצית האימון. נשארו עוד 13 דקות, כולל 3 סבבים.", Halfway.rounds(13 * 60_000L, 3))
        assertEquals("עברת את מחצית האימון. נשארו עוד 13 דקות, כולל סבב אחד.", Halfway.rounds(13 * 60_000L, 1))
        assertEquals("עברת את מחצית האימון. נשארו עוד 20 דקות.", Halfway.rounds(20 * 60_000L, 0))
        assertEquals("עברת את מחצית המסלול. נשארו עוד 1.2 קילומטר.", Halfway.route(1210.0))
        assertEquals("עברת את מחצית המסלול.", Halfway.route(null))
    }
}
