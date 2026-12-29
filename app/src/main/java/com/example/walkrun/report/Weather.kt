package com.example.walkrun.report

import android.util.Log
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.util.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Weather from MET Norway (api.met.no, the Norwegian Meteorological Institute): free, worldwide,
 * commercial use allowed (CC BY 4.0, credit shown in Settings → About). Only the location rounded
 * to about 1 km is sent. MET asks for a User-Agent that names the app and a contact page.
 */
object Weather {
    private const val TAG = "Weather"
    private val USER_AGENT = "WalkRun/${com.example.walkrun.BuildConfig.VERSION_NAME} github.com/gadinassi/WalkRun"

    data class Now(val tempC: Double, val feelsC: Double, val humidity: Int, val windKmh: Double, val code: Int)

    /** Null when there is no internet or the answer is not readable. Never throws. */
    suspend fun current(lat: Double, lon: Double): Now? = at(lat, lon, System.currentTimeMillis())

    /**
     * Weather of the forecast hour nearest to [timeMs]. MET has no history: only times from about
     * the current hour on are available, so older times give null.
     */
    suspend fun at(lat: Double, lon: Double, timeMs: Long): Now? = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(
                String.format(
                    Locale.US, "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=%.2f&lon=%.2f", lat, lon
                )
            )
            val c = url.openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", USER_AGENT)
            c.connectTimeout = 8000
            c.readTimeout = 8000
            try {
                if (c.responseCode != 200) return@runCatching null
                parse(c.inputStream.bufferedReader().readText(), timeMs)
            } finally {
                c.disconnect()
            }
        }.onFailure { Log.w(TAG, "Weather failed", it) }.getOrNull()
    }

    /** The timeseries entry nearest to [timeMs], when it is within 90 minutes. */
    fun parse(json: String, timeMs: Long): Now? {
        val series = JSONObject(json).optJSONObject("properties")?.optJSONArray("timeseries") ?: return null
        var best: JSONObject? = null
        var bestDiff = Long.MAX_VALUE
        for (i in 0 until series.length()) {
            val e = series.getJSONObject(i)
            val t = java.time.Instant.parse(e.getString("time")).toEpochMilli()
            val d = kotlin.math.abs(t - timeMs)
            if (d < bestDiff) { bestDiff = d; best = e }
            if (t > timeMs + 3 * 3600_000L) break
        }
        if (best == null || bestDiff > 90 * 60_000L) return null
        val data = best.getJSONObject("data")
        val d = data.getJSONObject("instant").getJSONObject("details")
        val temp = d.getDouble("air_temperature")
        val rh = d.optDouble("relative_humidity", 50.0)
        val windMs = d.optDouble("wind_speed", 0.0)
        val symbol = (data.optJSONObject("next_1_hours") ?: data.optJSONObject("next_6_hours"))
            ?.optJSONObject("summary")?.optString("symbol_code")
        return Now(
            tempC = temp,
            feelsC = apparent(temp, rh, windMs),
            humidity = rh.roundToInt(),
            windKmh = windMs * 3.6,
            code = symbol?.let { wmoCode(it) } ?: -1
        )
    }

    /**
     * Felt temperature (Australian apparent temperature, Steadman): air temperature, humidity and wind.
     * Works for heat and for cold wind.
     */
    fun apparent(tempC: Double, rh: Double, windMs: Double): Double {
        val e = rh / 100.0 * 6.105 * kotlin.math.exp(17.27 * tempC / (237.7 + tempC))
        return tempC + 0.33 * e - 0.70 * windMs - 4.00
    }

    /**
     * MET symbol code (for example "partlycloudy_day", "lightrainshowersandthunder_night") to the WMO weather
     * code that the saved workouts and the icons use.
     */
    fun wmoCode(symbol: String): Int {
        val s = symbol.substringBefore('_')
        return when {
            "thunder" in s -> 95
            s == "clearsky" -> 0
            s == "fair" -> 1
            s == "partlycloudy" -> 2
            s == "cloudy" -> 3
            s == "fog" -> 45
            "sleet" in s -> 66
            "snowshowers" in s -> if (s.startsWith("heavy")) 86 else 85
            "snow" in s -> if (s.startsWith("light")) 71 else if (s.startsWith("heavy")) 75 else 73
            "rainshowers" in s -> if (s.startsWith("light")) 80 else if (s.startsWith("heavy")) 82 else 81
            "rain" in s -> if (s.startsWith("light")) 61 else if (s.startsWith("heavy")) 65 else 63
            else -> -1
        }
    }

    /** Spoken at the start when it is hot. Null = no warning. */
    fun heatWarning(n: Now): String? {
        val feels = n.feelsC.roundToInt()
        return when {
            feels >= 35 -> t(
                "אזהרת חום: מרגיש כמו $feels מעלות. עדיף לקצר את האימון, לשתות הרבה ולחפש צל.",
                "Heat warning: feels like $feels degrees. Better to shorten the workout, drink plenty and look for shade."
            )
            feels >= 30 -> t(
                "חם בחוץ: מרגיש כמו $feels מעלות. כדאי לקחת מים ולהוריד קצב.",
                "It's hot out: feels like $feels degrees. Take water and slow your pace."
            )
            else -> null
        }
    }

    fun description(code: Int): String = when (code) {
        0 -> t("בהיר", "Clear")
        1, 2 -> t("מעונן חלקית", "Partly cloudy")
        3 -> t("מעונן", "Cloudy")
        45, 48 -> t("ערפל", "Fog")
        in 51..57 -> t("טפטוף", "Drizzle")
        in 61..67, in 80..82 -> t("גשם", "Rain")
        in 71..77, 85, 86 -> t("שלג", "Snow")
        in 95..99 -> t("סופת רעמים", "Thunderstorm")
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
        val temp = w.tempC ?: return null // Not "t": that would hide the t() text function.
        val parts = mutableListOf("${w.weatherCode?.let { icon(it) } ?: "🌡️"} ${temp.roundToInt()}°")
        w.feelsC?.let { if ((it - temp).let { d -> d >= 2 || d <= -2 }) parts[0] += t(" (מורגש ${it.roundToInt()}°)", " (feels ${it.roundToInt()}°)") }
        w.weatherCode?.let { description(it) }?.takeIf { it.isNotEmpty() }?.let { parts += it }
        w.humidity?.let { parts += t("לחות $it%", "Humidity $it%") }
        w.windKmh?.let { parts += t("רוח ${it.roundToInt()} קמ\"ש", "Wind ${it.roundToInt()} km/h") }
        return parts.joinToString(" · ")
    }
}
