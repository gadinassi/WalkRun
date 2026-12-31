package com.example.walkrun

import com.example.walkrun.data.AiAdvice
import com.example.walkrun.data.AiAnswer
import com.example.walkrun.data.AiDay
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.report.Gemini
import com.example.walkrun.report.Gemini.Problem
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class GeminiTest {
    private val real = Gemini.http
    private val key = "AQ.test-key-0123456789_abc"
    private val today = LocalDate.parse("2026-12-31")
    @After fun back() { Gemini.http = real }

    private val models = """{"models":[
        {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent","countTokens"]},
        {"name":"models/gemini-3.6-flash","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.5-flash-lite","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-4-argon","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.9-flash-preview-11-2026","supportedGenerationMethods":["generateContent"]},
        {"name":"models/gemini-3.8-flash-live","supportedGenerationMethods":["bidiGenerateContent"]},
        {"name":"models/gemini-9-flash","supportedGenerationMethods":["bidiGenerateContent"]}]}"""

    private fun answer(text: String, finish: String = "STOP") = JSONObject().put("candidates", JSONArray().put(
        JSONObject().put("finishReason", finish).put("content", JSONObject().put("parts", JSONArray()
            .put(JSONObject().put("text", "thinking").put("thought", true)).put(JSONObject().put("text", text))))
    )).toString()

    private val plan = """{"summary":"**מצב טוב**, בסיס יציב.","good":["התמדה יפה"],"improve":["הקצב יורד בסוף"],"care":["לשתות מים",""],"days":[
        {"date":"2026-12-31","type":"WALK","km":5,"minutes":0,"repeats":0,"fast_part_seconds":0,"easy_part_seconds":0,"warmup_minutes":0,"cooldown_minutes":0,
         "fast_pace":"9:00","slow_pace":"10:00","zone_from":2,"zone_to":2,"report_every_km":1,"report_every_minutes":0,"note":"בוקר | קל"},
        {"date":"2027-01-01","type":"REST","km":0,"minutes":0,"repeats":0,"fast_part_seconds":0,"easy_part_seconds":0,"warmup_minutes":0,"cooldown_minutes":0,
         "fast_pace":"","slow_pace":"","zone_from":0,"zone_to":0,"report_every_km":0,"report_every_minutes":0,"note":""},
        {"date":"2027-01-02","type":"RUN","km":0,"minutes":0,"repeats":6,"fast_part_seconds":60,"easy_part_seconds":120,"warmup_minutes":6,"cooldown_minutes":5,
         "fast_pace":"6:30","slow_pace":"11:00","zone_from":3,"zone_to":4,"report_every_km":0,"report_every_minutes":5,"note":"לא מהר מדי"}]}"""

    @Test
    fun theNewestFlashIsAskedFirst() {
        assertEquals(listOf("models/gemini-3.8-flash", "models/gemini-3.6-flash", "models/gemini-3.5-flash-lite"), Gemini.pick(models))
        assertTrue(Gemini.pick("not json").isEmpty())
    }

    @Test
    fun theAnswerBecomesAPlan() = runBlocking {
        val calls = mutableListOf<String>()
        var sent = ""
        Gemini.http = Gemini.Http { path, k, body ->
            assertEquals(key, k)
            // The key is only in the header.
            assertFalse(key in path || key in body.orEmpty())
            calls += path
            if (body == null) 200 to models else { sent = body; 200 to answer(plan) }
        }
        val r = Gemini.ask(key, "שלום", AiAnswer.schema(false)) as Gemini.Reply.Text
        assertEquals("gemini-3.8-flash", r.model)
        assertEquals(listOf("models?pageSize=1000", "models/gemini-3.8-flash:generateContent"), calls)
        val body = JSONObject(sent)
        assertFalse(body.getBoolean("store"))
        assertEquals("application/json", body.getJSONObject("generationConfig").getString("responseMimeType"))
        val a = AiAnswer.parse(r.text, today, maxHr = 170)!!
        assertEquals(AiAdvice("מצב טוב, בסיס יציב.", listOf("התמדה יפה"), listOf("הקצב יורד בסוף"), listOf("לשתות מים")), a.advice)
        assertEquals(a.advice, AiAdvice.decode(a.advice!!.encode()))
        assertEquals(AiDay(today, WorkoutType.WALK, km = 5.0, paceSec = 540, note = "בוקר קל", slowSec = 600, pulse = AiDay.Pulse(102, 119), voice = AiDay.Voice(km = 1.0)), a.plan.days[0])
        assertTrue(a.plan.days[1].rest)
        assertEquals(AiDay.Rounds(6, 60, 120, 6, 5), a.plan.days[2].rounds)
        assertEquals(AiDay.Voice(minutes = 5), a.plan.days[2].voice)
    }

    @Test
    fun anUpdateAsksWhatChanged() {
        val names = { update: Boolean -> AiAnswer.schema(update).getJSONArray("required").let { a -> (0 until a.length()).map { a.getString(it) } } }
        assertTrue("changes" in names(true) && "days" in names(true))
        assertFalse("changes" in names(false))
        val o = JSONObject(plan).put("changes", JSONArray(listOf("קיצרתי את יום ראשון כי הדופק היה גבוה")))
        // Days before the update are left out.
        val a = AiAnswer.parse(o.toString(), LocalDate.parse("2027-01-01"), 170)!!
        assertEquals(listOf("קיצרתי את יום ראשון כי הדופק היה גבוה"), a.advice!!.changes)
        assertEquals(a.advice, AiAdvice.decode(a.advice!!.encode()))
        assertEquals(LocalDate.parse("2027-01-01"), a.plan.days.first().date)
        // An assessment that was saved before there were updates.
        assertEquals(emptyList<String>(), AiAdvice.decode("""{"summary":"a","good":["b"],"improve":[],"care":[]}""")!!.changes)
    }

    @Test
    fun anotherModelIsTriedWhenOneIsNotAvailable() = runBlocking {
        val asked = mutableListOf<String>()
        Gemini.http = Gemini.Http { path, _, body ->
            if (body == null) 200 to models else {
                asked += path
                if (asked.size == 1) 429 to """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"quota"}}""" else 200 to answer(plan)
            }
        }
        assertEquals("gemini-3.6-flash", (Gemini.ask(key, "x", AiAnswer.schema(false)) as Gemini.Reply.Text).model)
        Gemini.http = Gemini.Http { _, _, body -> if (body == null) 200 to models else 503 to "" }
        assertEquals(Gemini.Reply.Failed(Problem.BUSY), Gemini.ask(key, "x", AiAnswer.schema(false)))
    }

    @Test
    fun eachProblemHasItsReason() = runBlocking {
        suspend fun with(code: Int, text: String): Problem? { Gemini.http = Gemini.Http { _, _, _ -> code to text }; return Gemini.check(key) }
        assertEquals(Problem.KEY, with(400, """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT"}}"""))
        assertEquals(Problem.KEY, with(403, """{"error":{"code":403,"status":"PERMISSION_DENIED","message":"Your API key was reported as leaked."}}"""))
        assertEquals(Problem.REGION, with(400, """{"error":{"code":400,"message":"User location is not supported for the API use.","status":"FAILED_PRECONDITION"}}"""))
        assertEquals(Problem.QUOTA, with(429, ""))
        assertEquals(Problem.BUSY, with(500, "<html>"))
        assertNull(with(200, models))
        Gemini.http = Gemini.Http { _, _, _ -> throw IOException("no net") }
        assertEquals(Problem.OFFLINE, Gemini.check(key))
        // Copied with a part of the page: not sent at all.
        Gemini.http = Gemini.Http { _, _, _ -> error("must not be called") }
        assertEquals(Problem.KEY, Gemini.check("my key is\nabc"))
    }

    @Test
    fun anAnswerThatCannotBeUsed() = runBlocking {
        suspend fun ask(reply: String): Gemini.Reply { Gemini.http = Gemini.Http { _, _, body -> 200 to if (body == null) models else reply }; return Gemini.ask(key, "x", AiAnswer.schema(false)) }
        assertEquals(Gemini.Reply.Failed(Problem.UNREADABLE), ask(answer(plan.take(200), finish = "MAX_TOKENS")))
        assertEquals(Gemini.Reply.Failed(Problem.REFUSED), ask("""{"promptFeedback":{"blockReason":"SAFETY"}}"""))
        assertNull(AiAnswer.parse("{}", today, 170))
        assertNull(AiAnswer.parse("sorry", today, 170))
        // Only rest days, or days that have passed.
        assertNull(AiAnswer.parse("""{"summary":"a","days":[{"date":"2026-12-31","type":"REST"}]}""", today, 170))
        assertNull(AiAnswer.parse(plan, LocalDate.parse("2027-02-01"), 170))
        // Impossible values are left out, as in a pasted plan.
        val odd = AiAnswer.parse("""{"days":[{"date":"2026-12-31","type":"RUN","km":900,"fast_pace":"0:10","slow_pace":"x","zone_from":9,"report_every_km":500}]}""", today, 170)!!
        assertNull(odd.advice)
        assertEquals(AiDay(today, WorkoutType.RUN), odd.plan.days[0])
    }
}
