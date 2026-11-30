package com.example.walkrun.data

import com.example.walkrun.tracking.LatLon
import java.util.Locale

/** A named place on the route planner (home, work, an address). Stored as "lat,lon|label". */
data class SavedPlace(val point: LatLon, val label: String) {
    fun encode(): String = String.format(Locale.US, "%.6f,%.6f", point.lat, point.lon) + "|" + label.replace("|", " ")

    companion object {
        fun decode(text: String?): SavedPlace? {
            if (text.isNullOrBlank()) return null
            val (pos, label) = text.split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            val p = RouteGeometry.decode(pos).firstOrNull() ?: return null
            return SavedPlace(p, label)
        }
    }
}
