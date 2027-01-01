package com.example.walkrun.data

import com.example.walkrun.report.Weather
import com.example.walkrun.util.t
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.roundToInt

/** One hour of the forecast, in the time of the phone. */
data class ForecastHour(val time: LocalDateTime, val feelsC: Double, val windKmh: Double, val rainMm: Double, val code: Int)

/** Is it fit for a workout outside? */
enum class Outdoor { GOOD, HARD, BAD }

enum class DayPart(val from: Int, val until: Int) {
    MORNING(6, 11), NOON(11, 16), EVENING(16, 21);

    val label: String get() = when (this) { MORNING -> t("בוקר", "Morning"); NOON -> t("צהריים", "Midday"); EVENING -> t("ערב", "Evening") }
    val inIt: String get() = when (this) { MORNING -> t("בבוקר", "in the morning"); NOON -> t("בצהריים", "at midday"); EVENING -> t("בערב", "in the evening") }
}

/** The weather of a part of a day. [reason]: why it is not [Outdoor.GOOD]. */
data class PartWeather(val part: DayPart, val minC: Int, val maxC: Int, val rainMm: Double, val code: Int, val level: Outdoor, val reason: String?) {
    companion object {
        /** The limits are a cautious choice for this app, not an official warning. The heat limits are those of the voice warning at the start. */
        fun of(part: DayPart, hours: List<ForecastHour>): PartWeather {
            val min = hours.minOf { it.feelsC }
            val max = hours.maxOf { it.feelsC }
            val wind = hours.maxOf { it.windKmh }
            val rain = hours.sumOf { it.rainMm }
            val codes = hours.map { it.code }
            val snow = codes.any { it in 71..77 || it in 85..86 }
            val (level, reason) = when {
                codes.any { it in 95..99 } -> Outdoor.BAD to t("סופת רעמים", "thunderstorm")
                codes.any { it == 75 || it == 86 } -> Outdoor.BAD to t("שלג כבד", "heavy snow")
                codes.any { it in 66..67 } -> Outdoor.BAD to t("גשם קפוא", "sleet")
                rain >= 8 || hours.any { it.rainMm >= 4 } -> Outdoor.BAD to t("גשם חזק", "heavy rain")
                wind >= 50 -> Outdoor.BAD to t("רוח חזקה מאוד", "very strong wind")
                max >= 35 -> Outdoor.BAD to t("חום כבד", "extreme heat")
                max <= -15 -> Outdoor.BAD to t("קור קיצוני", "extreme cold")
                snow -> Outdoor.HARD to t("שלג", "snow")
                rain >= 1 -> Outdoor.HARD to t("גשם", "rain")
                wind >= 35 -> Outdoor.HARD to t("רוח חזקה", "strong wind")
                max >= 30 -> Outdoor.HARD to t("חם", "hot")
                max <= 0 -> Outdoor.HARD to t("קר מאוד", "very cold")
                else -> Outdoor.GOOD to null
            }
            // The sky that says the most: the highest code is the worst weather.
            return PartWeather(part, min.roundToInt(), max.roundToInt(), rain, codes.max(), level, reason)
        }
    }
}

data class DayForecast(val date: LocalDate, val parts: List<PartWeather>) {
    /** The best that the day offers: one good part is enough for a workout. */
    val level: Outdoor get() = parts.minOf { it.level }

    private val best: List<PartWeather> get() = parts.filter { it.level == level }

    /** The main reason of a day that is not good. */
    val reason: String? get() = best.mapNotNull { it.reason }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

    /** The better part of the day as one symbol, for the chart of the week. */
    val icon: String get() = if (level == Outdoor.BAD) "⚠️" else Weather.icon(best.first().code)

    /** For the plan and the reminder, for example "🌧️ 9 עד 14°, עדיף בערב (גשם בבוקר)". */
    val short: String
        get() {
            val temp = "${Weather.icon(best.first().code)} ${range(best.minOf { it.minC }, best.maxOf { it.maxC })}"
            val others = parts - best.toSet()
            return when {
                level == Outdoor.BAD -> t("⚠️ ${reason}: לא מתאים לאימון בחוץ", "⚠️ ${reason}: not fit for a workout outside")
                others.isNotEmpty() -> {
                    val worst = others.maxBy { it.level }
                    val why = others.filter { it.reason == worst.reason }.joinToString(t(" ו", " and ")) { it.part.inIt }
                    temp + t(", עדיף ", ", better ") + best.joinToString(t(" או ", " or ")) { it.part.inIt } + " (${worst.reason} $why)"
                }
                else -> temp + (reason?.let { ", $it" } ?: "")
            }
        }

    /** For the widget: the weather at the hour of the workout, for example "⛅ 18°", or what is not fit then: "⚠️ גשם חזק". */
    fun at(hour: Int): String {
        val p = parts.firstOrNull { hour in it.part.from until it.part.until } ?: best.first()
        return if (p.level == Outdoor.BAD) "⚠️ ${p.reason}" else "${Weather.icon(p.code)} ${p.maxC}°"
    }

    /** For the AI: each part of the day, and what is not fit. */
    val line: String
        get() = parts.joinToString("; ") { p ->
            listOfNotNull(
                "${p.part.label} ${range(p.minC, p.maxC)}", p.reason,
                p.rainMm.takeIf { it >= 0.5 }?.let { t("${it.roundToInt().coerceAtLeast(1)} מ\"מ", "${it.roundToInt().coerceAtLeast(1)} mm") },
                if (p.level == Outdoor.BAD) t("לא מתאים", "not fit") else null
            ).joinToString(", ")
        } + if (level == Outdoor.BAD) t(". כל היום לא מתאים לאימון בחוץ", ". The whole day is not fit for a workout outside") else ""

    private fun range(a: Int, b: Int) = if (a == b) "$a°" else t("$a עד $b°", "$a to $b°")
}

/** The forecast of the next days, by the parts of the day in which people train. */
data class Forecast(val days: Map<LocalDate, DayForecast>) {
    operator fun get(date: LocalDate): DayForecast? = days[date]

    companion object {
        /** Hours that have passed are left out, and so is a part that the forecast covers less than half of. */
        fun of(hours: List<ForecastHour>, now: LocalDateTime): Forecast {
            val from = now.withMinute(0).withSecond(0).withNano(0)
            return Forecast(hours.groupBy { it.time.toLocalDate() }.mapNotNull { (date, all) ->
                val parts = DayPart.entries.mapNotNull { part ->
                    val h = all.filter { it.time.hour in part.from until part.until }.distinctBy { it.time.hour }
                    val left = h.filter { it.time >= from }
                    if (h.size * 2 < part.until - part.from && date != now.toLocalDate() || left.isEmpty()) null else PartWeather.of(part, left)
                }
                if (parts.isEmpty()) null else date to DayForecast(date, parts)
            }.toMap())
        }
    }
}
