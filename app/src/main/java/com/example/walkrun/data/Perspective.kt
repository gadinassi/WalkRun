package com.example.walkrun.data

import com.example.walkrun.tracking.LatLon
import com.example.walkrun.util.t
import java.util.Locale
import kotlin.math.roundToInt

/** "In perspective": the totals against the moon, the earth, cities, the Eiffel Tower and pizza. Pure Kotlin. */
data class Perspective(
    val km: Double,
    val climbM: Double,
    val kcal: Double,
    /** The furthest city that the total distance reaches from home (a straight line), and how far it is. */
    val city: City?,
    val cityKm: Double
) {
    data class City(val he: String, val en: String, val at: LatLon) {
        val name: String get() = t(he, en)
    }

    val moonLeftKm: Double get() = (MOON_KM - km).coerceAtLeast(0.0)
    val earthPct: Double get() = km / EARTH_KM * 100
    val eiffelTowers: Double get() = climbM / EIFFEL_M
    val pizzaSlices: Double get() = kcal / PIZZA_SLICE_KCAL

    /** One line for each comparison. A comparison that is still too small is left out. */
    fun lines(): List<String> = buildList {
        val left = String.format(Locale.US, "%,d", moonLeftKm.roundToInt())
        add(
            if (moonLeftKm > 0) t("🌙 נשארו $left ק\"מ עד הירח", "🌙 $left km left to the moon")
            else t("🌙 הגעת עד הירח!", "🌙 You reached the moon!")
        )
        add(t("🌍 ${percent(earthPct)}% מהקפת כדור הארץ", "🌍 ${percent(earthPct)}% of a lap around the earth"))
        city?.let {
            val d = cityKm.roundToInt()
            add(t("🧭 מהבית היית מגיע עד ${it.name} ($d ק\"מ בקו אווירי)", "🧭 From home you would have reached ${it.name} ($d km in a straight line)"))
        }
        if (eiffelTowers >= 0.1) add(t("🗼 טיפסת ${one(eiffelTowers)} מגדלי אייפל", "🗼 You climbed ${one(eiffelTowers)} Eiffel Towers"))
        if (pizzaSlices >= 1) {
            val n = pizzaSlices.roundToInt()
            add(if (n == 1) t("🍕 שרפת משולש פיצה אחד", "🍕 You burned 1 pizza slice") else t("🍕 שרפת $n משולשי פיצה", "🍕 You burned $n pizza slices"))
        }
    }

    companion object {
        /** Average distance to the moon. */
        const val MOON_KM = 384_400.0
        const val EARTH_KM = 40_075.0
        /** With the antenna, since 2022. */
        const val EIFFEL_M = 330.0
        /** A slice of cheese pizza, about 107 g. */
        const val PIZZA_SLICE_KCAL = 285.0
        /** Workouts that start this close to each other start from the same place. */
        private const val SAME_PLACE_M = 300.0

        private fun one(v: Double) = String.format(Locale.US, "%.1f", v)
        private fun percent(v: Double) = String.format(Locale.US, if (v < 1) "%.2f" else "%.1f", v)

        /** [home] null = no city line. */
        fun of(km: Double, climbM: Double, kcal: Double, home: LatLon?): Perspective {
            val reached = home?.let { h ->
                CITIES.map { it to RouteGeometry.dist(h, it.at) / 1000 }
                    // Closer than this, it is the home town itself.
                    .filter { it.second in 3.0..km }
                    .maxByOrNull { it.second }
            }
            return Perspective(km, climbM, kcal, reached?.first, reached?.second ?: 0.0)
        }

        /** Home when it was not set on the route planner: the place where most of the workouts start. */
        fun usualStart(starts: List<LatLon>): LatLon? =
            starts.maxByOrNull { a -> starts.count { RouteGeometry.dist(a, it) <= SAME_PLACE_M } }

        private fun c(he: String, en: String, lat: Double, lon: Double) = City(he, en, LatLon(lat, lon))

        val CITIES = listOf(
            c("אילת", "Eilat", 29.557, 34.952), c("מצפה רמון", "Mitzpe Ramon", 30.610, 34.801), c("דימונה", "Dimona", 31.069, 35.033),
            c("ערד", "Arad", 31.261, 35.215), c("באר שבע", "Beersheba", 31.252, 34.791), c("אשקלון", "Ashkelon", 31.669, 34.574),
            c("אשדוד", "Ashdod", 31.804, 34.655), c("רחובות", "Rehovot", 31.893, 34.811), c("ירושלים", "Jerusalem", 31.778, 35.217),
            c("מודיעין", "Modi'in", 31.899, 35.010), c("ראשון לציון", "Rishon LeZion", 31.973, 34.790), c("תל אביב", "Tel Aviv", 32.080, 34.780),
            c("פתח תקווה", "Petah Tikva", 32.088, 34.886), c("הרצליה", "Herzliya", 32.166, 34.843), c("רעננה", "Ra'anana", 32.184, 34.871),
            c("כפר סבא", "Kfar Saba", 32.175, 34.907), c("נתניה", "Netanya", 32.329, 34.857), c("חדרה", "Hadera", 32.434, 34.919),
            c("זכרון יעקב", "Zikhron Ya'akov", 32.573, 34.952), c("עפולה", "Afula", 32.608, 35.289), c("נצרת", "Nazareth", 32.700, 35.297),
            c("חיפה", "Haifa", 32.794, 34.990), c("טבריה", "Tiberias", 32.794, 35.532), c("עכו", "Acre", 32.928, 35.082),
            c("צפת", "Safed", 32.965, 35.496), c("נהריה", "Nahariya", 33.006, 35.095), c("קריית שמונה", "Kiryat Shmona", 33.207, 35.570),
            c("לרנקה", "Larnaca", 34.917, 33.630), c("ניקוסיה", "Nicosia", 35.186, 33.382), c("קהיר", "Cairo", 30.044, 31.236),
            c("אנטליה", "Antalya", 36.897, 30.713), c("רודוס", "Rhodes", 36.434, 28.217), c("איסטנבול", "Istanbul", 41.008, 28.978),
            c("אתונה", "Athens", 37.984, 23.728), c("סלוניקי", "Thessaloniki", 40.640, 22.944), c("סופיה", "Sofia", 42.698, 23.322),
            c("בוקרשט", "Bucharest", 44.427, 26.103), c("טביליסי", "Tbilisi", 41.715, 44.827), c("בלגרד", "Belgrade", 44.787, 20.457),
            c("בודפשט", "Budapest", 47.498, 19.040), c("רומא", "Rome", 41.903, 12.496), c("וינה", "Vienna", 48.208, 16.374),
            c("פראג", "Prague", 50.075, 14.438), c("מילאנו", "Milan", 45.464, 9.190), c("ורשה", "Warsaw", 52.230, 21.012),
            c("מינכן", "Munich", 48.135, 11.582), c("ציריך", "Zurich", 47.377, 8.541), c("ברלין", "Berlin", 52.520, 13.405),
            c("ברצלונה", "Barcelona", 41.385, 2.173), c("קופנהגן", "Copenhagen", 55.676, 12.568), c("בריסל", "Brussels", 50.850, 4.352),
            c("פריז", "Paris", 48.857, 2.352), c("אמסטרדם", "Amsterdam", 52.368, 4.904), c("שטוקהולם", "Stockholm", 59.329, 18.069),
            c("לונדון", "London", 51.507, -0.128), c("מדריד", "Madrid", 40.417, -3.704), c("ליסבון", "Lisbon", 38.722, -9.139),
            c("דבלין", "Dublin", 53.350, -6.260), c("רייקיאוויק", "Reykjavik", 64.147, -21.943), c("דובאי", "Dubai", 25.205, 55.271),
            c("מומבאי", "Mumbai", 19.076, 72.878), c("דלהי", "Delhi", 28.614, 77.209), c("בנגקוק", "Bangkok", 13.756, 100.502),
            c("הונג קונג", "Hong Kong", 22.319, 114.169), c("סינגפור", "Singapore", 1.352, 103.820), c("סיאול", "Seoul", 37.567, 126.978),
            c("טוקיו", "Tokyo", 35.676, 139.650), c("ניירובי", "Nairobi", -1.292, 36.822), c("קייפטאון", "Cape Town", -33.925, 18.424),
            c("ניו יורק", "New York", 40.713, -74.006), c("טורונטו", "Toronto", 43.653, -79.383), c("מיאמי", "Miami", 25.762, -80.192),
            c("לוס אנג'לס", "Los Angeles", 34.052, -118.244), c("ריו דה ז'ניירו", "Rio de Janeiro", -22.907, -43.173),
            c("בואנוס איירס", "Buenos Aires", -34.604, -58.382), c("סידני", "Sydney", -33.869, 151.209), c("אוקלנד", "Auckland", -36.849, 174.763)
        )
    }
}
