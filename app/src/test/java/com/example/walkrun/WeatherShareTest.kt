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
        assertTrue(t, t.endsWith("WalkRun"))
    }
}

class FeedbackTest {
    @Test
    fun bodyAddsDeviceInfoOnlyWhenAsked() {
        assertEquals("רעיון", com.example.walkrun.ui.Feedback.body("  רעיון \n", false))
        val b = com.example.walkrun.ui.Feedback.body("רעיון", true)
        assertTrue(b, b.startsWith("רעיון\n\n—\nWalkRun "))
    }
}
