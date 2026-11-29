package com.example.walkrun.report

import android.util.Log
import com.example.walkrun.data.WorkoutEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Current weather from Open-Meteo (free, no key). Only the location rounded to about 1 km is sent.
 */
object Weather {
    private const val TAG = "Weather"

    data class Now(val tempC: Double, val feelsC: Double, val humidity: Int, val windKmh: Double, val code: Int)

    /** Null when there is no internet or the answer is not readable. Never throws. */
    suspend fun current(lat: Double, lon: Double): Now? = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(
                String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f" +
                        "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code",
                    lat, lon
                )
            )
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            try {
                if (c.responseCode != 200) return@runCatching null
                parse(c.inputStream.bufferedReader().readText())
            } finally {
                c.disconnect()
            }
        }.onFailure { Log.w(TAG, "Weather failed", it) }.getOrNull()
    }

    /**
     * Weather at a past time, from the hourly history (Open-Meteo keeps about 3 months in this API).
     * Used for workouts saved without weather (no internet at the start, or before this feature).
     */
    suspend fun at(lat: Double, lon: Double, timeMs: Long): Now? = withContext(Dispatchers.IO) {
        runCatching {
            val day = java.time.Instant.ofEpochMilli(timeMs).atZone(java.time.ZoneOffset.UTC).toLocalDate()
            val url = URL(
                String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&timezone=GMT&timeformat=unixtime" +
                        "&hourly=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code" +
                        "&start_date=%s&end_date=%s",
                    lat, lon, day, day
                )
            )
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            try {
                if (c.responseCode != 200) return@runCatching null
                parseHourly(c.inputStream.bufferedReader().readText(), timeMs)
            } finally {
                c.disconnect()
            }
        }.onFailure { Log.w(TAG, "Weather history failed", it) }.getOrNull()
    }

    private fun parseHourly(json: String, timeMs: Long): Now? {
        val h = JSONObject(json).optJSONObject("hourly") ?: return null
        val times = h.getJSONArray("time")
        if (times.length() == 0) return null
        var best = 0
        for (i in 0 until times.length()) {
            if (kotlin.math.abs(times.getLong(i) * 1000 - timeMs) < kotlin.math.abs(times.getLong(best) * 1000 - timeMs)) best = i
        }
        fun d(name: String) = h.getJSONArray(name).optDouble(best, Double.NaN)
        val t = d("temperature_2m")
        if (t.isNaN()) return null
        return Now(t, d("apparent_temperature").takeIf { !it.isNaN() } ?: t, d("relative_humidity_2m").toInt(),
            d("wind_speed_10m"), d("weather_code").toInt())
    }

    fun parse(json: String): Now? {
        val cur = JSONObject(json).optJSONObject("current") ?: return null
        return Now(
            tempC = cur.getDouble("temperature_2m"),
            feelsC = cur.getDouble("apparent_temperature"),
            humidity = cur.getInt("relative_humidity_2m"),
            windKmh = cur.getDouble("wind_speed_10m"),
            code = cur.getInt("weather_code")
        )
    }

    /** Spoken at the start when it is hot. Null = no warning. */
    fun heatWarning(n: Now): String? {
        val feels = n.feelsC.roundToInt()
        return when {
            feels >= 35 -> "אזהרת חום: $feels מעלות מורגשות. עדיף לקצר את האימון, לשתות הרבה ולחפש צל."
            feels >= 30 -> "חם בחוץ: $feels מעלות מורגשות. קח מים והאט את הקצב."
            else -> null
        }
    }

    fun description(code: Int): String = when (code) {
        0 -> "בהיר"
        1, 2 -> "מעונן חלקית"
        3 -> "מעונן"
        45, 48 -> "ערפל"
        in 51..57 -> "טפטוף"
        in 61..67, in 80..82 -> "גשם"
        in 71..77, 85, 86 -> "שלג"
        in 95..99 -> "סופת רעמים"
        else -> ""
    }

    fun icon(code: Int): String = when (code) {
        0 -> "☀️"
        1, 2 -> "⛅"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..67, in 80..82 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"
        in 95..99 -> "⛈️"
        else -> "🌡️"
    }

    /** One line, for example "☀️ 27° (מורגש 29°) · לחות 60% · רוח 12 קמ\"ש". Null when there is no weather. */
    fun line(w: WorkoutEntity): String? {
        val t = w.tempC ?: return null
        val parts = mutableListOf("${w.weatherCode?.let { icon(it) } ?: "🌡️"} ${t.roundToInt()}°")
        w.feelsC?.let { if ((it - t).let { d -> d >= 2 || d <= -2 }) parts[0] += " (מורגש ${it.roundToInt()}°)" }
        w.weatherCode?.let { description(it) }?.takeIf { it.isNotEmpty() }?.let { parts += it }
        w.humidity?.let { parts += "לחות $it%" }
        w.windKmh?.let { parts += "רוח ${it.roundToInt()} קמ\"ש" }
        return parts.joinToString(" · ")
    }
}
