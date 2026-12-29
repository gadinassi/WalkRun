package com.example.walkrun.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.walkrun.tracking.LatLon
import com.example.walkrun.util.Geo
import com.example.walkrun.util.t
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** A route drawn by the user before the workout. [pointsText]: "lat,lon;lat,lon;...". */
@Entity(tableName = "planned_routes")
data class PlannedRouteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val pointsText: String,
    val lengthM: Double,
    val createdAt: Long = System.currentTimeMillis(),
    /** A pinned route stays at the top of the list. */
    val pinned: Boolean = false,
    /**
     * The points to pass after the start, in order: the stops, then the destination (in a loop: the start again).
     * A new way to the destination is calculated from them when the user leaves the route.
     * Empty = saved before version 1.1 (see [RouteGeometry.guessTargets]).
     */
    val targetsText: String = "",
    /** The line follows streets and paths (routing server). False = straight lines between the points. */
    val onStreets: Boolean = true
) {
    val points: List<LatLon> get() = RouteGeometry.decode(pointsText)
    val targets: List<LatLon> get() = RouteGeometry.decode(targetsText).ifEmpty { RouteGeometry.guessTargets(points) }
}

/** A turn on a planned route: where it is (meters from the start) and which way. */
data class Turn(val atM: Double, val angle: Double) {
    /** Positive angle = right (clockwise). */
    val right: Boolean get() = angle > 0

    val speech: String
        get() = when {
            abs(angle) >= 120 -> if (right) t("פונים חד ימינה", "Turn sharp right") else t("פונים חד שמאלה", "Turn sharp left")
            abs(angle) >= 60 -> if (right) t("פונים ימינה", "Turn right") else t("פונים שמאלה", "Turn left")
            else -> if (right) t("פונים קצת ימינה", "Turn slightly right") else t("פונים קצת שמאלה", "Turn slightly left")
        }
}

/** Geometry of planned routes. Pure Kotlin: covered by unit tests. */
object RouteGeometry {
    /** A heading change smaller than this is not a turn. */
    private const val MIN_TURN_DEG = 35.0
    /** Points closer than this are merged, before looking for turns (GPS-like noise in the path). */
    private const val SIMPLIFY_M = 12.0

    /** "lat,lon;lat,lon;..." with 6 decimals (about 10 cm). */
    fun encode(points: List<LatLon>): String =
        points.joinToString(";") { String.format(java.util.Locale.US, "%.6f,%.6f", it.lat, it.lon) }

    fun decode(text: String): List<LatLon> = text.split(';').mapNotNull { p ->
        val parts = p.split(',')
        val lat = parts.getOrNull(0)?.toDoubleOrNull() ?: return@mapNotNull null
        val lon = parts.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null
        LatLon(lat, lon)
    }

    fun dist(a: LatLon, b: LatLon) = Geo.distanceM(a.lat, a.lon, b.lat, b.lon)

    fun length(points: List<LatLon>): Double = points.zipWithNext().sumOf { (a, b) -> dist(a, b) }

    /** Compass bearing from [a] to [b], 0..360 (0 = north, 90 = east). */
    fun bearing(a: LatLon, b: LatLon): Double {
        val p1 = Math.toRadians(a.lat)
        val p2 = Math.toRadians(b.lat)
        val dl = Math.toRadians(b.lon - a.lon)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    /** Heading change from bearing [b1] to [b2], -180..180. Positive = right. */
    fun turnAngle(b1: Double, b2: Double): Double {
        var d = b2 - b1
        while (d > 180) d -= 360
        while (d < -180) d += 360
        return d
    }

    /** Turns along the route, with their distance from the start. */
    fun turns(points: List<LatLon>): List<Turn> {
        // Keep points at least SIMPLIFY_M apart, with their distance along the full route.
        val kept = mutableListOf<Pair<LatLon, Double>>()
        var along = 0.0
        points.forEachIndexed { i, p ->
            if (i > 0) along += dist(points[i - 1], p)
            if (kept.isEmpty() || dist(kept.last().first, p) >= SIMPLIFY_M || i == points.lastIndex) kept += p to along
        }
        val out = mutableListOf<Turn>()
        for (i in 1 until kept.size - 1) {
            val a = turnAngle(bearing(kept[i - 1].first, kept[i].first), bearing(kept[i].first, kept[i + 1].first))
            if (abs(a) >= MIN_TURN_DEG) out += Turn(kept[i].second, a)
        }
        return out
    }

    /**
     * The points to pass, for a route saved without them. A route that ends far from its start leads to a
     * destination: only its end matters. A route that comes back near its start is a tour: three points along it
     * are kept too, so that a new way does not cut the tour short and go straight back.
     */
    fun guessTargets(points: List<LatLon>): List<LatLon> {
        if (points.size < 2) return emptyList()
        val length = length(points)
        if (dist(points.first(), points.last()) > length * 0.25) return listOf(points.last())
        return listOf(0.25, 0.5, 0.75).map { pointAt(points, length * it) } + points.last()
    }

    /** The point [alongM] meters from the start of the route. */
    fun pointAt(points: List<LatLon>, alongM: Double): LatLon {
        var left = alongM
        for (i in 0 until points.size - 1) {
            val d = dist(points[i], points[i + 1])
            if (left <= d && d > 0) {
                val f = (left / d).coerceIn(0.0, 1.0)
                return LatLon(
                    points[i].lat + (points[i + 1].lat - points[i].lat) * f,
                    points[i].lon + (points[i + 1].lon - points[i].lon) * f
                )
            }
            left -= d
        }
        return points.last()
    }

    /**
     * Where each of [targets] is along the route, in meters from the start. They are passed in order, so each one is
     * searched after the one before it. The route can pass a target twice (out and back): the first time counts.
     */
    fun alongOf(points: List<LatLon>, targets: List<LatLon>): List<Double> {
        if (points.size < 2) return targets.map { 0.0 }
        val cum = cumulative(points)
        var from = 0.0
        return targets.map { target ->
            var bestOff = Double.MAX_VALUE
            var bestAlong = from
            for (i in 0 until points.size - 1) {
                if (cum[i + 1] < from) continue
                val (along, off) = onSegment(points, cum, i, target)
                if (off < bestOff - 5) { bestOff = off; bestAlong = maxOf(along, from) }
            }
            from = bestAlong
            bestAlong
        }
    }

    private fun cumulative(points: List<LatLon>): DoubleArray {
        val cum = DoubleArray(points.size)
        for (i in 1 until points.size) cum[i] = cum[i - 1] + dist(points[i - 1], points[i])
        return cum
    }

    /** The point of segment [i] nearest to [p]: its distance from the start of the route, and from [p]. */
    private fun onSegment(points: List<LatLon>, cum: DoubleArray, i: Int, p: LatLon): Pair<Double, Double> {
        val a = points[i]
        val b = points[i + 1]
        // Local flat projection (meters), good for short segments.
        val kx = 111_320.0 * cos(Math.toRadians(a.lat))
        val ky = 110_540.0
        val bx = (b.lon - a.lon) * kx
        val by = (b.lat - a.lat) * ky
        val px = (p.lon - a.lon) * kx
        val py = (p.lat - a.lat) * ky
        val len2 = bx * bx + by * by
        val t = if (len2 > 0) ((px * bx + py * by) / len2).coerceIn(0.0, 1.0) else 0.0
        val dx = px - t * bx
        val dy = py - t * by
        return (cum[i] + t * kotlin.math.sqrt(len2)) to kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /**
     * Where a position is on the route: distance along it and distance off it.
     * Searches near [fromIndex] first (the route can cross itself), so progress does not jump back.
     */
    data class Projection(val alongM: Double, val offM: Double, val index: Int)

    /**
     * [expectedAlongM]: the progress so far. A route that goes out and back on the same street passes every point
     * twice; the pass nearest to the expected progress is taken, so the progress does not jump to the way back.
     */
    fun project(
        points: List<LatLon>, p: LatLon, fromIndex: Int = 0, window: Int = 60, expectedAlongM: Double? = null
    ): Projection? {
        if (points.size < 2) return null
        val cum = cumulative(points)
        /** Extra "distance" for a place far from the expected progress. Going back costs more than going on. */
        fun penalty(along: Double): Double {
            val e = expectedAlongM ?: return 0.0
            return if (along >= e) (along - e) * 0.05 else (e - along) * 0.2
        }
        fun search(range: IntRange, weight: Double): Projection? {
            var best: Projection? = null
            var bestScore = Double.MAX_VALUE
            for (i in range) {
                val (along, off) = onSegment(points, cum, i, p)
                val score = off + weight * penalty(along)
                if (score < bestScore) { bestScore = score; best = Projection(along, off, i) }
            }
            return best
        }
        val start = (fromIndex - 2).coerceAtLeast(0)
        val end = (fromIndex + window).coerceAtMost(points.size - 1)
        val near = search(start until end, 1.0)
        if (near != null && near.offM <= 50) return near
        // Far from the expected part: search the whole route. The expected progress only decides between equal places.
        return search(0 until points.size - 1, 0.01)
    }
}
