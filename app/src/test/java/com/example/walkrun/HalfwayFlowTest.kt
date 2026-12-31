package com.example.walkrun

import android.Manifest
import android.location.Location
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.example.walkrun.data.*
import com.example.walkrun.tracking.*
import com.example.walkrun.util.Lang
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.LocalDate

/** The real recording service on simulated walks: what is said in the middle of each kind of goal. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "iw-rIL", application = WalkRunApp::class)
class HalfwayFlowTest {
    private val app get() = ApplicationProvider.getApplicationContext<WalkRunApp>()
    private fun field(o: Any, n: String) = o.javaClass.getDeclaredField(n).apply { isAccessible = true }

    private fun walk(name: String, seconds: Int, program: String? = null, ghost: Long? = null, started: String, pace: Int = 600): List<String> {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)
        TrackingService.start(app, WorkoutType.WALK, ghost, program)
        val service = Robolectric.buildService(TrackingService::class.java, shadowOf(app).nextStartedService).create().startCommand(0, 1).get()
        val main = shadowOf(Looper.getMainLooper())
        val voice = field(service, "voice").get(service)
        @Suppress("UNCHECKED_CAST") val said = field(voice, "pending").get(voice) as MutableList<String>
        val end = System.currentTimeMillis() + 30_000
        while (said.none { started in it }) { main.idle(); Thread.sleep(20); if (System.currentTimeMillis() > end) fail("did not start: $said") }
        val onLocation = service.javaClass.getDeclaredMethod("onLocation", Location::class.java).apply { isAccessible = true }
        val out = mutableListOf<String>()
        var lat = 32.0
        fun collect(sec: Int) { said.forEach { out += "%d:%02d  %s".format(sec / 60, sec % 60, it) }; said.clear() }
        collect(0)
        for (s in 1..seconds) {
            val mps = 1000.0 / pace
            lat += mps / 111_195.0
            onLocation.invoke(service, Location("gps").apply { latitude = lat; longitude = 34.8; accuracy = 4f; speed = mps.toFloat(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos(); time = System.currentTimeMillis() })
            main.idleFor(Duration.ofSeconds(1))
            collect(s)
        }
        println("SHOTLOG-PROMPT $name"); out.forEach { println(it) }; println("SHOTLOG-END")
        assertEquals(name, if (name == "free") 0 else 1, out.count { "מחצית" in it })
        return out
    }
    private fun at(out: List<String>) = out.first { "מחצית" in it }.substringBefore(" ").split(":").let { it[0].toInt() * 60 + it[1].toInt() }

    @Test fun distance() {
        Lang.force(Lang.HE)
        val out = walk("distance", 1230, AiDay(LocalDate.now(), WorkoutType.WALK, km = 2.0).key, started = "התוכנית להיום")
        assertTrue(at(out) in 595..612)
        // Half of 2 km is also the point of the report of every km: it is told once, after the message.
        val i = out.indexOfFirst { "מחצית" in it }
        assertTrue("נשארו עוד 1.0 קילומטר" in out[i] && "עד עכשיו" in out[i + 1])
        assertEquals(1, out.count { "עד עכשיו 1.0" in it })
    }

    @Test fun time() {
        Lang.force(Lang.HE)
        val out = walk("time", 1270, AiDay(LocalDate.now(), WorkoutType.WALK, minutes = 20).key, started = "התוכנית להיום")
        assertTrue(at(out) in 598..604)
        assertTrue(out.any { "עברה מחצית הזמן. נשארו עוד 10 דקות." in it })
    }

    @Test fun beginnersPlan() {
        Lang.force(Lang.HE)
        val s = TrainingPlan.sessions.first()
        val total = s.warmupSec + s.repeats * s.runSec + (s.repeats - 1) * s.walkSec + s.cooldownSec
        val out = walk("plan", total + 20, s.key, started = "תוכנית אימונים")
        assertTrue("${at(out)} of $total", at(out) in total / 2 - 3..total / 2 + 30)
        assertTrue(out.any { "עברת את מחצית האימון" in it && "כולל" in it })
    }

    @Test fun routeAndRepeat() {
        Lang.force(Lang.HE)
        val line = (0..30).map { LatLon(32.0 + it * 50 / 111_195.0, 34.8) }
        val id = runBlocking { app.workouts.addPlannedRoute(PlannedRouteEntity(name = "לים", pointsText = RouteGeometry.encode(line), lengthM = 1500.0, targetsText = RouteGeometry.encode(listOf(line.last())), onStreets = false)) }
        val out = walk("route", 900, "route:$id", started = "האימון התחיל")
        assertTrue(at(out) in 440..460)
        assertTrue(out.any { "הגעת לסוף המסלול" in it })
    }

    /** No goal, no message. */
    @Test fun free() {
        Lang.force(Lang.HE)
        val out = walk("free", 1300, started = "האימון התחיל")
        assertTrue(out.any { "עד עכשיו" in it })
    }
}
