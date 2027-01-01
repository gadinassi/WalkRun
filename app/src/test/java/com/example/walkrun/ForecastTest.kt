package com.example.walkrun

import com.example.walkrun.data.AiDay
import com.example.walkrun.data.AiPlan
import com.example.walkrun.data.DayPart
import com.example.walkrun.data.Forecast
import com.example.walkrun.data.ForecastHour
import com.example.walkrun.data.Outdoor
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.report.PlanReminders
import com.example.walkrun.report.Weather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ForecastTest {
    private val day = LocalDate.parse("2027-01-03") // Sunday.
    private val now = LocalDateTime.parse("2027-01-02T20:00:00")

    /** A whole day of mild weather, changed by [change] for some of its hours. */
    private fun hours(date: LocalDate, change: (Int, ForecastHour) -> ForecastHour = { _, h -> h }) =
        (0..23).map { change(it, ForecastHour(date.atTime(it, 0), if (it in 11..15) 16.0 else 11.0, 10.0, 0.0, 1)) }

    private fun of(vararg h: List<ForecastHour>, at: LocalDateTime = now) = Forecast.of(h.toList().flatten(), at)

    private val storm = { _: Int, h: ForecastHour -> h.copy(code = 95, rainMm = 3.0) }

    @Test
    fun aMildDay() {
        val d = of(hours(day))[day]!!
        assertEquals(Outdoor.GOOD, d.level)
        assertEquals("⛅ 11 עד 16°", d.short)
        assertEquals("בוקר 11°; צהריים 16°; ערב 11°", d.line)
    }

    @Test
    fun rainInTheMorningOnly() {
        val d = of(hours(day) { h, x -> if (h in 6..12) x.copy(code = 61, rainMm = 0.6) else x })[day]!!
        assertEquals(Outdoor.GOOD, d.level)
        // 3 mm in the morning is rain, 1.2 mm at midday too.
        assertEquals(listOf(Outdoor.HARD, Outdoor.HARD, Outdoor.GOOD), d.parts.map { it.level })
        assertEquals("⛅ 11°, עדיף בערב (גשם בבוקר ובצהריים)", d.short)
        assertEquals("בוקר 11°, גשם, 3 מ\"מ; צהריים 16°, גשם, 1 מ\"מ; ערב 11°", d.line)
    }

    @Test
    fun aStormAllDay() {
        val d = of(hours(day, storm))[day]!!
        assertEquals(Outdoor.BAD, d.level)
        assertEquals("⚠️ סופת רעמים: לא מתאים לאימון בחוץ", d.short)
        assertTrue(d.line, d.line.endsWith("ערב 11°, סופת רעמים, 15 מ\"מ, לא מתאים. כל היום לא מתאים לאימון בחוץ"))
    }

    @Test
    fun heatOfSummer() {
        val d = of(hours(day) { h, x -> x.copy(feelsC = if (h in 6..8) 27.0 else if (h in 9..10) 29.0 else if (h < 16) 37.0 else 31.0) })[day]!!
        assertEquals("⛅ 27 עד 29°, עדיף בבוקר (חום כבד בצהריים)", d.short)
        assertEquals(Outdoor.HARD, d.parts.last().level)
        // At the hour of the workout, for the widget. At night: the best part of the day.
        assertEquals(listOf("⛅ 29°", "⚠️ חום כבד", "⛅ 31°", "⛅ 29°"), listOf(8, 12, 18, 23).map { d.at(it) })
    }

    @Test
    fun theOtherLimits() {
        fun level(change: (ForecastHour) -> ForecastHour) = of(hours(day) { _, h -> change(h) })[day]!!.let { it.level to it.reason }
        assertEquals(Outdoor.BAD to "רוח חזקה מאוד", level { it.copy(windKmh = 55.0) })
        assertEquals(Outdoor.HARD to "רוח חזקה", level { it.copy(windKmh = 38.0) })
        assertEquals(Outdoor.BAD to "גשם חזק", level { it.copy(rainMm = 2.0, code = 63) })
        assertEquals(Outdoor.HARD to "שלג", level { it.copy(code = 71) })
        assertEquals(Outdoor.HARD to "קר מאוד", level { it.copy(feelsC = -3.0) })
    }

    @Test
    fun todayHasOnlyWhatIsLeft() {
        val f = of(hours(day, storm), hours(day.plusDays(1)).take(8), at = day.atTime(17, 20))
        assertEquals(listOf(DayPart.EVENING), f[day]!!.parts.map { it.part })
        // Two hours of the morning are not enough to say something about it.
        assertNull(f[day.plusDays(1)])
        assertNull(of(hours(day), at = day.atTime(21, 30))[day])
    }

    @Test
    fun readsTheAnswerOfTheService() {
        fun e(time: String, temp: Double, one: String?, six: String?) = """{"time":"$time","data":{"instant":{"details":{"air_temperature":$temp,"relative_humidity":50.0,"wind_speed":2.0}}""" +
            (one?.let { ""","next_1_hours":{"summary":{"symbol_code":"$it"},"details":{"precipitation_amount":0.5}}""" } ?: "") +
            (six?.let { ""","next_6_hours":{"summary":{"symbol_code":"$it"},"details":{"precipitation_amount":12.0}}""" } ?: "") + "}}"
        val json = """{"properties":{"timeseries":[${listOf(
            e("2027-01-03T04:00:00Z", 10.0, "lightrain", "rain"), e("2027-01-03T05:00:00Z", 10.0, "fair_day", "rain"),
            e("2027-01-03T06:00:00Z", 10.0, null, "heavyrainandthunder"), e("2027-01-03T12:00:00Z", 16.0, null, "cloudy"), e("2027-01-03T18:00:00Z", 10.0, null, null)
        ).joinToString(",")}]}}"""
        val h = Weather.hours(json, ZoneId.of("Asia/Jerusalem"))
        assertEquals(14, h.size)
        assertEquals("2027-01-03T06:00", h[0].time.toString()) // Two hours ahead of UTC.
        assertEquals(listOf(61, 1), h.take(2).map { it.code })
        assertEquals(0.5, h[0].rainMm, 0.0)
        // Six hours: the rain is spread, and the temperature goes up between the readings.
        assertEquals(List(6) { 95 }, h.drop(2).take(6).map { it.code })
        assertEquals(12.0, h.drop(2).take(6).sumOf { it.rainMm }, 0.001)
        assertTrue(h[5].feelsC > h[2].feelsC && h[5].feelsC < h[8].feelsC)
        assertTrue(Weather.hours("{}", ZoneId.of("UTC")).isEmpty())
        val d = Forecast.of(h, now)[day]!!
        assertEquals(listOf(Outdoor.BAD, Outdoor.BAD), d.parts.take(2).map { it.level })
    }

    private val plan = AiPlan(listOf(
        AiDay(day, WorkoutType.WALK, km = 5.0, note = "קל"), AiDay(day.plusDays(1), null), AiDay(day.plusDays(2), WorkoutType.RUN, minutes = 30),
        AiDay(day.plusDays(3), null), AiDay(day.plusDays(4), null)
    ))

    @Test
    fun movesAWorkoutToABetterDay() {
        val rain = { _: Int, h: ForecastHour -> h.copy(code = 61, rainMm = 0.5) }
        // Monday rains a little, Wednesday and Thursday are good.
        val f = of(hours(day, storm), hours(day.plusDays(1), rain), hours(day.plusDays(2)), hours(day.plusDays(3)), hours(day.plusDays(4)))
        assertEquals(day.plusDays(3), plan.betterDay(plan.days[0], f, emptySet(), day)!!.date)
        assertEquals(day.plusDays(4), plan.betterDay(plan.days[0], f, setOf(DayOfWeek.THURSDAY), day)!!.date)
        // Days without a forecast, and days that have passed, are not offered.
        assertNull(plan.betterDay(plan.days[0], of(hours(day, storm)), emptySet(), day))
        assertEquals(day.plusDays(4), plan.betterDay(plan.days[2], f, emptySet(), day.plusDays(4))!!.date)
        val moved = plan.swap(plan.days[0], plan.days[3])
        assertEquals(plan.days.map { it.date }, moved.days.map { it.date })
        assertTrue(moved.days[0].rest)
        assertEquals("הליכה · 5 ק\"מ", moved.days[3].summary)
        assertEquals("קל", moved.days[3].note)
        assertEquals(moved, AiPlan.decode(moved.encode()))
    }

    @Test
    fun theRequestHasTheForecast() {
        val r = AiPlan.request(day, setOf(DayOfWeek.SUNDAY), of(hours(day, storm), hours(day.plusDays(1))))
        assertTrue(r, r.contains("## תחזית מזג האוויר"))
        assertTrue(r, r.contains("2027-01-04 (שני): בוקר 11°; צהריים 16°; ערב 11°."))
        assertTrue(r.contains("אל תתכנן אימון בחוץ בזמן שמסומן") && r.contains("מותר להעביר את האימון ליום סמוך"))
        // The request is still not read as a plan.
        assertEquals(AiPlan.Companion.Parsed.Nothing, AiPlan.parse(r, day))
        assertFalse(AiPlan.request(day, setOf(DayOfWeek.SUNDAY)).contains("מזג"))
    }

    @Test
    fun theReminder() {
        val d = plan.days[0]
        assertEquals("היום: הליכה · 5 ק\"מ" to "קל", PlanReminders.text(d, null))
        assertEquals("היום: הליכה · 5 ק\"מ" to "קל\n⛅ 11 עד 16°", PlanReminders.text(d, of(hours(day))[day]))
        assertEquals("לחיצה פותחת את האימון.", PlanReminders.text(d.copy(note = ""), null).second)
        val bad = PlanReminders.text(d, of(hours(day, storm))[day])
        assertEquals("⚠️ סופת רעמים היום, עדיף לדחות את האימון", bad.first)
        assertTrue(bad.second.startsWith("בתוכנית: הליכה · 5 ק\"מ."))
    }
}
