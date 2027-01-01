package com.example.walkrun.report

import android.util.Log
import com.example.walkrun.data.Forecast
import com.example.walkrun.data.ForecastHour
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.util.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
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

    /** A place rounded to about 1 km, as it is sent. */
    data class Place(val lat: String, val lon: String) {
        companion object {
            fun of(lat: Double, lon: Double) = Place(String.format(Locale.US, "%.2f", lat), String.format(Locale.US, "%.2f", lon))
        }
    }

    /**
     * The forecast of about the next 9 days. The answer is kept until the time the service gives (Expires), as MET asks, or for [keep] ms.
     * Without internet, an answer of the last 12 hours is used. Null when there is none. Never throws.
     */
    suspend fun forecast(place: Place, cache: File, now: LocalDateTime = LocalDateTime.now(), keep: Long = 0): Forecast? = withContext(Dispatchers.IO) {
        val ms = System.currentTimeMillis()
        // The file: place, valid until, read at, last modified, and then the answer.
        val old = runCatching { cache.readText().split('\n', limit = 5) }.getOrNull()?.takeIf { it.size == 5 && it[0] == "$place" }
        fun read(json: String) = Forecast.of(hours(json, ZoneId.systemDefault()), now).takeIf { it.days.isNotEmpty() }
        fun save(until: Long, modified: String, json: String) = cache.writeText(listOf("$place", until, ms, modified, json).joinToString("\n"))
        runCatching {
            if (old != null && (ms < old[1].toLong() || ms - old[2].toLong() < keep)) return@runCatching read(old[4])
            val c = URL("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=${place.lat}&lon=${place.lon}").openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", USER_AGENT)
            if (old != null && old[3].isNotEmpty()) c.setRequestProperty("If-Modified-Since", old[3])
            c.connectTimeout = 6000
            c.readTimeout = 6000
            try {
                val until = c.getHeaderFieldDate("Expires", 0L).takeIf { it > ms } ?: (ms + 3_600_000L)
                when (c.responseCode) {
                    200 -> {
                        val json = c.inputStream.bufferedReader().readText()
                        read(json).also { if (it != null) save(until, c.getHeaderField("Last-Modified").orEmpty(), json) }
                    }
                    304 -> old?.let { save(until, it[3], it[4]); read(it[4]) }
                    else -> error("HTTP ${c.responseCode}")
                }
            } finally {
                c.disconnect()
            }
        }.onFailure { Log.w(TAG, "Forecast failed", it) }.getOrElse {
            runCatching { old?.takeIf { ms - it[2].toLong() < 12 * 3_600_000L }?.let { read(it[4]) } }.getOrNull()
        }
    }

    /**
     * The forecast hour by hour. The service gives each hour for about two days, and then every 6 hours: there the
     * temperature and the wind are filled between the two readings, and the rain is spread evenly.
     */
    fun hours(json: String, zone: ZoneId): List<ForecastHour> {
        val series = JSONObject(json).optJSONObject("properties")?.optJSONArray("timeseries") ?: return emptyList()
        class Entry(val at: Instant, val feels: Double, val wind: Double, val next1: Pair<Double, Int>?, val next6: Pair<Double, Int>?)
        fun period(data: JSONObject, name: String): Pair<Double, Int>? = data.optJSONObject(name)?.let { p ->
            (p.optJSONObject("details")?.optDouble("precipitation_amount", 0.0) ?: 0.0) to
                (p.optJSONObject("summary")?.optString("symbol_code")?.let { wmoCode(it) } ?: -1)
        }
        val entries = (0 until series.length()).map { i ->
            val e = series.getJSONObject(i)
            val data = e.getJSONObject("data")
            val d = data.getJSONObject("instant").getJSONObject("details")
            val wind = d.optDouble("wind_speed", 0.0)
            Entry(Instant.parse(e.getString("time")), apparent(d.getDouble("air_temperature"), d.optDouble("relative_humidity", 50.0), wind),
                wind * 3.6, period(data, "next_1_hours"), period(data, "next_6_hours"))
        }
        val out = mutableListOf<ForecastHour>()
        for ((a, b) in entries.zipWithNext()) {
            val steps = Duration.between(a.at, b.at).toHours().toInt().coerceIn(1, 12)
            for (h in 0 until steps) {
                val (rain, code) = when {
                    h == 0 && a.next1 != null -> a.next1
                    a.next6 != null && h < 6 -> a.next6.first / 6 to a.next6.second
                    else -> continue
                }
                val f = h.toDouble() / steps
                out += ForecastHour(a.at.plusSeconds(h * 3600L).atZone(zone).toLocalDateTime().truncatedTo(ChronoUnit.HOURS),
                    a.feels + (b.feels - a.feels) * f, a.wind + (b.wind - a.wind) * f, rain, code)
            }
        }
        return out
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
