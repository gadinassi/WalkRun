package com.example.walkrun

import com.example.walkrun.data.AiDay
import com.example.walkrun.data.AiPlan
import com.example.walkrun.data.NextWorkout
import com.example.walkrun.data.TrainingPlan
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.WizardGoal
import com.example.walkrun.data.WizardProgram
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.data.Countdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The next workout, on the home screen and in the widget. */
class NextWorkoutTest {
    private val friday: LocalDate = LocalDate.of(2027, 1, 1)
    private val plan = AiPlan(
        listOf(
            AiDay(friday, WorkoutType.WALK, km = 5.0),
            AiDay(friday.plusDays(1), null),
            AiDay(friday.plusDays(2), WorkoutType.RUN, km = 4.0, paceSec = 390),
            AiDay(friday.plusDays(4), WorkoutType.WALK, minutes = 40)
        )
    )
    private val program = WizardProgram(WizardGoal.entries.first(), 30, 4, 3, friday.toEpochDay())

    private fun walk(date: LocalDate, km: Double) =
        TestData.workout(distanceM = km * 1000, startTime = date.atTime(7, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())

    private fun next(
        today: LocalDate, ai: AiPlan? = null, program: WizardProgram? = null, programDone: Set<String> = emptySet(),
        planActive: Boolean = false, planDone: Set<String> = emptySet(), workouts: List<WorkoutEntity> = emptyList()
    ) = NextWorkout.of(ai, program, programDone, planActive, planDone, workouts, UserProfile(), today)

    @Test
    fun theAiPlanShowsTodayUntilItIsDone() {
        val n = next(friday, plan)!!
        assertEquals("היום 7:05 הליכה · 5 ק\"מ", "${n.whenText(friday, 425)} ${n.text}")
        assertTrue(n.isFor(friday))
        // A short walk is not the workout.
        assertEquals(friday, next(friday, plan, workouts = listOf(walk(friday, 1.0)))?.date)
        val after = next(friday, plan, workouts = listOf(walk(friday, 5.0)))!!
        assertEquals("ראשון 3/1 · 18:00 ריצה · 4 ק\"מ · קצב 6:30", "${after.whenText(friday, 1080)} ${after.text}")
        assertFalse(after.isFor(friday))
    }

    @Test
    fun aRestDayShowsTheDayAfterIt() {
        val saturday = friday.plusDays(1)
        assertEquals("מחר 8:00", next(saturday, plan)?.whenText(saturday, 480))
        // A workout that was missed does not come back.
        assertEquals(friday.plusDays(4), next(friday.plusDays(3), plan)?.date)
    }

    @Test
    fun anAiPlanThatEndedGivesItsPlaceToAnotherPlan() {
        val later = friday.plusDays(5)
        assertNull(next(later, plan))
        assertEquals(NextWorkout.From.PROGRAM, next(later, plan, program, planActive = true)?.from)
        assertEquals(NextWorkout.From.AI, next(friday, plan, program, planActive = true)?.from)
        assertEquals(NextWorkout.From.PLAN, next(later, plan, planActive = true)?.from)
    }

    @Test
    fun plansWithoutDatesShowTheFirstWorkoutThatWasNotDone() {
        val p = next(friday, program = program, programDone = setOf("1-1"))!!
        assertTrue(p.key, p.key.endsWith("|1-2"))
        assertTrue(p.place, p.place.startsWith("שבוע 1") && p.place.endsWith("אימון 2"))
        assertEquals("1-2", p.step)
        assertNull(p.whenText(friday, 480))
        assertTrue(p.isFor(friday))

        val s = next(friday, planActive = true, planDone = setOf("1-1", "1-2"))!!
        assertEquals("1-3", s.key)
        assertEquals("8 × ריצה 1:00 / הליכה 1:30", s.text)
    }

    @Test
    fun nothingWhenThereIsNoActivePlanOrAllOfItIsDone() {
        assertNull(next(friday))
        assertNull(next(friday, planDone = setOf("1-1")))
        assertNull(next(friday, planActive = true, planDone = TrainingPlan.sessions.map { it.key }.toSet()))
        assertNull(next(friday, program = program, programDone = program.ids.toSet()))
    }

    private val target = Instant.parse("2027-01-05T06:00:00Z")
    private fun before(days: Long, hours: Long = 0, minutes: Long = 0) = target.minus(Duration.ofDays(days).plusHours(hours).plusMinutes(minutes))

    @Test
    fun theClockShowsDaysAndTheTimeThatIsLeft() {
        assertEquals(Countdown(0, 3_600_000), Countdown.of(target, before(0, 1)))
        assertEquals(Countdown(3, 2 * 3_600_000), Countdown.of(target, before(3, 2)))
        assertNull(Countdown.of(target, target))
        assertNull(Countdown.of(target, target.plusSeconds(60)))
    }

    /** The clock of the widget runs by itself, so on every minute of the way it must not pass zero before the widget is drawn again. */
    @Test
    fun theClockNeverPassesZeroWhileDaysAreLeft() {
        var now = before(4, 3)
        var draws = 0
        while (true) {
            val c = Countdown.of(target, now) ?: break
            assertEquals(Duration.between(now, target).toMillis(), c.days * 86_400_000L + c.ms)
            val at = Countdown.nextChange(target, now, midnight = now.plus(Duration.ofDays(9)))
            assertTrue(at > now)
            // The phone may be 10 minutes late.
            if (c.days > 0) assertTrue(Duration.between(now, at).plusMinutes(10).toMillis() < c.ms) else assertEquals(target, at)
            now = if (c.days > 0) at.plus(Duration.ofMinutes(10)) else at
            draws++
        }
        assertEquals(5, draws)
        // Without a workout that has a date, and after its time: the next day.
        val midnight = target.plusSeconds(500)
        assertEquals(midnight, Countdown.nextChange(null, target, midnight))
        assertEquals(midnight, Countdown.nextChange(target, target, midnight))
    }
}
