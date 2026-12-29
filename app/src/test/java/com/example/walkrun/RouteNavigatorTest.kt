package com.example.walkrun

import com.example.walkrun.data.PlannedRouteEntity
import com.example.walkrun.data.RouteGeometry
import com.example.walkrun.data.RouteNavigator
import com.example.walkrun.tracking.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

/** Navigation to a destination: the way follows the user, not the route chosen at the start. */
class RouteNavigatorTest {
    private val mLat = TestData.M_PER_DEG_LAT
    private val mLon = TestData.M_PER_DEG_LAT * cos(Math.toRadians(32.0))

    /** A point [north] and [east] meters from the start. */
    private fun at(north: Double, east: Double) = LatLon(32.0 + north / mLat, 34.8 + east / mLon)

    /** A line through the given corners, with a point every 10 m. */
    private fun path(vararg corners: Pair<Double, Double>): List<LatLon> {
        val out = mutableListOf(at(corners[0].first, corners[0].second))
        corners.toList().zipWithNext().forEach { (a, b) ->
            val n = (kotlin.math.hypot(b.first - a.first, b.second - a.second) / 10).toInt().coerceAtLeast(1)
            for (i in 1..n) out += at(a.first + (b.first - a.first) * i / n, a.second + (b.second - a.second) * i / n)
        }
        return out
    }

    private fun RouteNavigator.walk(points: List<LatLon>) = points.forEach { onLocation(it) }

    /** 600 m north, then 400 m east to the destination. */
    private val chosen = path(0.0 to 0.0, 600.0 to 0.0, 600.0 to 400.0)
    private val destination = at(600.0, 400.0)

    @Test
    fun onTheRouteNothingChanges() {
        val n = RouteNavigator(chosen, listOf(destination))
        n.walk(path(0.0 to 5.0, 300.0 to 5.0))
        assertFalse(n.offRoute)
        assertFalse(n.needsReroute)
        assertEquals(700.0, n.leftM, 5.0)
        assertEquals(0.3f, n.progress!!, 0.01f)
    }

    @Test
    fun oneBadLocationDoesNotAskForANewWay() {
        val n = RouteNavigator(chosen, listOf(destination))
        n.walk(path(0.0 to 0.0, 100.0 to 0.0))
        n.onLocation(at(110.0, 70.0))
        assertTrue(n.offRoute)
        assertFalse(n.needsReroute)
        n.onLocation(at(115.0, 0.0))
        assertFalse(n.offRoute)
    }

    @Test
    fun leavingTheRouteGivesANewWayToTheDestination() {
        val n = RouteNavigator(chosen, listOf(destination))
        n.walk(path(0.0 to 0.0, 200.0 to 0.0))
        // Turns east 400 m too early.
        n.walk(path(200.0 to 0.0, 200.0 to 100.0))
        assertTrue(n.needsReroute)
        val here = at(200.0, 100.0)
        assertEquals(listOf(here, destination), n.waypointsFrom(here))

        n.replacePath(path(200.0 to 100.0, 200.0 to 400.0, 600.0 to 400.0), here, walkedM = 300.0)
        assertFalse(n.offRoute)
        // The distance left is by the new way (300 + 400), not by the way chosen at the start.
        assertEquals(700.0, n.leftM, 5.0)
        assertEquals(0.3f, n.progress!!, 0.01f)
        assertEquals(1, n.turns.size)
        assertFalse(n.turns[0].right)

        n.walk(path(200.0 to 100.0, 200.0 to 400.0, 400.0 to 400.0))
        assertFalse(n.offRoute)
        assertEquals(200.0, n.leftM, 5.0)
        n.walk(path(400.0 to 400.0, 590.0 to 400.0))
        assertTrue(n.arrived)
        assertEquals(1f, n.progress!!, 0f)
    }

    @Test
    fun aStopThatWasReachedIsNotInTheNewWay() {
        val a = at(300.0, 0.0)
        val b = at(600.0, 0.0)
        val n = RouteNavigator(chosen, listOf(a, b, destination))
        n.walk(path(0.0 to 0.0, 350.0 to 0.0, 350.0 to 100.0))
        assertTrue(n.needsReroute)
        assertEquals(listOf(b, destination), n.targets)
    }

    @Test
    fun aStopReachedOnAnotherStreetCounts() {
        val stop = at(300.0, 60.0) // 60 m from the line.
        val n = RouteNavigator(chosen, listOf(stop, destination))
        n.walk(path(0.0 to 0.0, 250.0 to 0.0, 300.0 to 50.0))
        assertEquals(listOf(destination), n.targets)
    }

    @Test
    fun outAndBackKeepsTheTurningPointUntilItIsReached() {
        // 300 m north and back on the same street: every point is on the way out and on the way back.
        val far = at(300.0, 0.0)
        val home = at(0.0, 0.0)
        val n = RouteNavigator(path(0.0 to 0.0, 300.0 to 0.0, 0.0 to 0.0), listOf(far, home))
        n.walk(path(0.0 to 3.0, 150.0 to 3.0))
        assertFalse(n.arrived)
        assertEquals(450.0, n.leftM, 5.0)
        assertEquals(listOf(far, home), n.targets)
        n.walk(path(150.0 to 3.0, 300.0 to 3.0, 100.0 to 3.0))
        assertEquals(listOf(home), n.targets)
        assertEquals(100.0, n.leftM, 5.0)
        n.walk(path(100.0 to 3.0, 10.0 to 3.0))
        assertTrue(n.arrived)
    }

    @Test
    fun aLoopIsNotCutShort() {
        val loop = path(0.0 to 0.0, 500.0 to 0.0, 500.0 to 500.0, 0.0 to 500.0, 0.0 to 0.0)
        val stops = listOf(at(500.0, 0.0), at(500.0, 500.0), at(0.0, 500.0), at(0.0, 0.0))
        val n = RouteNavigator(loop, stops)
        n.walk(path(0.0 to 0.0, 200.0 to 0.0, 200.0 to 100.0))
        assertTrue(n.needsReroute)
        assertEquals(stops, n.targets)
    }

    @Test
    fun arrivingAtTheDestinationAnotherWay() {
        // The line ends 200 m from the destination point, and the user walks straight to it.
        val n = RouteNavigator(path(0.0 to 0.0, 300.0 to 0.0), listOf(at(300.0, 200.0)))
        n.walk(path(0.0 to 0.0, 100.0 to 0.0, 100.0 to 200.0, 290.0 to 200.0))
        assertTrue(n.arrived)
        assertFalse(n.needsReroute)
    }

    @Test
    fun aNewWayThatStartsFarFromTheUserIsJoined() {
        val n = RouteNavigator(chosen, listOf(destination))
        val here = at(200.0, 100.0)
        n.replacePath(path(260.0 to 100.0, 600.0 to 100.0, 600.0 to 400.0), here, 300.0)
        assertEquals(here, n.path.first())
        n.onLocation(here)
        assertFalse(n.offRoute)
        assertEquals(700.0, n.leftM, 5.0)
    }

    @Test
    fun routesSavedBeforeTheStopsWereKept() {
        fun saved(p: List<LatLon>) = PlannedRouteEntity(name = "x", pointsText = RouteGeometry.encode(p), lengthM = RouteGeometry.length(p))
        // To a destination: only the end.
        val there = saved(chosen).targets
        assertEquals(1, there.size)
        assertEquals(0.0, RouteGeometry.dist(destination, there[0]), 1.0)
        // A tour: points along it are kept, and it ends at the start.
        val tour = saved(path(0.0 to 0.0, 500.0 to 0.0, 500.0 to 500.0, 0.0 to 500.0, 0.0 to 0.0)).targets
        assertEquals(4, tour.size)
        assertEquals(0.0, RouteGeometry.dist(at(500.0, 500.0), tour[1]), 5.0)
        assertEquals(0.0, RouteGeometry.dist(at(0.0, 0.0), tour[3]), 1.0)
    }
}
