package com.example.walkrun.data

import com.example.walkrun.util.TimeText
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** The words that came with a plan: where the user stands, what is good, what to improve and what to watch. */
data class AiAdvice(
    val summary: String, val good: List<String> = emptyList(), val improve: List<String> = emptyList(), val care: List<String> = emptyList(),
    /** In an update of the plan: what changed in it, and why. */
    val changes: List<String> = emptyList()
) {
    fun encode(): String = JSONObject().put("summary", summary).put("good", JSONArray(good)).put("improve", JSONArray(improve)).put("care", JSONArray(care))
        .put("changes", JSONArray(changes)).toString()

    companion object {
        private const val MAX_ITEMS = 5
        private const val MAX_TEXT = 400

        fun decode(s: String?): AiAdvice? = s?.let { runCatching { of(JSONObject(it)) }.getOrNull() }

        internal fun of(o: JSONObject): AiAdvice? {
            fun list(name: String): List<String> = o.optJSONArray(name)?.let { a -> (0 until a.length()).map { clean(a.optString(it)) } }.orEmpty().filter { it.isNotEmpty() }.take(MAX_ITEMS)
            return AiAdvice(clean(o.optString("summary")), list("good"), list("improve"), list("care"), list("changes"))
                .takeIf { it.summary.isNotEmpty() || it.good.isNotEmpty() || it.improve.isNotEmpty() || it.care.isNotEmpty() || it.changes.isNotEmpty() }
        }

        /** Plain text: the marks of Markdown are not shown as they are. */
        private fun clean(s: String) = s.replace(Regex("[*`#]"), "").replace(Regex("\\s+"), " ").trim().take(MAX_TEXT)
    }
}

/**
 * The answer of Gemini to a request from the app. It is asked for in fields ([schema]), and each day goes through the same
 * checks as a plan that was pasted ([AiPlan.parseLine]).
 */
data class AiAnswer(val advice: AiAdvice?, val plan: AiPlan) {
    companion object {
        /** Null when there is no plan in it that can be used. */
        fun parse(json: String, today: LocalDate, maxHr: Int): AiAnswer? {
            val o = runCatching { JSONObject(json.substringAfter("```json").substringBefore("```").trim()) }.getOrNull() ?: return null
            val days = o.optJSONArray("days") ?: return null
            val lines = (0 until days.length()).mapNotNull { i -> days.optJSONObject(i)?.let { line(it) } }
            val plan = (AiPlan.parse(lines.joinToString("\n"), today, maxHr) as? AiPlan.Companion.Parsed.Found)?.plan ?: return null
            return AiAnswer(AiAdvice.of(o), plan)
        }

        /** One day in the format of a pasted plan. */
        private fun line(d: JSONObject): String {
            fun int(name: String) = d.optInt(name, 0)
            fun text(name: String) = if (d.isNull(name)) "" else d.optString(name).trim()
            val repeats = int("repeats")
            val work = int("fast_part_seconds")
            val easy = int("easy_part_seconds")
            val km = d.optDouble("km", 0.0).takeIf { !it.isNaN() } ?: 0.0
            val amount = when {
                repeats > 0 && work > 0 -> "${int("warmup_minutes").takeIf { it > 0 } ?: 5}+${repeats}x${TimeText.mmss(work)}/${TimeText.mmss(easy)}+${if (d.has("cooldown_minutes")) int("cooldown_minutes") else 5}"
                km > 0 -> "$km km"
                int("minutes") > 0 -> "${int("minutes")} min"
                else -> "-"
            }
            val pace = listOf("fast_pace", "slow_pace").map { text(it) }.filter { TimeText.parse(it) != null && ':' in it }.joinToString("-").ifEmpty { "-" }
            val zones = listOf(int("zone_from"), int("zone_to")).filter { it in 1..5 }
            val zone = if (zones.isEmpty()) "-" else "Z${zones.min()}-${zones.max()}"
            val voice = d.optDouble("report_every_km", 0.0).takeIf { it > 0 }?.let { "$it km" } ?: int("report_every_minutes").takeIf { it > 0 }?.let { "$it min" } ?: "-"
            val note = text("note").replace(Regex("[|\\s]+"), " ").trim()
            return listOf(text("date"), text("type"), amount, pace, zone, voice, note).joinToString(" | ")
        }

        /** The fields of the answer, in the schema format of the Gemini API. [update]: about the last workout and what changes in the plan. */
        fun schema(update: Boolean): JSONObject {
            fun field(type: String, about: String) = JSONObject().put("type", type).put("description", about)
            fun list(about: String) = field("ARRAY", about).put("items", JSONObject().put("type", "STRING"))
            val day = JSONObject()
                .put("date", field("STRING", "YYYY-MM-DD, one of the dates of the request"))
                .put("type", JSONObject().put("type", "STRING").put("enum", JSONArray(listOf("WALK", "RUN", "REST"))))
                .put("km", field("NUMBER", "The goal in km. 0 when the goal is minutes or rounds, or on a rest day"))
                .put("minutes", field("INTEGER", "The goal in minutes. 0 when the goal is km or rounds, or on a rest day"))
                .put("repeats", field("INTEGER", "Interval workout: number of rounds. 0 when it is not an interval workout"))
                .put("fast_part_seconds", field("INTEGER", "Interval workout: seconds of the fast part of a round, else 0"))
                .put("easy_part_seconds", field("INTEGER", "Interval workout: seconds of the easy part of a round, else 0"))
                .put("warmup_minutes", field("INTEGER", "Interval workout: minutes of warm-up, at least 5"))
                .put("cooldown_minutes", field("INTEGER", "Interval workout: minutes of cool-down"))
                .put("fast_pace", field("STRING", "m:ss per km. The fast end of the pace range; in an interval workout, the pace of the fast part. Empty on a rest day"))
                .put("slow_pace", field("STRING", "m:ss per km. The slow end of the pace range; in an interval workout, the pace of the easy part. Empty on a rest day"))
                .put("zone_from", field("INTEGER", "Lowest heart rate zone of the workout, 1 to 5 (1 = 50-60% of the maximum, 5 = 90-100%). 0 on a rest day"))
                .put("zone_to", field("INTEGER", "Highest heart rate zone of the workout, 1 to 5. 0 on a rest day"))
                .put("report_every_km", field("NUMBER", "How often the app tells the distance, time and pace by voice, in km. 0 when it is by minutes"))
                .put("report_every_minutes", field("INTEGER", "The same in minutes. 0 when it is by km"))
                .put("note", field("STRING", "One short tip for the day, up to 12 words"))
            val names = JSONArray(day.keys().asSequence().toList())
            val fields = JSONObject()
                .put("summary", field("STRING", if (update) "How the last workout went against the plan, in 1 to 3 short sentences" else "Where I stand, in 1 to 3 short sentences"))
                .put("good", list("What is good, 1 to 3 short sentences"))
                .put("improve", list("What to improve, 1 to 3 short sentences"))
                .put("care", list("Tips for health and injury prevention, 1 to 3 short sentences"))
            if (update) fields.put("changes", list("What you changed in the plan and why, 1 to 3 short sentences. Empty when nothing changed"))
            fields.put("days", field("ARRAY", "The plan, one item for each date").put("items", JSONObject().put("type", "OBJECT").put("properties", day).put("required", names)))
            return JSONObject().put("type", "OBJECT").put("properties", fields).put("required", JSONArray(fields.keys().asSequence().toList()))
        }
    }
}
