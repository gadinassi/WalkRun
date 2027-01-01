package com.example.walkrun

import com.example.walkrun.TestData.workout
import com.example.walkrun.report.ShareCard
import com.example.walkrun.report.Weather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherShareTest {
    private fun now(feels: Double) = Weather.Now(feels, feels, 50, 10.0, 0)

    @Test
    fun heatWarningOnlyWhenHot() {
        assertNull(Weather.heatWarning(now(29.4)))
        assertTrue(Weather.heatWarning(now(30.0))!!.contains("30 מעלות"))
        assertTrue(Weather.heatWarning(now(36.0))!!.startsWith("אזהרת חום"))
    }

    @Test
    fun weatherLine() {
        val w = workout().copy(tempC = 27.2, feelsC = 30.1, humidity = 60, windKmh = 12.4, weatherCode = 0)
        assertEquals("☀️ 27° (מורגש 30°) · בהיר · לחות 60% · רוח 12 קמ\"ש", Weather.line(w))
        assertNull(Weather.line(workout()))
    }

    @Test
    fun shareTextHasTheMainNumbers() {
        val w = workout(distanceM = 5000.0, durationMs = 1_800_000).copy(tempC = 20.0, weatherCode = 3)
        val t = ShareCard.text(w)
        assertTrue(t, t.contains("5.00 ק\"מ"))
        assertTrue(t, t.contains("30:00"))
        assertTrue(t, t.contains("☁️ 20°"))
        assertTrue(t, t.endsWith("AI Walking"))
    }
}

class FeedbackTest {
    @Test
    fun bodyAddsDeviceInfoOnlyWhenAsked() {
        assertEquals("רעיון", com.example.walkrun.ui.Feedback.body("  רעיון \n", false))
        val b = com.example.walkrun.ui.Feedback.body("רעיון", true)
        assertTrue(b, b.startsWith("רעיון\n\n—\nAI Walking "))
    }
}

class MetWeatherTest {
    // Shortened from a real api.met.no answer (Oslo, 29.11.2026).
    private val json = """{"type":"Feature","properties":{"timeseries":[
        {"time":"2026-11-29T12:00:00Z","data":{"instant":{"details":{"air_temperature":0.9,"relative_humidity":81.7,"wind_speed":3.4}},
         "next_1_hours":{"summary":{"symbol_code":"lightsnow"}},"next_6_hours":{"summary":{"symbol_code":"snow"}}}},
        {"time":"2026-11-29T13:00:00Z","data":{"instant":{"details":{"air_temperature":1.5,"relative_humidity":80.0,"wind_speed":2.0}},
         "next_1_hours":{"summary":{"symbol_code":"partlycloudy_day"}}}}]}}"""
    private fun ms(iso: String) = java.time.Instant.parse(iso).toEpochMilli()

    @Test
    fun nearestHourIsUsed() {
        val n = com.example.walkrun.report.Weather.parse(json, ms("2026-11-29T12:10:00Z"))!!
        assertEquals(0.9, n.tempC, 0.001)
        assertEquals(82, n.humidity)
        assertEquals(12.24, n.windKmh, 0.01)
        assertEquals(71, n.code) // light snow
        assertTrue(n.feelsC < n.tempC) // cold wind
        assertEquals(2, com.example.walkrun.report.Weather.parse(json, ms("2026-11-29T12:50:00Z"))!!.code)
    }

    @Test
    fun tooFarFromTheForecastIsNull() {
        assertNull(com.example.walkrun.report.Weather.parse(json, ms("2026-11-28T08:00:00Z")))
    }

    @Test
    fun symbolsAndFeelsLike() {
        val w = com.example.walkrun.report.Weather
        assertEquals(0, w.wmoCode("clearsky_night"))
        assertEquals(95, w.wmoCode("lightrainshowersandthunder_day"))
        assertEquals(82, w.wmoCode("heavyrainshowers_day"))
        assertEquals(63, w.wmoCode("rain"))
        assertEquals(45, w.wmoCode("fog"))
        // Hot and humid with little wind feels hotter: 32° at 60% -> about 37°.
        assertEquals(37.0, w.apparent(32.0, 60.0, 1.0), 1.0)
    }
}

class AdFreePeriodTest {
    @Test
    fun noAdsInTheFirst20Days() {
        val day = 24L * 3600_000
        val installed = 1_800_000_000_000L
        assertTrue(com.example.walkrun.ads.StartAd.isFree(installed, installed + 19 * day + 23 * 3600_000))
        assertTrue(!com.example.walkrun.ads.StartAd.isFree(installed, installed + 20 * day))
    }
}

class GoalsIntervalsAiTest {
    @Test
    fun goalRemindersEvery5And10Km() {
        val g = com.example.walkrun.tracking.GoalReminder
        assertEquals(5000.0, g.next(0.0, g.WEEK_STEP_M), 0.1)
        assertEquals(15000.0, g.next(12300.0, g.WEEK_STEP_M), 0.1)
        assertEquals(20000.0, g.next(10000.0, g.MONTH_STEP_M), 0.1)
        assertEquals("היעד השבועי: השבוע עשית 10 קילומטר מתוך 20. ", g.text("השבועי", "השבוע", 10000.0, 20000.0).substringBefore("נשארו"))
    }

    @Test
    fun walkAfterRunCanBeHeld() {
        // 1 min warm-up, 2 × (30 s run / 60 s walk), 60 s cool-down.
        val iv = com.example.walkrun.tracking.Intervals(30_000, 60_000, 2, 60_000, 60_000)
        // 10 s into the first walk.
        val walk = iv.at(60_000 + 30_000 + 10_000)
        assertTrue(!walk.work)
        assertEquals(10_000L, iv.walkAfterRunStartedAgo(walk))
        // Holding the clock back by that much gives the run again, with the full walk still ahead.
        assertTrue(iv.at(60_000 + 30_000 + 10_000 - 10_001).work)
        assertEquals(60_000L, iv.at(60_000 + 30_000).remainingMs)
        // The cool-down after the last run counts too; the warm-up and a run do not.
        assertEquals(5_000L, iv.walkAfterRunStartedAgo(iv.at(iv.totalMs + 5_000)))
        assertNull(iv.walkAfterRunStartedAgo(iv.at(10_000)))
        assertNull(iv.walkAfterRunStartedAgo(iv.at(60_000 + 1_000)))
    }

    @Test
    fun aiPromptHidesWhatTheUserTurnedOff() {
        val w = TestData.workout().copy(avgHr = 128, startTime = System.currentTimeMillis() - 3_600_000)
        val p = com.example.walkrun.data.UserProfile(heightCm = 170, weightKg = 77.8)
        val all = com.example.walkrun.report.AiCoach.prompt(listOf(w), p, com.example.walkrun.data.ReportSettings(weeklyGoalKm = 20.0),
            com.example.walkrun.data.TrainingSettings(), com.example.walkrun.report.AiCoach.Options(true, true))
        assertTrue(all, all.contains("גובה 170"))
        assertTrue(all.contains("דופק ממוצע 128"))
        assertTrue(all.contains("יעד שבועי 20.0"))
        val none = com.example.walkrun.report.AiCoach.prompt(listOf(w), p, com.example.walkrun.data.ReportSettings(),
            com.example.walkrun.data.TrainingSettings(), com.example.walkrun.report.AiCoach.Options(false, false))
        assertTrue(!none.contains("גובה") && !none.contains("דופק ממוצע"))
        // Without the heart rate the load says nothing about it either.
        fun hidden(hr: Int?) = com.example.walkrun.report.AiCoach.prompt(listOf(w.copy(avgHr = hr)), p, com.example.walkrun.data.ReportSettings(),
            com.example.walkrun.data.TrainingSettings(), com.example.walkrun.report.AiCoach.Options(false, false, direct = true), now = w.startTime + 3_600_000)
        assertEquals(hidden(null), hidden(165))
        // The answer comes back in fields: no block to copy.
        assertTrue(!hidden(null).contains("```") && hidden(null).contains("days"))
        // An update after this workout: the workout, the plan of now with what was done, and what may not be sent stays out.
        val date = java.time.Instant.ofEpochMilli(w.startTime).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val plan = com.example.walkrun.data.AiPlan(listOf(
            com.example.walkrun.data.AiDay(date, com.example.walkrun.data.WorkoutType.WALK, km = 5.0, note = "SECRET", pulse = com.example.walkrun.data.AiDay.Pulse(101, 118)),
            com.example.walkrun.data.AiDay(date.plusDays(2), com.example.walkrun.data.WorkoutType.WALK, minutes = 40)
        ))
        fun update(note: Boolean) = com.example.walkrun.report.AiCoach.prompt(listOf(w), p, com.example.walkrun.data.ReportSettings(), com.example.walkrun.data.TrainingSettings(),
            com.example.walkrun.report.AiCoach.Options(false, false, note = note, direct = true), now = w.startTime + 3_600_000,
            update = com.example.walkrun.report.AiCoach.Update(plan, w))
        val text = update(false)
        listOf("סיימתי אימון", "## האימון שסיימתי", "$date | WALK | 5 km", "${date.plusDays(2)} | WALK | 40 min", "עוד לא", "איך לעדכן את התוכנית").forEach { assertTrue(it, text.contains(it)) }
        listOf("SECRET", "101-118", "התוכנית הקודמת", "```").forEach { assertTrue(it, !text.contains(it)) }
        assertTrue(update(true).contains("SECRET"))
    }
}

class WizardTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 3600_000
    private fun walks(n: Int) = (1..n).map { TestData.workout(id = it.toLong(), distanceM = 5000.0, durationMs = 2_700_000, startTime = now - it * 2 * day) }
    private val profile = com.example.walkrun.data.UserProfile(heightCm = 170, weightKg = 77.8,
        birthDate = java.time.LocalDate.now().minusYears(51))

    @Test
    fun fitsTheTimeAndStartsWithWarmup() {
        val W = com.example.walkrun.data.WorkoutWizard
        val level = W.level(walks(6), 169, now)
        assertEquals(540, level.walkPace) // 45 min for 5 km
        assertTrue(!level.runner)
        for (m in W.MINUTES) for (g in com.example.walkrun.data.WizardGoal.entries) {
            val w = W.build(m, g, level, profile)
            assertEquals("$m $g", m * 60, w.totalSec)
            assertTrue(w.warmupSec >= 300)
            assertTrue(w.repeats >= 1 && w.workSec > 0)
            assertTrue(w.kcal > 0 && w.distanceM > 0)
        }
    }

    @Test
    fun walkerGetsWalkingForBurnAndShortRunsForAStart() {
        val W = com.example.walkrun.data.WorkoutWizard
        val level = W.level(walks(6), 169, now)
        val burn = W.build(45, com.example.walkrun.data.WizardGoal.BURN, level, profile)
        assertEquals(com.example.walkrun.data.WorkoutType.WALK, burn.type)
        val start = W.build(30, com.example.walkrun.data.WizardGoal.START_RUN, level, profile)
        assertEquals(com.example.walkrun.data.WorkoutType.RUN, start.type)
        assertTrue(start.workSec <= 60)
        // The key carries the workout to the service.
        val back = com.example.walkrun.data.WizardWorkout.decode(start.key)!!
        assertEquals(start.repeats, back.repeats)
        assertEquals("ריצה", back.intervals().workName)
        assertEquals(start.totalSec * 1000L, back.intervals().endMs)
    }

    @Test
    fun recoveryIsOneEasyWalk() {
        val W = com.example.walkrun.data.WorkoutWizard
        val r = W.build(30, com.example.walkrun.data.WizardGoal.RECOVERY, W.level(walks(3), 169, now), profile)
        assertEquals(1, r.repeats)
        assertEquals("הליכה קלה", r.workName)
    }
}

class ProgramBadgesYearLoopTest {
    private val now = System.currentTimeMillis()
    private val day = 24L * 3600_000
    private val profile = com.example.walkrun.data.UserProfile(heightCm = 170, weightKg = 77.8,
        birthDate = java.time.LocalDate.now().minusYears(51))

    @Test
    fun programGrowsEasesAndTapers() {
        val P = com.example.walkrun.data.WizardProgram
        val g = com.example.walkrun.data.WizardGoal.K10
        assertTrue(P.weekFactor(3, 8, g) > P.weekFactor(1, 8, g))
        assertTrue(P.weekFactor(4, 8, g) < P.weekFactor(3, 8, g)) // easier 4th week
        assertTrue(P.weekFactor(8, 8, g) < P.weekFactor(7, 8, g)) // taper before the race
        val p = com.example.walkrun.data.WizardProgram(g, 45, 8, 3, 0)
        assertEquals(24, p.ids.size)
        assertEquals("1-2", p.next(setOf("1-1")))
        assertEquals(p, com.example.walkrun.data.WizardProgram.decode(p.encode()))
        val level = com.example.walkrun.data.WorkoutWizard.Level(540, 400, true, 50, null)
        val easy = p.session("2-2", level, profile)
        val long = p.session("2-3", level, profile)
        assertTrue(easy.sessionTitle.contains("קל"))
        assertTrue(long.totalSec > p.session("2-1", level, profile).totalSec)
        // The session id travels in the key, for marking it done.
        assertEquals("2-3", com.example.walkrun.data.WizardWorkout.decode(long.key)!!.programId)
    }

    @Test
    fun favoriteTimeBelongsToTheFavoriteDay() {
        // Two Saturday evenings, but mornings on three other days: the favorite day is Saturday and its time is the evening.
        val zone = java.time.ZoneOffset.UTC
        fun at(date: String, hour: Int) = java.time.LocalDate.parse(date).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        val ws = listOf(
            TestData.workout(id = 1, startTime = at("2026-01-03", 20)), // Saturday evening
            TestData.workout(id = 2, startTime = at("2026-01-10", 19)), // Saturday evening
            TestData.workout(id = 3, startTime = at("2026-01-04", 7)),  // Sunday morning
            TestData.workout(id = 4, startTime = at("2026-01-05", 7)),  // Monday morning
            TestData.workout(id = 5, startTime = at("2026-01-06", 7))   // Tuesday morning
        )
        val r = com.example.walkrun.data.YearReview.of(ws, 2026, zone)
        assertEquals(java.time.DayOfWeek.SATURDAY, r.favoriteDay)
        assertEquals("ערב", r.favoriteTime)
    }

    @Test
    fun badgesAndNewOnes() {
        val ws = (1..10).map { TestData.workout(id = it.toLong(), distanceM = 5200.0, startTime = now - (11 - it) * day) }
        val t = com.example.walkrun.data.Achievements.totals(ws)
        val ids = com.example.walkrun.data.Achievements.earned(t).map { it.id }
        assertTrue(ids.containsAll(listOf("first", "w10", "km50", "long5", "streak7")))
        assertEquals(listOf("w10", "km50"), com.example.walkrun.data.Achievements.newIn(ws.last(), ws).map { it.id })
    }

    @Test
    fun yearReview() {
        // Fixed dates: with "the last 4 days" it failed in the first days of a year.
        val zone = java.time.ZoneOffset.UTC
        fun at(date: String) = java.time.LocalDate.parse(date).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        val ws = listOf("2026-12-28", "2026-12-29", "2026-12-30", "2026-12-31", "2027-01-01")
            .mapIndexed { i, d -> TestData.workout(id = i + 1L, distanceM = 6000.0, startTime = at(d)) }
        val r = com.example.walkrun.data.YearReview.of(ws, 2026, zone)
        assertEquals(4, r.count)
        assertEquals(24.0, r.km, 0.01)
        // The new year starts with its first workout only.
        assertEquals(1, com.example.walkrun.data.YearReview.of(ws, 2027, zone).count)
        assertEquals(0, com.example.walkrun.data.YearReview.of(ws, 2021, zone).count)
    }

    @Test
    fun loopGrowsToTheTarget() = kotlinx.coroutines.runBlocking {
        val start = com.example.walkrun.tracking.LatLon(32.18, 34.87)
        // A stand-in router: straight lines, 30% longer (streets).
        val res = com.example.walkrun.data.LoopRoute.build(start, 5000.0, 45.0) { pts ->
            val out = mutableListOf<com.example.walkrun.tracking.LatLon>()
            pts.zipWithNext().forEach { (a, b) ->
                val mid = com.example.walkrun.tracking.LatLon((a.lat + b.lat) / 2 + (b.lon - a.lon) * 0.35, (a.lon + b.lon) / 2 - (b.lat - a.lat) * 0.35)
                out += a; out += mid
            }
            out + pts.last()
        }!!
        assertEquals(5000.0, res.lengthM, 400.0)
        assertEquals(start, res.waypoints.first())
        assertEquals(4, res.waypoints.size)
    }
}
