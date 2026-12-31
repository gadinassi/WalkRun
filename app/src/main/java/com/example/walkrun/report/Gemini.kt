package com.example.walkrun.report

import com.example.walkrun.util.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * A request to Gemini with the user's own key. The key goes only to Google, in a header, and is never written to a log.
 * The models change every few months, so the app asks which ones there are and takes the newest Flash.
 */
object Gemini {
    /** Where the user makes a key. */
    const val KEY_PAGE = "https://aistudio.google.com/apikey"
    const val TERMS_PAGE = "https://ai.google.dev/gemini-api/terms"
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/"
    private const val MAX_TRIES = 3
    /** A key with anything else in it was not copied right (and could not be sent in a header). */
    private val KEY = Regex("[A-Za-z0-9_.\\-]{20,200}")
    private val FLASH = Regex("models/gemini-(\\d+(?:\\.\\d+)?)-flash(-lite)?")

    enum class Problem {
        KEY, QUOTA, OFFLINE, BUSY, REGION, REFUSED, UNREADABLE, OTHER;

        val text: String
            get() = when (this) {
                KEY -> t("Google לא קיבלה את המפתח. בדוק שהעתקת את כולו, או צור מפתח חדש.", "Google did not accept the key. Check that you copied all of it, or make a new key.")
                QUOTA -> t("הגעת למכסת השימוש של המפתח. נסה שוב מאוחר יותר, או מחר.", "You reached the usage limit of the key. Try again later, or tomorrow.")
                OFFLINE -> t("אין חיבור לאינטרנט, או שהחיבור נקטע. נסה שוב.", "No internet, or the connection was lost. Try again.")
                BUSY -> t("Gemini עמוס כרגע. נסה שוב בעוד כמה דקות.", "Gemini is busy now. Try again in a few minutes.")
                REGION -> t("השימוש החינמי ב-Gemini לא זמין במקום שבו אתה נמצא. צריך מפתח של פרויקט עם חיוב.", "Free use of Gemini is not available where you are. It needs a key of a project with billing.")
                REFUSED -> t("Gemini לא ענה על הבקשה הזו. נסה לשנות את ההערה שכתבת ולשלוח שוב.", "Gemini did not answer this request. Try to change your note and send again.")
                UNREADABLE -> t("התשובה של Gemini הגיעה בלי תוכנית שאפשר לקרוא. נסה שוב.", "The answer of Gemini had no plan that can be read. Try again.")
                OTHER -> t("משהו השתבש בפנייה ל-Gemini. נסה שוב.", "Something went wrong with the request to Gemini. Try again.")
            }
    }

    sealed interface Reply {
        data class Text(val text: String, val model: String) : Reply
        data class Failed(val problem: Problem) : Reply
    }

    /** One call: the path after [BASE], the key, and the body (null = GET). Returns the status and the text. */
    fun interface Http { fun call(path: String, key: String, body: String?): Pair<Int, String> }

    /** Replaced in tests. */
    internal var http: Http = Http { path, key, body ->
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            c.setRequestProperty("x-goog-api-key", key)
            c.connectTimeout = 15_000
            // The answer is written before it is sent, and that can take a minute.
            c.readTimeout = if (body == null) 20_000 else 150_000
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            code to (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
        } finally {
            c.disconnect()
        }
    }

    /** Does the key work? It only reads the list of models: nothing about the user is sent. Null = yes. */
    suspend fun check(key: String): Problem? = when (val m = models(key)) {
        is Models.Failed -> m.problem
        is Models.Found -> if (m.names.isEmpty()) Problem.OTHER else null
    }

    /** Sends [prompt] and returns the answer as JSON in the form of [schema]. */
    suspend fun ask(key: String, prompt: String, schema: JSONObject): Reply {
        val names = when (val m = models(key)) {
            is Models.Failed -> return Reply.Failed(m.problem)
            is Models.Found -> m.names
        }
        val body = body(prompt, schema)
        var problem = Problem.OTHER
        // Each model has its own limit and its own load, so when one is not available the next is tried.
        for (name in names.take(MAX_TRIES)) {
            val (code, text) = call("$name:generateContent", key, body) ?: return Reply.Failed(Problem.OFFLINE)
            if (code == 200) return read(text)?.let { Reply.Text(it, name.removePrefix("models/")) } ?: Reply.Failed(if (blocked(text)) Problem.REFUSED else Problem.UNREADABLE)
            problem = problem(code, text)
            if (problem !in listOf(Problem.QUOTA, Problem.BUSY, Problem.OTHER)) break
        }
        return Reply.Failed(problem)
    }

    /** [store] false: Google is asked not to keep the request in the log of the project. */
    internal fun body(prompt: String, schema: JSONObject): String = JSONObject()
        .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("responseSchema", schema))
        .put("store", false)
        .toString()

    private sealed interface Models {
        data class Found(val names: List<String>) : Models
        data class Failed(val problem: Problem) : Models
    }

    private suspend fun models(key: String): Models {
        if (!KEY.matches(key)) return Models.Failed(Problem.KEY)
        val (code, text) = call("models?pageSize=1000", key, null) ?: return Models.Failed(Problem.OFFLINE)
        return if (code == 200) Models.Found(pick(text)) else Models.Failed(problem(code, text))
    }

    /** The two newest Flash models and then the newest Flash-Lite. Previews and special models are left out. */
    internal fun pick(json: String): List<String> {
        val all = runCatching { JSONObject(json).optJSONArray("models") }.getOrNull() ?: return emptyList()
        val found = (0 until all.length()).mapNotNull { all.optJSONObject(it) }.mapNotNull { m ->
            val name = m.optString("name")
            val (version, lite) = FLASH.matchEntire(name)?.destructured ?: return@mapNotNull null
            val methods = m.optJSONArray("supportedGenerationMethods")?.toString()
            if (methods != null && "generateContent" !in methods) null else Triple(name, version.toDouble(), lite.isNotEmpty())
        }.sortedByDescending { it.second }
        return found.filter { !it.third }.take(2).map { it.first } + found.filter { it.third }.take(MAX_TRIES).map { it.first }
    }

    private suspend fun call(path: String, key: String, body: String?): Pair<Int, String>? =
        try { runInterruptible(Dispatchers.IO) { http.call(path, key, body) } } catch (e: IOException) { null }

    /** The text of the answer, without the thoughts of the model. Null = there is none, or it was cut in the middle. */
    private fun read(json: String): String? = runCatching {
        val c = JSONObject(json).getJSONArray("candidates").getJSONObject(0)
        val parts = c.getJSONObject("content").getJSONArray("parts")
        (0 until parts.length()).map { parts.getJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
            .takeIf { it.isNotBlank() && c.optString("finishReason", "STOP") == "STOP" }
    }.getOrNull()

    private fun blocked(json: String): Boolean = runCatching {
        val o = JSONObject(json)
        o.optJSONObject("promptFeedback")?.has("blockReason") == true ||
            o.optJSONArray("candidates")?.optJSONObject(0)?.optString("finishReason") in listOf("SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "RECITATION")
    }.getOrDefault(false)

    internal fun problem(code: Int, text: String): Problem {
        val error = runCatching { JSONObject(text).optJSONObject("error") }.getOrNull()
        val about = "${error?.optString("message")} ${error?.optJSONArray("details")}".lowercase()
        return when {
            "location is not supported" in about -> Problem.REGION
            code == 429 -> Problem.QUOTA
            code == 401 || code == 403 || "api key" in about || "api_key" in about -> Problem.KEY
            code >= 500 -> Problem.BUSY
            else -> Problem.OTHER
        }
    }
}
