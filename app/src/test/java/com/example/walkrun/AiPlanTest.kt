package com.example.walkrun

import com.example.walkrun.data.AiDay
import com.example.walkrun.data.AiPlan
import com.example.walkrun.data.AiPlan.Companion.Parsed
import com.example.walkrun.data.AiPlan.Reminder
import com.example.walkrun.data.AiGoal
import com.example.walkrun.data.AiWishes
import com.example.walkrun.data.WorkoutType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class AiPlanTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.parse("2026-12-30")
    private fun at(date: String) = LocalDate.parse(date).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
    private fun found(text: String) = (AiPlan.parse(text, today) as Parsed.Found).plan

    private val answer = """
        הנה ההערכה שלי: מצבך טוב. בשבוע הבא:
        - יום חמישי: הליכה קלה
        AI-WALKING-PLAN
        2026-12-31 | WALK | 5 km | 9:30 | הליכה קלה, דופק עד 125
        2027-01-01 | REST | - | - | -
        2027-01-02 | RUN | 6x1:00/2:00 | - | לא לרוץ מהר מדי
        2027-01-03 | WALK | 40 min | 10:00 |
        END
        בהצלחה!
    """.trimIndent()

    @Test
    fun readsTheFormatThatWasAskedFor() {
        val p = found(answer)
        assertEquals(4, p.days.size)
        assertEquals(AiDay(LocalDate.parse("2026-12-31"), WorkoutType.WALK, km = 5.0, paceSec = 570, note = "הליכה קלה, דופק עד 125"), p.days[0])
        assertTrue(p.days[1].rest)
        assertEquals(AiDay.Rounds(6, 60, 120), p.days[2].rounds)
        assertEquals(40, p.days[3].minutes)
        assertEquals("הליכה · 5 ק\"מ · קצב 9:30", p.days[0].summary)
        assertEquals("6 × ריצה 1:00 / הליכה 2:00", p.days[2].summary)
        assertEquals("הליכה · 40 דקות · קצב 10:00", p.days[3].summary)
        assertEquals("מנוחה", p.days[1].summary)
    }

    @Test
    fun aPlanIsTheSameAfterItIsSaved() {
        val p = found(answer)
        assertEquals(p, AiPlan.decode(p.encode()))
        assertEquals(p.days[2], AiDay.byKey(p.days[2].key))
        assertNull(AiDay.byKey("2-3"))
        assertNull(AiDay.byKey(null))
        assertNull(AiPlan.decode(null))
        assertNull(AiPlan.decode(""))
    }

    @Test
    fun readsATableInHebrew() {
        // As copied from a chat: a Markdown table, direction marks, dates without a year, bold text.
        val p = found("""
            | תאריך | יום | סוג | כמות | קצב | הערה |
            |---|---|---|---|---|---|
            | 31/12 | חמישי | **הליכה מהירה** | 4,5 ק"מ | 9:15 | |
            | ${'\u200f'}1/1 | שישי | מנוחה | | | |
            | 2.1.2027 | שבת | ריצה קלה | 25 דקות | – | בשטח ישר |
        """.trimIndent())
        assertEquals(listOf("2026-12-31", "2027-01-01", "2027-01-02"), p.days.map { it.date.toString() })
        assertEquals(4.5, p.days[0].km!!, 0.0)
        assertEquals(WorkoutType.WALK, p.days[0].type)
        assertTrue(p.days[1].rest)
        assertEquals(WorkoutType.RUN, p.days[2].type)
        assertEquals(25, p.days[2].minutes)
        assertEquals("בשטח ישר", p.days[2].note)
    }

    @Test
    fun theRequestItselfIsNotAPlan() {
        val request = AiPlan.request(LocalDate.parse("2026-12-31"))
        assertEquals(Parsed.Nothing, AiPlan.parse(request, today))
        assertTrue(request, request.contains("2026-12-31 (חמישי)") && request.contains("2027-01-06"))
        // The plan is asked for in a block of its own, to copy it alone.
        assertTrue(request, request.contains("בלוק קוד נפרד") && request.contains("```\nAI-WALKING-PLAN\n"))
        val block = "```\nAI-WALKING-PLAN\n" + answer.substringAfter("AI-WALKING-PLAN\n").substringBefore("END") + "END\n```"
        assertEquals(found(answer), found(block))
        assertEquals(found(answer), found(block.replace("```text", "").replace("```", "").replace("AI-WALKING-PLAN\n", "")))
        // The whole chat was copied, the request and the answer.
        assertEquals(found(answer), found(request + "\n" + answer))
        assertEquals(Parsed.Nothing, AiPlan.parse("שלום, מה שלומך?", today))
        assertEquals(Parsed.Nothing, AiPlan.parse("", today))
    }

    @Test
    fun oldDatesAndImpossibleValues() {
        assertEquals(Parsed.Past, AiPlan.parse("2026-12-01 | WALK | 5 km | 9:30 |", today))
        // Days that have passed are left out.
        assertEquals(1, found("2026-12-29 | WALK | 5 km | - |\n2026-12-30 | WALK | 5 km | - |").days.size)
        assertEquals(Parsed.Nothing, AiPlan.parse("2027-13-45 | WALK | 5 km | - |", today))
        val odd = found("2026-12-31 | RUN | 500 km | 0:30 | " + "א".repeat(500))
        assertNull(odd.days[0].paceSec)
        assertEquals(160, odd.days[0].note.length)
        // Only rest days: nothing to remind.
        assertEquals(Parsed.Nothing, AiPlan.parse("2026-12-31 | REST | - | - |", today))
    }

    @Test
    fun readsWhatTheVoiceNeeds() {
        val p = (AiPlan.parse("""
            2026-12-31 | WALK | 5 km | 9:00-10:00 | 110-130 | 1 km | בוקר, בקצב שיחה
            2027-01-02 | RUN | 7+6x1:00/2:00+4 | 6:30/11:00 | Z3-Z4 | 5 min | -
            2027-01-03 | WALK | 40 min | 10:30 | - | - | הליכה קלה
            2027-01-04 | WALK | 30 min | 11:00–10:00 | אזור 2 | כל 0.5 ק"מ |
        """.trimIndent(), today, maxHr = 170) as Parsed.Found).plan
        val (walk, rounds, plain, table) = p.days
        assertEquals(540 to 600, walk.paceSec to walk.slowSec)
        assertEquals(AiDay.Pulse(110, 130), walk.pulse)
        assertEquals(AiDay.Voice(km = 1.0), walk.voice)
        assertEquals("בוקר, בקצב שיחה", walk.note)
        assertEquals("הליכה · 5 ק\"מ · קצב 9:00-10:00", walk.summary)
        assertEquals("דופק 110-130 · דיווח כל ק\"מ", walk.guide)
        assertEquals(AiDay.Rounds(6, 60, 120, 7, 4), rounds.rounds)
        assertEquals("6 × ריצה 1:00 / הליכה 2:00", rounds.summary)
        assertEquals("מהר 6:30, קל 11:00 · דופק 119-153 · דיווח כל 5 דקות", rounds.guide)
        // Zones 3 and 4 of a maximum of 170: 70% to 90%.
        assertEquals(AiDay.Pulse(119, 153), rounds.pulse)
        assertEquals(AiDay.Voice(minutes = 5), rounds.voice)
        assertEquals("", rounds.note)
        assertEquals(listOf(7 * 60_000L, 4 * 60_000L), rounds.intervals()!!.let { listOf(it.warmupMs, it.cooldownMs) })
        assertEquals(27, rounds.estimatedMinutes)
        assertNull(plain.pulse)
        assertNull(plain.voice)
        assertEquals("הליכה קלה", plain.note)
        assertEquals(600 to 660, table.paceSec to table.slowSec)
        assertEquals(AiDay.Pulse(102, 119), table.pulse)
        assertEquals("דיווח כל 0.5 ק\"מ", table.voice!!.let { "דיווח ${it.label}" })
        // The same after it is saved, and as a workout that starts.
        assertEquals(p, AiPlan.decode(p.encode()))
        p.days.forEach { assertEquals(it, AiDay.byKey(it.key)) }
        // Without the age there is no heart rate for a zone, and it does not turn into a note.
        val noAge = found("2027-01-02 | RUN | 30 min | 6:30 | Z2 | 1 km | קל").days[0]
        assertNull(noAge.pulse)
        assertEquals("קל", noAge.note)
        assertEquals(AiDay.Voice(km = 1.0), noAge.voice)
    }

    @Test
    fun anUpdateGoesOnFromThePlanOfNow() {
        val old = found("""
            2026-12-31 | WALK | 5 km | 9:00-10:00 | 101-118 | 1 km | בוקר
            2027-01-01 | REST | - | - | - | - | -
            2027-01-02 | RUN | 6x1:00/2:00 | 6:30/10:30 | 118-152 | 1 km | לא למהר
            2027-01-03 | WALK | 40 min | 10:00 | - | - | קל
            2027-01-05 | WALK | 6 km | 9:30 | - | - | ארוך
        """.trimIndent())
        val from = LocalDate.parse("2027-01-01")
        // The answer: the run comes back with zones and another tip, the walk of the 3rd is shorter, the 5th was left out, and two days are new.
        val answer = (AiPlan.parse("""
            2026-12-31 | WALK | 9 km | 9:00 | - | - | כבר היה
            2027-01-01 | REST | - | - | - | - | -
            2027-01-02 | RUN | 6x1:00/2:00 | 6:30/10:30 | Z3-Z4 | 1 km | עדיף בצהריים
            2027-01-03 | WALK | 25 min | 10:00 | - | - | להתאושש
            2027-01-06 | REST | - | - | - | - | -
            2027-01-07 | WALK | 5 km | 9:15 | Z2 | 1 km | -
        """.trimIndent(), today, maxHr = 169) as Parsed.Found).plan
        val new = answer.onto(old, 169, from)
        assertEquals(listOf("2027-01-01", "2027-01-02", "2027-01-03", "2027-01-05", "2027-01-06", "2027-01-07"), new.days.map { "${it.date}" })
        // The run did not change: its heart rate is as it was, with the new tip.
        assertEquals(old.days[2].copy(note = "עדיף בצהריים"), new.on(LocalDate.parse("2027-01-02")))
        assertEquals(old.days[4], new.on(LocalDate.parse("2027-01-05")))
        val changes = new.changesFrom(old)
        assertEquals(listOf("2027-01-03", "2027-01-06", "2027-01-07"), changes.map { "${it.after.date}" })
        assertEquals(-15, changes[0].minutes)
        assertNull(changes[1].before)
        // After the approval, what was done this week stays.
        val saved = new.withPast(old)
        assertEquals(old.days[0], saved.days.first())
        assertEquals(7, saved.days.size)
        assertEquals(saved, AiPlan.decode(saved.encode()))
        // A new plan does not take days from the old one, and more than a week back is not kept.
        assertEquals(answer.days.map { it.date }, answer.onto(old, 169).days.map { it.date })
        val later = found("2027-01-08 | WALK | 5 km | - | -")
        assertEquals(listOf("2027-01-01", "2027-01-08"), later.withPast(old).days.map { "${it.date}" }.let { listOf(it.first(), it.last()) })
        assertEquals(later, later.withPast(null))
        assertTrue(old.active(LocalDate.parse("2027-01-05")) && !old.active(LocalDate.parse("2027-01-06")))
    }

    @Test
    fun theUpdateRequestTellsWhatWasDone() {
        val plan = found("""
            2026-12-31 | WALK | 5 km | 9:00-10:00 | 101-118 | 1 km | להיזהר על הברך
            2027-01-01 | RUN | 6x1:00/2:00 | 6:30/10:30 | 118-152 | - | -
            2027-01-02 | REST | - | - | - | - | -
            2027-01-03 | WALK | 40 min | 10:00 | - | - | קל
        """.trimIndent())
        fun at(date: String) = LocalDate.parse(date).atTime(8, 0).atZone(ZoneOffset.UTC).toInstant().toEpochMilli()
        val done = listOf(
            TestData.workout(id = 1, distanceM = 5200.0, durationMs = 50 * 60_000L, startTime = at("2026-12-31")),
            TestData.workout(id = 2, distanceM = 2000.0, durationMs = 20 * 60_000L, startTime = at("2027-01-02"))
        )
        val text = AiPlan.progress(plan, done, LocalDate.parse("2027-01-02"), 169, notes = false, zone = ZoneOffset.UTC)
        assertEquals(listOf(
            "2026-12-31 | WALK | 5 km | 9:00-10:00 | Z2 | 1 km ← 5.20 ק\"מ, 50:00",
            "2027-01-01 | RUN | 6x1:00/2:00 | 6:30/10:30 | Z3-Z4 | - ← לא בוצע",
            "2027-01-02 | REST | - | - | - | - ← 2.00 ק\"מ, 20:00 (לא תוכנן)",
            "2027-01-03 | WALK | 40 min | 10:00 | - | - ← עוד לא"
        ), text.lines().drop(1))
        assertTrue("להיזהר על הברך" in AiPlan.progress(plan, done, today, 169, notes = true, zone = ZoneOffset.UTC))
        val request = AiPlan.request(LocalDate.parse("2027-01-03"), block = false, update = true)
        assertTrue("השאר כל יום שעדיין מתאים" in request)
        assertFalse("השאר כל יום שעדיין מתאים" in AiPlan.request(LocalDate.parse("2027-01-03"), block = false))
    }

    @Test
    fun aPlanOfTheLastVersionIsStillRead() {
        val d = AiPlan.decode("2026-12-31 | WALK | 5 km | 9:30 | הליכה קלה, דופק עד 125\n2027-01-02 | RUN | 6x1:00/2:00 | - | 5 סבבים מספיקים")!!.days
        assertEquals("הליכה קלה, דופק עד 125", d[0].note)
        assertEquals("5 סבבים מספיקים", d[1].note)
        assertEquals(570, d[0].paceSec)
        assertNull(d[0].slowSec)
        assertEquals(AiDay.Rounds(6, 60, 120, 5, 5), d[1].rounds)
    }

    @Test
    fun remindersComeOnWorkoutDaysAndWhenThePlanEnds() {
        val p = found(answer)
        val eight = 8 * 60
        fun next(now: String) = p.nextReminder(LocalDateTime.parse(now), eight)?.toString()
        assertEquals("2026-12-31T08:00", next("2026-12-30T22:00"))
        assertEquals("2026-12-31T08:00", next("2026-12-31T07:59"))
        // The rest day has none.
        assertEquals("2027-01-02T08:00", next("2026-12-31T08:00"))
        assertEquals("2027-01-04T08:00", next("2027-01-03T09:00"))
        assertNull(next("2027-01-04T08:00"))
        assertNull(next("2027-02-01T08:00"))
        assertEquals(Reminder.Finished, p.reminderOn(LocalDate.parse("2027-01-04")))
        assertNull(p.reminderOn(LocalDate.parse("2027-01-01")))
        assertEquals(p.days[2], (p.reminderOn(LocalDate.parse("2027-01-02")) as Reminder.Workout).day)
    }

    @Test
    fun whatWasDone() {
        val p = found(answer)
        val full = TestData.workout(id = 1, distanceM = 4100.0, startTime = at("2026-12-31"))
        assertTrue(p.done(p.days[0], listOf(full), zone)!!.complete)
        assertFalse(p.done(p.days[0], listOf(full.copy(distanceM = 1200.0)), zone)!!.complete)
        assertNull(p.done(p.days[3], listOf(full), zone))
        // 6 rounds and the warm-up: 21 minutes.
        assertEquals(21 * 60_000L, p.days[2].targetMs)
        assertTrue(p.done(p.days[2], listOf(full.copy(startTime = at("2027-01-02"), durationMs = 20 * 60_000L)), zone)!!.complete)
        val report = AiPlan.report(p, listOf(full), LocalDate.parse("2027-01-03"), zone)
        assertTrue(report, report.contains("2026-12-31: הליכה · 5 ק\"מ · קצב 9:30 ← 4.10 ק\"מ, 30:00"))
        assertTrue(report, report.contains("2027-01-02: 6 × ריצה 1:00 / הליכה 2:00 ← לא בוצע"))
        assertFalse(report.contains("2027-01-03"))
        // The first workout is today and not done yet: nothing to report.
        assertEquals("", AiPlan.report(p, emptyList(), LocalDate.parse("2026-12-31"), zone))
    }

    @Test
    fun aPlanMuchLongerThanUsualIsNoticed() {
        // 3 walks of 5 km in each of the last 4 weeks: 15 km a week.
        val usual = (0 until 12).map { TestData.workout(id = it + 1L, distanceM = 5000.0, startTime = at("2026-12-29") - it * 56 * 3600_000L) }
        fun plan(km: Int) = found((0L until 6L).joinToString("\n") { "${today.plusDays(it)} | WALK | $km km | - |" } + "\n${today.plusDays(6)} | REST | - | - |")
        assertEquals(2.0, plan(5).againstUsual(usual, today, zone)!!, 0.01)
        assertEquals(1.2, plan(3).againstUsual(usual, today, zone)!!, 0.01)
        assertNull(plan(5).againstUsual(usual.take(2), today, zone))
        // Two days are not measured as a whole week each.
        assertTrue(found("2026-12-31 | WALK | 5 km | - |\n2027-01-02 | WALK | 5 km | - |").againstUsual(usual, today, zone)!! < 1)
    }

    @Test
    fun startsTodayOnlyWhenThereIsStillTime() {
        assertEquals("2026-12-30", AiPlan.firstDay(LocalDateTime.parse("2026-12-30T07:00"), false).toString())
        assertEquals("2026-12-31", AiPlan.firstDay(LocalDateTime.parse("2026-12-30T07:00"), true).toString())
        assertEquals("2026-12-31", AiPlan.firstDay(LocalDateTime.parse("2026-12-30T21:57"), false).toString())
    }

    @Test
    fun theRequestHasTheGoalsAndThePreferredDays() {
        val w = AiWishes(setOf(AiGoal.K5, AiGoal.HEALTH), setOf(DayOfWeek.THURSDAY, DayOfWeek.SUNDAY), "  מרוץ ב-20 במרץ\n\nבבוקר ")
        assertEquals(
            listOf("המטרות שלי: בריאות והרגשה טובה, ריצת 5 ק\"מ.", "חשוב לי: מרוץ ב-20 במרץ בבוקר", "ימים מועדפים לאימון: ראשון, חמישי."),
            w.lines(true)
        )
        assertEquals(2, w.lines(false).size)
        assertTrue(AiWishes().lines(true).isEmpty())
        val request = AiPlan.request(LocalDate.parse("2026-12-31"), w.days)
        assertTrue(request, request.contains("2026-12-31 (חמישי, יום אימון), 2027-01-01 (שישי), 2027-01-02 (שבת), 2027-01-03 (ראשון, יום אימון)"))
        assertTrue(request.contains("רק בימים שמסומנים"))
        assertEquals(Parsed.Nothing, AiPlan.parse(request, today))
        // Without preferred days, the request is as it was.
        assertFalse(AiPlan.request(LocalDate.parse("2026-12-31")).contains("(חמישי, יום אימון)"))
    }

    @Test
    fun aWorkoutOnAnotherDayIsNoticed() {
        val p = found(answer) // Workouts on Thursday, Saturday and Sunday.
        assertEquals(setOf(DayOfWeek.SATURDAY), AiWishes(days = setOf(DayOfWeek.THURSDAY, DayOfWeek.SUNDAY)).otherDays(p))
        assertTrue(AiWishes(days = DayOfWeek.entries.toSet()).otherDays(p).isEmpty())
        assertTrue(AiWishes().otherDays(p).isEmpty())
    }
}
