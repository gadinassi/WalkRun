package com.example.walkrun

import android.Manifest
import android.location.Location
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.example.walkrun.data.*
import com.example.walkrun.tracking.*
import com.example.walkrun.util.Lang
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.time.LocalDate

/** The real recording service on a simulated walk: what the voice says, and when. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w392dp-h850dp-xhdpi", application = WalkRunApp::class)
class LiveGuideTest {
    private val app get() = ApplicationProvider.getApplicationContext<WalkRunApp>()

    private fun field(o: Any, n: String) = o.javaClass.getDeclaredField(n).apply { isAccessible = true }

    /** [pace]: seconds per km at a second of the workout; [pulse]: heart rate. Returns "m:ss text". */
    private fun walk(day: AiDay, seconds: Int, name: String, shotAt: List<Int>, pace: (Int) -> Int, pulse: (Int) -> Int?): List<String> {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)
        TrackingService.start(app, day.type!!, null, day.key)
        val service = Robolectric.buildService(TrackingService::class.java, shadowOf(app).nextStartedService).create().startCommand(0, 1).get()
        val main = shadowOf(Looper.getMainLooper())
        val voice = field(service, "voice").get(service)
        @Suppress("UNCHECKED_CAST") val said = field(voice, "pending").get(voice) as MutableList<String>
        val end = System.currentTimeMillis() + 30_000
        while (said.none { "התוכנית להיום" in it || "Today's plan" in it }) { main.idle(); Thread.sleep(20); if (System.currentTimeMillis() > end) fail("did not start: $said") }
        val onLocation = service.javaClass.getDeclaredMethod("onLocation", Location::class.java).apply { isAccessible = true }
        val out = mutableListOf<String>()
        var lat = 32.0
        fun collect(sec: Int) { said.forEach { out += "%d:%02d  %s".format(sec / 60, sec % 60, it) }; said.clear() }
        collect(0)
        for (s in 1..seconds) {
            val mps = 1000.0 / pace(s)
            lat += mps / 111_195.0
            pulse(s)?.let { HeartRateHub.update(it, "test") }
            onLocation.invoke(service, Location("gps").apply { latitude = lat; longitude = 34.8; accuracy = 4f; speed = mps.toFloat(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos(); time = System.currentTimeMillis() })
            main.idleFor(Duration.ofSeconds(1))
            collect(s)
            if (s in shotAt) {
                captureRoboImage("shots/${name}_$s.png") {
                    com.example.walkrun.ui.WalkRunTheme(if (name.endsWith("dark")) ThemeMode.DARK else ThemeMode.LIGHT) {
                        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides if (Lang.isHebrew) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr) {
                            androidx.compose.material3.Surface { com.example.walkrun.ui.RecordScreen(false) {} }
                        }
                    }
                }
            }
        }
        println("SHOTLOG-PROMPT $name"); out.forEach { println(it) }; println("SHOTLOG-END")
        return out
    }

    @Test fun steadyWalk() {
        Lang.force(Lang.HE)
        runBlocking { app.settings.saveProfile(UserProfile(170, 80.0, LocalDate.now().minusYears(51), Sex.MALE)) }
        val day = AiDay(LocalDate.now(), WorkoutType.WALK, km = 2.0, paceSec = 540, slowSec = 600, pulse = AiDay.Pulse(101, 118), voice = AiDay.Voice(km = 0.5))
        // As planned, then too fast with a high heart rate, back to the plan, and then slow.
        val out = walk(day, 1330, "live_walk", listOf(200, 430, 900),
            pace = { when { it < 300 -> 570; it < 480 -> 470; it < 800 -> 575; it < 1000 -> 680; else -> 560 } },
            pulse = { when { it < 300 -> 108; it < 480 -> 127; it < 800 -> 112; else -> 104 } })
        assertTrue(out.any { "הקצב: בין" in it && "דופק בין 101 ל-118" in it })
        assertTrue(out.any { "מהר מהתוכנית" in it && it.startsWith("5:") })
        assertTrue(out.any { "והדופק 127, גבוה" in it })
        assertTrue(out.any { "הקצב טוב" in it })
        assertTrue(out.any { "לאט מהתוכנית" in it })
        assertTrue(out.any { "השלמת את התוכנית" in it })
        // The plan asked for a report every half km, although the settings say every km.
        assertEquals(4, out.count { "עד עכשיו" in it })
        assertTrue(out.size < 30)
    }

    @Test fun rounds() {
        Lang.force(Lang.HE)
        val day = AiDay(LocalDate.now(), WorkoutType.RUN, rounds = AiDay.Rounds(3, 120, 90, 5, 2), paceSec = 390, slowSec = 660, pulse = AiDay.Pulse(119, 153), voice = AiDay.Voice(minutes = 5))
        val out = walk(day, 900, "live_rounds", listOf(390),
            // The second fast part is too slow, and the second easy part is too fast.
            pace = { s -> val p = day.intervals()!!.at(s * 1000L); when { p.work && p.round == 2 -> 470; p.work -> 392; p.round == 2 && !p.cooldown -> 540; else -> 680 } },
            pulse = { null })
        assertTrue(out.any { "סבב 1 מתוך 3" in it && "בקצב של" in it })
        assertTrue(out.any { "לאט מהתוכנית" in it })
        assertTrue(out.any { "סיימת את כל הסבבים" in it })
    }

    private fun siteShot(lang: String, name: String) {
        Lang.force(lang)
        val day = AiDay(LocalDate.now(), WorkoutType.RUN, rounds = AiDay.Rounds(6, 120, 90, 5, 5), paceSec = 390, slowSec = 660, pulse = AiDay.Pulse(119, 153), voice = AiDay.Voice(km = 1.0))
        walk(day, 590, name, listOf(584), pace = { s -> val p = day.intervals()!!.at(s * 1000L); if (p.work) 392 else 680 }, pulse = { s -> if (s < 300) 112 else 141 })
    }
    @Test @Config(qualifiers = "iw-rIL-w392dp-h790dp-xhdpi") fun siteHe() = siteShot(Lang.HE, "live_he")
    @Test @Config(qualifiers = "en-rUS-w392dp-h790dp-xhdpi") fun siteEn() = siteShot(Lang.EN, "live_en")

    /** With the guidance off, a plan is as it was before. */
    @Test fun off() {
        Lang.force(Lang.HE)
        runBlocking { app.settings.setAiGuide(false) }
        val day = AiDay(LocalDate.now(), WorkoutType.WALK, km = 2.0, paceSec = 540, slowSec = 600, pulse = AiDay.Pulse(101, 118), voice = AiDay.Voice(km = 0.5))
        val out = walk(day, 700, "live_off", emptyList(), pace = { 440 }, pulse = { 130 })
        assertTrue(out.none { "מהתוכנית" in it })
        assertEquals(1, out.count { "עד עכשיו" in it })
    }
}
