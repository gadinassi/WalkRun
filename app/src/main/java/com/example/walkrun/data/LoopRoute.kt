package com.example.walkrun.data

import com.example.walkrun.tracking.LatLon
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A round route of about [targetM] from [start]: three points on a circle that passes through the start,
 * joined along streets and paths (RouteSnapper), with the circle size corrected until the length fits.
 */
object LoopRoute {
    /** Streets are longer than the circle: start with a circle a bit smaller than the target. */
    private const val DETOUR = 1.25

    /** The point [meters] from [from] in direction [bearingDeg] (0 = north, 90 = east). */
    fun offset(from: LatLon, meters: Double, bearingDeg: Double): LatLon {
        val b = bearingDeg * PI / 180
        val dLat = meters * cos(b) / 111_320.0
        val dLon = meters * sin(b) / (111_320.0 * cos(from.lat * PI / 180))
        return LatLon(from.lat + dLat, from.lon + dLon)
    }

    /** The 3 turn points of a circle of radius [r] that passes through [start], centered toward [bearing]. */
    fun waypoints(start: LatLon, r: Double, bearing: Double): List<LatLon> {
        val center = offset(start, r, bearing)
        // On the circle, the start is at bearing+180 seen from the center; go around in 4 quarters.
        return listOf(90.0, 180.0, 270.0).map { a -> offset(center, r, bearing + 180 + a) }
    }

    data class Result(val waypoints: List<LatLon>, val path: List<LatLon>, val lengthM: Double)

    /**
     * Null when the routing server cannot be reached. [route] joins the points along streets
     * (RouteSnapper.route in the app; a stand-in in tests).
     */
    suspend fun build(
        start: LatLon, targetM: Double, bearing: Double,
        route: suspend (List<LatLon>) -> List<LatLon>? = { RouteSnapper.route(it) }
    ): Result? {
        var r = targetM / (2 * PI) / DETOUR
        var best: Result? = null
        repeat(4) {
            val wp = listOf(start) + waypoints(start, r, bearing)
            val path = route(wp + start) ?: return best
            val len = RouteGeometry.length(path)
            val res = Result(wp, path, len)
            if (best == null || abs(len - targetM) < abs(best!!.lengthM - targetM)) best = res
            if (abs(len - targetM) <= targetM * 0.08 || len <= 0) return best
            r *= targetM / len
        }
        return best
    }
}
