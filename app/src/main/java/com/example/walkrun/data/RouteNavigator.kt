package com.example.walkrun.data

import com.example.walkrun.tracking.LatLon

/**
 * Progress along a planned route toward its destination. Pure Kotlin: covered by unit tests.
 *
 * The way is not fixed: when the user leaves it, [needsReroute] turns true, and [replacePath] sets a new way
 * from where the user is, through the stops that were not reached yet, to the destination. From then on the
 * distance left, the turns and the progress follow the new way, not the one chosen at the start.
 *
 * [targets]: the points to pass after the start, in order. The last one is the destination.
 */
class RouteNavigator(path: List<LatLon>, targets: List<LatLon>) {
    companion object {
        /** Further than this from the line = left the route. */
        const val OFF_ROUTE_M = 40.0
        /** Locations in a row off the route before a new way is calculated (one bad GPS point is ignored). */
        const val OFF_FIXES = 3
        /** This close to the destination = arrived. */
        const val ARRIVED_M = 25.0
        /** This close to a stop = the stop was reached, also when the line passes on another street. */
        const val STOP_REACHED_M = 30.0
        /** A new way that starts further than this from the user gets a straight line to its start. */
        private const val JOIN_M = 15.0
    }

    var path: List<LatLon> = path
        private set
    var lengthM: Double = RouteGeometry.length(path)
        private set
    var turns: List<Turn> = RouteGeometry.turns(path)
        private set

    /** The stops not reached yet, then the destination. */
    var targets: List<LatLon> = targets
        private set
    private var targetsAlong: List<Double> = RouteGeometry.alongOf(path, targets)

    /** The furthest point reached along the current way, in meters from its start. */
    var alongM: Double = 0.0
        private set
    /** Walked before the current way was calculated. 0 = still on the way chosen at the start. */
    private var walkedBeforeM = 0.0
    private var index = 0
    private var offFixes = 0

    /** Distance from the line at the last location. */
    var offM: Double = 0.0
        private set
    val offRoute: Boolean get() = offFixes > 0
    val needsReroute: Boolean get() = !arrived && offFixes >= OFF_FIXES
    var arrived: Boolean = false
        private set

    /** Distance left to the destination along the current way. */
    val leftM: Double get() = if (arrived) 0.0 else (lengthM - alongM).coerceAtLeast(0.0)

    /** Part of the whole way done, 0..1. After a new way: what was walked, against that plus what is left. */
    val progress: Float?
        get() {
            if (arrived) return 1f
            val total = walkedBeforeM + lengthM
            return if (total <= 0) null else ((walkedBeforeM + alongM) / total).toFloat().coerceIn(0f, 1f)
        }

    fun onLocation(p: LatLon) {
        if (arrived) return
        val proj = RouteGeometry.project(path, p, index, expectedAlongM = alongM) ?: return
        while (targets.size > 1 && RouteGeometry.dist(p, targets.first()) <= STOP_REACHED_M) dropTarget()
        offM = proj.offM
        if (offM > OFF_ROUTE_M) {
            offFixes++
            // Reached the destination another way.
            if (targets.size == 1 && RouteGeometry.dist(p, targets.first()) <= ARRIVED_M) arrive()
            return
        }
        offFixes = 0
        // Progress only goes forward (a little GPS jitter back is ignored).
        if (proj.alongM >= alongM - 30) {
            alongM = maxOf(alongM, proj.alongM)
            index = proj.index
        }
        while (targets.size > 1 && targetsAlong.first() <= alongM) dropTarget()
        if (leftM <= ARRIVED_M) arrive()
    }

    /** The points for a new way: from [p], through the stops not reached yet, to the destination. */
    fun waypointsFrom(p: LatLon): List<LatLon> = listOf(p) + targets

    /** Follow [newPath] from now on. [from]: where the user is. [walkedM]: distance of the workout so far. */
    fun replacePath(newPath: List<LatLon>, from: LatLon, walkedM: Double) {
        if (newPath.size < 2) return
        // The server starts the way on the nearest street, which can be far (inside a park, for example).
        path = if (RouteGeometry.dist(from, newPath.first()) > JOIN_M) listOf(from) + newPath else newPath
        lengthM = RouteGeometry.length(path)
        turns = RouteGeometry.turns(path)
        targetsAlong = RouteGeometry.alongOf(path, targets)
        walkedBeforeM = walkedM
        alongM = 0.0
        index = 0
        offFixes = 0
        offM = 0.0
    }

    private fun dropTarget() {
        targets = targets.drop(1)
        targetsAlong = targetsAlong.drop(1)
    }

    private fun arrive() {
        arrived = true
        offFixes = 0
    }
}
