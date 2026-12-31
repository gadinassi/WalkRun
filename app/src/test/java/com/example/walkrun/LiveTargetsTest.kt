package com.example.walkrun

import com.example.walkrun.data.AiDay
import com.example.walkrun.data.AiPlan
import com.example.walkrun.data.AiTuning
import com.example.walkrun.data.AnnounceSettings
import com.example.walkrun.data.TrainingSettings
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.tracking.LiveGuide
import com.example.walkrun.tracking.LiveTargets
import com.example.walkrun.tracking.Nudge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LiveTargetsTest {
    private val day = LocalDate.parse("2026-12-31")
    private val walk = AiDay(day, WorkoutType.WALK, km = 5.0, paceSec = 540, slowSec = 600, pulse = AiDay.Pulse(110, 130), voice = AiDay.Voice(km = 0.5))
    private val rounds = AiDay(day.plusDays(1), WorkoutType.RUN, rounds = AiDay.Rounds(6, 120, 90, 6, 5), paceSec = 390, slowSec = 660,
        pulse = AiDay.Pulse(119, 153), voice = AiDay.Voice(km = 0.5))

    @Test
    fun aSteadyWorkoutHasARange() {
        val t = LiveTargets.of(walk, null)
        assertEquals(0, t.paceSide(570.0))
        assertEquals(1, t.paceSide(530.0))
        assertEquals(-1, t.paceSide(620.0))
        assertEquals(listOf(-1, 0, 1), listOf(100, 120, 140).map { t.pulseSide(it) })
        // One pace: a range around it.
        val one = LiveTargets.of(walk.copy(slowSec = null, pulse = null), null)
        assertEquals(502 to 578, one.fastSec to one.slowSec)
        assertFalse(one.hasPulse)
        assertFalse(LiveTargets.of(AiDay(day, WorkoutType.WALK, km = 5.0), null).hasPace)
    }

    @Test
    fun theRoundsHaveAFastAndAnEasyPace() {
        val iv = rounds.intervals()!!
        fun at(sec: Int) = LiveTargets.of(rounds, iv.at(sec * 1000L))
        // The warm-up and the rest: only too fast. As slow as the user likes.
        for (sec in listOf(60, 6 * 60 + 130)) {
            assertEquals(1, at(sec).paceSide(500.0))
            assertEquals(0, at(sec).paceSide(900.0))
        }
        val work = at(6 * 60 + 60)
        assertEquals(listOf(1, 0, -1), listOf(350.0, 390.0, 430.0).map { work.paceSide(it) })
        // Between rounds the heart rate goes down by itself: only the top counts.
        assertEquals(0, work.pulseSide(90))
        assertEquals(1, work.pulseSide(160))
        assertFalse(LiveTargets.of(rounds, iv.at(iv.endMs + 1)).let { it.hasPace || it.hasPulse })
    }

    @Test
    fun theVoiceDoesNotNag() {
        val n = Nudge(holdMs = 10_000, gapMs = 60_000)
        // Out for a moment only.
        assertEquals(Nudge.Say.NOTHING, n.check(true, 1_000))
        assertEquals(Nudge.Say.NOTHING, n.check(true, 9_000))
        assertEquals(Nudge.Say.NOTHING, n.check(false, 10_000))
        assertEquals(Nudge.Say.NOTHING, n.check(false, 30_000))
        // Out for 10 seconds: once, again after a minute, and then less and less.
        val said = (40..900).filter { n.check(true, it * 1000L) == Nudge.Say.OUT }
        assertEquals(listOf(50, 110, 230, 470, 710), said)
        // Back in the range: once.
        assertEquals(Nudge.Say.NOTHING, n.check(false, 912_000))
        assertEquals(Nudge.Say.BACK, n.check(false, 922_000))
        assertEquals(Nudge.Say.NOTHING, n.check(false, 940_000))
        // Another phase: nothing is said about what was before.
        assertEquals(Nudge.Say.NOTHING, n.check(true, 1_000_000))
        assertEquals(Nudge.Say.OUT, n.check(true, 1_010_000))
        n.restart()
        assertEquals(Nudge.Say.NOTHING, n.check(false, 1_030_000))
    }

    @Test
    fun oneSentenceAtATime() {
        val target = LiveTargets.of(walk, null) // 9:00-10:00, heart rate 110-130
        fun say(pace: Double?, pulse: Int?): List<String> { val g = LiveGuide(); return (0..60).mapNotNull { g.check(target, pace, pulse, it * 1000L) } }
        assertEquals(listOf("מהר מהתוכנית, 8 דקות לקילומטר, והדופק 140, גבוה. כדאי להאט."), say(480.0, 140))
        assertEquals(listOf("הדופק 140, גבוה מהתוכנית. כדאי להאט."), say(570.0, 140))
        // Slow with a high heart rate: never "speed up".
        assertEquals(listOf("הדופק 140, גבוה מהתוכנית. כדאי להאט."), say(660.0, 140))
        assertEquals(listOf("לאט מהתוכנית, 11 דקות לקילומטר. אפשר להגביר."), say(660.0, 100))
        // The pace is as planned: a low heart rate is fine.
        assertTrue(say(570.0, 95).isEmpty())
        assertTrue(say(null, null).isEmpty())
        // From too fast to too slow: no "good pace" on the way.
        val g = LiveGuide()
        val all = (0..90).mapNotNull { g.check(target, if (it < 30) 480.0 else 700.0, null, it * 1000L) }
        assertEquals(listOf("מהר מהתוכנית", "לאט מהתוכנית"), all.map { it.substringBefore(',') })
        // Only a heart rate in the plan.
        val easy = LiveTargets.of(AiDay(day, WorkoutType.WALK, minutes = 40, pulse = AiDay.Pulse(110, 130)), null)
        val h = LiveGuide()
        assertEquals(listOf("הדופק 95, נמוך מהתוכנית. אפשר להגביר קצת."), (0..100).mapNotNull { h.check(easy, 700.0, 95, it * 1000L) })
    }

    @Test
    fun theSettingsOfTheAppFollowThePlan() {
        val slowWalk = walk.copy(date = day.plusDays(2), slowSec = 630, voice = AiDay.Voice(minutes = 5))
        val tuning = AiTuning.of(AiPlan(listOf(walk, rounds, slowWalk, AiDay(day.plusDays(3), null))))
        val before = TrainingSettings(autoPause = false)
        val s = tuning.apply(before)
        assertEquals(listOf(120, 90, 6), listOf(s.workSec, s.restSec, s.repeats))
        // The range covers both walks, and not the short fast parts.
        assertEquals(540 to 630, s.fastPaceSec to s.slowPaceSec)
        // 6 + 6×2:00 + 5×1:30 + 5 minutes.
        assertEquals(31, s.totalMin)
        // Nothing is switched on or off.
        assertEquals(listOf(false, false, false), listOf(s.autoPause, s.paceAlert, s.intervals))
        val a = tuning.apply(AnnounceSettings(byTime = true, duckMusic = false))
        assertEquals(AnnounceSettings(byDistance = true, byTime = false, distanceKm = 0.5, duckMusic = false), a)
        assertEquals(
            listOf("אינטרוולים: 8 × 2:00 / 1:00 → 6 × 2:00 / 1:30", "קצב מהיר: 5:00 → 9:00", "קצב איטי: 10:00 → 10:30", "תדירות הדיווח הקולי: כל ק\"מ → כל 0.5 ק\"מ"),
            tuning.changes(before, AnnounceSettings()).map { "${it.name}: ${it.before} → ${it.after}" }
        )
        assertTrue(tuning.changes(s, a).isEmpty())
    }

    @Test
    fun aPlanWithoutTheValuesChangesNothing() {
        val tuning = AiTuning.of(AiPlan(listOf(AiDay(day, WorkoutType.WALK, km = 5.0))))
        assertTrue(tuning.changes(TrainingSettings(), AnnounceSettings()).isEmpty())
        // Only rounds: their two paces are the range.
        val r = AiTuning.of(AiPlan(listOf(rounds)))
        assertEquals(390 to 660, r.fastSec to r.slowSec)
        assertNull(AiTuning.of(AiPlan(listOf(rounds.copy(slowSec = null)))).fastSec)
    }
}
