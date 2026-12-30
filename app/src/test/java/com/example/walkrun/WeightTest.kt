package com.example.walkrun

import com.example.walkrun.data.AiGoal
import com.example.walkrun.data.AiWishes
import com.example.walkrun.data.Bmi
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.WeightEntity
import com.example.walkrun.data.WeightLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WeightTest {
    private fun w(date: String, kg: Double, hour: Int = 8, source: String? = null, hidden: Boolean = false) = LocalDate.parse(date).toEpochDay().let {
        WeightEntity(it, kg, source, it * 86_400_000L + hour * 3_600_000L, 0, hidden)
    }

    @Test
    fun bmiAndItsRanges() {
        assertEquals(26.9, Bmi.of(77.8, 170), 0.0)
        assertEquals(Bmi.Category.OVER, Bmi.category(26.9))
        assertEquals(listOf(Bmi.Category.UNDER, Bmi.Category.HEALTHY, Bmi.Category.HEALTHY, Bmi.Category.OVER, Bmi.Category.OVER, Bmi.Category.OBESE),
            listOf(18.4, 18.5, 24.9, 25.0, 29.9, 30.0).map { Bmi.category(it) })
        // 72.1 kg is 24.95: shown as 25.0, so it is not called healthy.
        assertEquals(24.9, Bmi.of(71.9, 170), 0.0)
        assertEquals(Bmi.Category.OVER, Bmi.category(Bmi.of(72.2, 170)))
        // Both ends of the range are healthy, for every height.
        for (h in 100..230) {
            val r = Bmi.healthyRange(h)
            assertEquals("$h", Bmi.Category.HEALTHY, Bmi.category(Bmi.of(r.start, h)))
            assertEquals("$h", Bmi.Category.HEALTHY, Bmi.category(Bmi.of(r.endInclusive, h)))
        }
        assertEquals(53.5, Bmi.healthyRange(170).start, 0.0)
        assertEquals(71.9, Bmi.healthyRange(170).endInclusive, 0.0)
    }

    @Test
    fun theChangeOfTheLastMonth() {
        val log = listOf(w("2026-10-01", 82.0), w("2026-11-25", 80.1), w("2026-12-10", 79.0), w("2026-12-29", 77.8))
        assertEquals(WeightLog.Change(-2.3, LocalDate.parse("2026-11-25")), WeightLog.change(log))
        assertEquals(WeightLog.Change(-4.2, LocalDate.parse("2026-10-01")), WeightLog.change(log, 90))
        // A new log: since the first weighing.
        assertEquals(WeightLog.Change(-1.2, LocalDate.parse("2026-12-10")), WeightLog.change(log.takeLast(2)))
        assertNull(WeightLog.change(log.take(1)))
        assertNull(WeightLog.change(emptyList()))
        assertEquals("+0.4", WeightLog.signed(0.4))
        assertEquals("\u22121.2", WeightLog.signed(-1.2))
        assertEquals("0", WeightLog.signed(0.0))
    }

    @Test
    fun weighingsFromHealthConnect() {
        val saved = listOf(w("2026-12-01", 80.0), w("2026-12-02", 79.8, hour = 20), w("2026-12-03", 79.0, hidden = true))
        val found = listOf(
            w("2026-12-01", 80.3, 7, "Scale"), // Before the one typed by hand on that day.
            w("2026-12-02", 79.5, 21, "Scale"), // After it.
            w("2026-12-03", 79.0, 9, "Scale"), // Deleted by the user.
            w("2026-12-04", 78.9, 7, "Scale"), w("2026-12-04", 78.7, 22, "Scale"), // Two on one day: the last one.
            w("2026-12-05", 900.0, 7, "Scale")
        )
        assertEquals(listOf(79.5, 78.7), WeightLog.fresh(found, saved).map { it.kg })
        // The same reading again changes nothing.
        assertTrue(WeightLog.fresh(found, saved + WeightLog.fresh(found, saved)).isEmpty())
    }

    @Test
    fun weightLossIsNotOfferedToEveryone() {
        val adult = UserProfile(heightCm = 170, weightKg = 77.8, birthDate = LocalDate.now().minusYears(51))
        val all = AiWishes(goals = setOf(AiGoal.WEIGHT, AiGoal.K5))
        assertEquals(all, all.suiting(adult))
        assertEquals(setOf(AiGoal.K5), all.suiting(adult.copy(weightKg = 50.0)).goals)
        assertEquals(setOf(AiGoal.K5), all.suiting(adult.copy(birthDate = LocalDate.now().minusYears(15))).goals)
        assertFalse(AiGoal.WEIGHT in AiWishes.offered(adult.copy(weightKg = 53.0)))
        assertTrue(AiGoal.WEIGHT in AiWishes.offered(adult))
    }
}
