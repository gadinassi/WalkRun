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
import com.example.walkrun.data.TimeLeft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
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

    private val israel = ZoneId.of("Asia/Jerusalem")
    private val target = LocalDate.of(2027, 1, 4).atTime(8, 0).atZone(israel)
    private fun left(day: Int, hour: Int, minute: Int = 0) =
        TimeLeft.of(target, LocalDate.of(2027, 1, day).atTime(hour, minute).atZone(israel))?.text

    @Test
    fun theTimeLeftIsInDaysAndInTheLastDayInHours() {
        // By the calendar, also when less than 72 hours are left.
        assertEquals("עוד 3 ימים", left(1, 7))
        assertEquals("עוד 3 ימים", left(1, 23))
        assertEquals("עוד יומיים", left(2, 9))
        assertEquals("עוד יום", left(3, 8))
        assertEquals("עוד 23 שעות", left(3, 9))
        assertEquals("עוד 5 שעות", left(4, 3, 20))
        assertEquals("עוד 4 שעות", left(4, 3, 40))
        assertEquals("עוד שעתיים", left(4, 6, 30))
        assertEquals("עוד שעה", left(4, 7))
        assertEquals("עוד פחות משעה", left(4, 7, 1))
        assertNull(left(4, 8))
    }

    /** The widget is drawn only at the changes, so between them the text must be right on every minute. */
    @Test
    fun theWidgetIsDrawnAtEachChangeOfTheText() {
        var now = target.minusDays(4).minusHours(3)
        var drawAt = now
        var shown: TimeLeft? = null
        var draws = 0
        while (now <= target) {
            if (now == drawAt) { shown = TimeLeft.of(target, now); drawAt = TimeLeft.nextChange(target, now); draws++; assertTrue(drawAt > now) }
            assertEquals("$now", TimeLeft.of(target, now), shown)
            now = now.plusMinutes(1)
        }
        // 4 days, 24 hours one by one, less than an hour, the time of the workout, and midnights.
        assertTrue("$draws", draws in 28..33)
        assertEquals(target.toLocalDate().plusDays(1).atStartOfDay(israel), TimeLeft.nextChange(target, target))
        assertEquals(target.toLocalDate().plusDays(1).atStartOfDay(israel), TimeLeft.nextChange(null, target))
    }
}
