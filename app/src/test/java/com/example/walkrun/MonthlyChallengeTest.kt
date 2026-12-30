package com.example.walkrun

import com.example.walkrun.data.FitnessAge
import com.example.walkrun.data.MonthlyChallenge.Kind
import com.example.walkrun.data.MonthlyChallenges
import com.example.walkrun.data.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class MonthlyChallengeTest {
    private val zone = ZoneOffset.UTC
    private fun at(date: String, hour: Int = 8) = LocalDate.parse(date).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private var ids = 0L
    private fun w(date: String, km: Double, min: Int = 45, hour: Int = 8) =
        TestData.workout(id = ++ids, distanceM = km * 1000, durationMs = min * 60_000L, startTime = at(date, hour))
    private val jan = YearMonth.of(2027, 1)

    @Test
    fun theGoalIsALittleAboveTheUsualMonth() {
        // October 40, November 50, December 60: 50 on average, 55 with 10% more.
        val all = listOf(w("2026-10-05", 40.0), w("2026-11-05", 50.0), w("2026-12-05", 60.0))
        val c = MonthlyChallenges.of(jan, all, zone)
        assertEquals(Kind.DISTANCE, c.kind)
        assertEquals(55.0, c.target, 0.0)
        assertEquals("55 ק\"מ בחודש", c.goal)
        assertEquals("אתגר ינואר", c.name)
        // Workouts of the month itself do not move the goal.
        assertEquals(c, MonthlyChallenges.of(jan, all + w("2027-01-04", 90.0), zone))
    }

    @Test
    fun newUsersGetAnEasyGoalAndEmptyMonthsBeforeTheFirstWorkoutDoNotCount() {
        assertEquals(10.0, MonthlyChallenges.of(jan, emptyList(), zone).target, 0.0)
        // Only December: 30 km and 10% more, not a third of it.
        assertEquals(35.0, MonthlyChallenges.of(jan, listOf(w("2026-12-05", 32.0)), zone).target, 0.0)
        // A month off in the middle does lower the goal: 60, 0, 60.
        assertEquals(45.0, MonthlyChallenges.of(jan, listOf(w("2026-10-05", 60.0), w("2026-12-05", 60.0)), zone).target, 0.0)
    }

    @Test
    fun theKindChangesEveryMonth() {
        val kinds = (0L..4L).map { MonthlyChallenges.of(jan.plusMonths(it), emptyList(), zone).kind }
        assertEquals(listOf(Kind.DISTANCE, Kind.DAYS, Kind.HOURS, Kind.LONGEST, Kind.DISTANCE), kinds)
        // 30 days in January still leave rest days in February.
        val daily = (1..31).map { w("2027-01-%02d".format(it), 3.0) }
        assertEquals(26.0, MonthlyChallenges.of(jan.plusMonths(1), daily, zone).target, 0.0)
        // Two workouts on one day are one day.
        val feb = MonthlyChallenges.of(jan.plusMonths(1), emptyList(), zone)
        assertEquals(1.0, feb.value(listOf(w("2027-02-03", 3.0), w("2027-02-03", 3.0, hour = 18)), zone), 0.0)
        // Four hours in January and February each: 4.5 hours in March.
        val hours = listOf(w("2027-01-03", 20.0, 240), w("2027-02-03", 20.0, 240))
        assertEquals(4.5, MonthlyChallenges.of(YearMonth.of(2027, 3), hours, zone).target, 0.0)
        assertEquals(6.5, MonthlyChallenges.of(YearMonth.of(2027, 4), listOf(w("2027-02-03", 6.0)), zone).target, 0.0)
    }

    @Test
    fun beforeTheFirstChallengeItIsOnlyShown() {
        val all = listOf(w("2026-12-05", 100.0))
        val s = MonthlyChallenges.current(all, LocalDate.parse("2026-12-30"), zone)
        assertTrue(s.upcoming)
        assertFalse(s.done)
        assertEquals(2, s.startsIn)
        assertEquals(0.0, s.value, 0.0)
        assertTrue(MonthlyChallenges.completed(all, LocalDate.parse("2026-12-30"), zone).isEmpty())
        assertNull(MonthlyChallenges.completedBy(all[0], all, zone))
    }

    @Test
    fun progressAndCompletion() {
        val before = w("2026-12-05", 27.0) // Goal: 30 km.
        val a = w("2027-01-04", 20.0)
        val b = w("2027-01-10", 9.96)
        val c = w("2027-01-12", 5.0)
        val d = w("2027-01-20", 5.0)
        val mid = MonthlyChallenges.current(listOf(before, a, b), LocalDate.parse("2027-01-10"), zone)
        assertEquals(30.0, mid.challenge.target, 0.0)
        // 29.96 is not shown as 30 before the goal is reached.
        assertEquals("29.9 מתוך 30 ק\"מ", mid.challenge.soFar(mid.value))
        assertFalse(mid.done)
        assertEquals(22, mid.daysLeft)
        val all = listOf(before, a, b, c, d)
        assertEquals(1, all.count { MonthlyChallenges.completedBy(it, all, zone) != null })
        assertEquals(30.0, MonthlyChallenges.completedBy(c, all, zone)!!.target, 0.0)
        assertTrue(MonthlyChallenges.current(all, LocalDate.parse("2027-01-31"), zone).done)
        // It stays in the list in later months.
        assertEquals(listOf(jan), MonthlyChallenges.completed(all, LocalDate.parse("2027-03-02"), zone).map { it.month })
    }

    @Test
    fun fitnessAgeOfEachMonth() {
        val man = UserProfile(heightCm = 170, weightKg = 77.8, birthDate = LocalDate.parse("1975-06-01"))
        val all = listOf(
            w("2025-12-20", 5.0, 40), // More than 12 months before.
            w("2026-10-05", 5.0, 60), w("2026-10-09", 4.0, 60),
            w("2026-11-05", 0.5, 6), // Too short.
            w("2026-12-05", 5.6, 44)
        )
        val months = FitnessAge.byMonth(all, man, YearMonth.of(2026, 12), 12, zone)
        assertEquals(listOf(YearMonth.of(2026, 10), YearMonth.of(2026, 12)), months.map { it.month })
        // Each month is its best workout, the same as the fitness age card.
        assertEquals(FitnessAge.of(listOf(all[1]), man, zone), months[0].result)
        assertTrue(months[1].result.age < months[0].result.age)
        assertTrue(FitnessAge.byMonth(emptyList(), man, YearMonth.of(2026, 12), 12, zone).isEmpty())
    }
}
