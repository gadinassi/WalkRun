package com.example.walkrun

import com.example.walkrun.data.FitnessAge
import com.example.walkrun.data.Perspective
import com.example.walkrun.data.Sex
import com.example.walkrun.data.Split
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.data.YearReview
import com.example.walkrun.report.AiCoach
import com.example.walkrun.tracking.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class YearFeaturesTest {
    private val zone = ZoneOffset.UTC
    private fun at(date: String) = LocalDate.parse(date).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
    private val man51 = UserProfile(heightCm = 170, weightKg = 77.8, birthDate = LocalDate.parse("1975-06-01"))

    /** 5.64 km in 44:05. */
    private val fastWalk = TestData.workout(id = 1, distanceM = 5640.0, durationMs = 2_645_000, startTime = at("2026-11-30"))
        .copy(type = WorkoutType.WALK.name, avgHr = null, best5kMs = null)

    @Test
    fun walkFormulaGivesTheNumbersOfTheFirstVersion() {
        // The first version assumed 80% of the maximum heart rate, and showed VO2max 44 and the age 19 for this walk.
        val vo2 = FitnessAge.fromWalk(5.64 / (2645 / 3600.0), 0.8 * 169, 77.8, 51, Sex.MALE)
        assertEquals(44.0, vo2, 0.1)
        assertEquals(19, FitnessAge.ageOf(vo2, Sex.MALE))
    }

    @Test
    fun aFastWalkWithoutASensorGetsAHigherHeartRate() {
        assertEquals(0.60 * 169, FitnessAge.walkingHr(4.0, 51), 0.01)
        assertEquals(0.76 * 169, FitnessAge.walkingHr(6.0, 51), 0.01)
        assertEquals(0.92 * 169, FitnessAge.walkingHr(8.0, 51), 0.01)
        val r = FitnessAge.of(listOf(fastWalk), man51, zone)!!
        assertEquals(FitnessAge.Basis.WALK_ESTIMATED_HR, r.basis)
        assertEquals(41.5, r.vo2max, 0.2)
        assertEquals(34.5, r.age.toDouble(), 1.0)
    }

    @Test
    fun aMeasuredHeartRateIsUsed() {
        val r = FitnessAge.of(listOf(fastWalk.copy(avgHr = 120)), man51, zone)!!
        assertEquals(FitnessAge.Basis.WALK_WITH_HR, r.basis)
        assertTrue(r.vo2max > 45)
    }

    @Test
    fun runsFollowDanielsAndGilbert() {
        // Known values: 5 km in 20:00 is about 49.8, 10 km in 40:00 is about 51.9.
        assertEquals(49.8, FitnessAge.fromRun(5000.0, 20.0), 0.2)
        assertEquals(51.9, FitnessAge.fromRun(10_000.0, 40.0), 0.2)
    }

    @Test
    fun theBestWorkoutCountsAndShortOnesDoNot() {
        val slow = fastWalk.copy(id = 2, durationMs = 4_000_000)
        val short = fastWalk.copy(id = 3, distanceM = 900.0, durationMs = 300_000)
        val quick = fastWalk.copy(id = 4, distanceM = 1100.0, durationMs = 500_000) // Under 10 minutes.
        assertEquals(FitnessAge.of(listOf(fastWalk), man51, zone), FitnessAge.of(listOf(slow, short, quick, fastWalk), man51, zone))
        assertNull(FitnessAge.of(listOf(short, quick), man51, zone))
    }

    @Test
    fun ageFollowsTheTable() {
        assertEquals(30, FitnessAge.ageOf(42.4, Sex.MALE))
        assertEquals(50, FitnessAge.ageOf(36.7, Sex.MALE))
        assertEquals(45, FitnessAge.ageOf(38.55, Sex.MALE))
        assertEquals(40, FitnessAge.ageOf(33.3, Sex.FEMALE))
        assertEquals(18, FitnessAge.ageOf(60.0, Sex.MALE))
        assertEquals(90, FitnessAge.ageOf(10.0, Sex.FEMALE))
    }

    @Test
    fun perspective() {
        val raanana = LatLon(32.184, 34.871)
        val p = Perspective.of(km = 36.6, climbM = 211.0, kcal = 2300.0, home = raanana)
        val lines = p.lines()
        assertEquals("🌙 נשארו 384,363 ק\"מ עד הירח", lines[0])
        assertEquals("🌍 0.09% מהקפת כדור הארץ", lines[1])
        // The furthest city within 36.6 km in a straight line.
        assertTrue(p.cityKm in 25.0..36.6)
        assertTrue(lines[2], lines[2].startsWith("🧭 מהבית היית מגיע עד ${p.city!!.he} ("))
        assertEquals("🗼 טיפסת 0.6 מגדלי אייפל", lines[3])
        assertEquals("🍕 שרפת 8 משולשי פיצה", lines[4])
        // No home and almost nothing done: only the moon and the earth.
        assertEquals(2, Perspective.of(1.0, 0.0, 50.0, null).lines().size)
        assertEquals("אילת", Perspective.of(300.0, 0.0, 0.0, raanana).city!!.he)
    }

    @Test
    fun homeIsWhereMostWorkoutsStart() {
        val home = LatLon(32.18, 34.87)
        val starts = listOf(LatLon(31.0, 35.0), home, LatLon(32.1805, 34.8702), LatLon(32.08, 34.78), LatLon(32.1799, 34.8699))
        assertTrue(com.example.walkrun.data.RouteGeometry.dist(home, Perspective.usualStart(starts)!!) < 100)
        assertNull(Perspective.usualStart(emptyList()))
    }

    @Test
    fun everythingSinceTheStart() {
        val ws = listOf(
            TestData.workout(id = 1, distanceM = 6000.0, startTime = at("2025-11-10")),
            TestData.workout(id = 2, distanceM = 5000.0, startTime = at("2026-11-10")),
            TestData.workout(id = 3, distanceM = 7000.0, startTime = at("2026-12-10"))
        )
        val all = YearReview.of(ws, null, zone)
        assertEquals(3, all.count)
        assertEquals(18.0, all.km, 0.01)
        assertEquals(at("2025-11-10"), all.firstStart)
        // November of two years is not one month of 11 km.
        assertEquals(12, all.bestMonth)
        assertEquals(7.0, all.bestMonthKm, 0.01)
        assertEquals(2, YearReview.of(ws, 2026, zone).count)
    }

    @Test
    fun aiFeedbackOnOneWorkout() {
        val w = fastWalk.copy(avgHr = 131)
        val before = TestData.workout(id = 9, distanceM = 3000.0, startTime = at("2026-11-20")).copy(type = w.type)
        val splits = listOf(Split(1, 480.0, 1.0), Split(2, 470.0, 0.64))
        val full = AiCoach.workoutPrompt(w, splits, listOf(before, w), man51, AiCoach.Options(true, true), zone)
        assertTrue(full, full.contains("1: 8:00"))
        assertTrue(full.contains("2: 7:50 (חלקי, 0.6 ק\"מ)"))
        assertTrue(full.contains("דופק ממוצע 131"))
        assertTrue(full.contains("גובה 170"))
        assertTrue(full.contains("20/11"))
        val hidden = AiCoach.workoutPrompt(w, splits, listOf(before, w), man51, AiCoach.Options(false, false), zone)
        assertFalse(hidden.contains("גובה") || hidden.contains("דופק ממוצע"))
    }
}
