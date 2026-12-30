package com.example.walkrun

import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.walkrun.data.*
import com.example.walkrun.report.AiCoach
import com.example.walkrun.util.Lang
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w392dp-h790dp-xhdpi", application = WalkRunApp::class)
class WeightFlowTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<WalkRunApp>()

    private fun flow(lang: String, name: String, stats: String, card: String, add: String, save: String, dark: Boolean) {
        Lang.force(lang)
        val today = LocalDate.now()
        runBlocking {
            app.settings.saveAccount(Account("Gadi", "local"))
            app.settings.saveDisplay(DisplaySettings(theme = if (dark) ThemeMode.DARK else ThemeMode.LIGHT))
            app.settings.saveProfile(UserProfile(170, 80.0, today.minusYears(51), Sex.MALE))
            for (i in 1L..5L) app.database.workoutDao().insertWorkout(TestData.workout(id = i, startTime = today.minusDays(i * 3).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()))
            listOf(200 to 83.1, 150 to 82.0, 80 to 80.9, 66 to 80.4, 52 to 80.6, 38 to 79.8, 31 to 79.5, 17 to 78.9, 9 to 78.4).forEach { (d, kg) -> app.weights.add(today.minusDays(d.toLong()), kg) }
            assertEquals(78.4, app.settings.profile.first().weightKg, 0.0)
            // A past day does not change the weight of now.
            app.weights.add(today.minusDays(100), 81.0); assertEquals(78.4, app.settings.profile.first().weightKg, 0.0)
        }
        // As on a phone: a text field does not take the focus by itself.
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use {
            fun wait(s: String) = rule.waitUntil(20_000) { runCatching { rule.onAllNodesWithText(s).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) }
            wait(stats); rule.onNodeWithText(stats).performClick()
            wait(card); rule.onNodeWithText(card).performScrollTo(); rule.waitForIdle(); captureScreenRoboImage("shots/${name}_stats.png")
            rule.onNodeWithText(card).performClick()
            wait(add); rule.waitForIdle(); captureScreenRoboImage("shots/${name}_screen.png")
            // The blinking cursor of the text field never lets the screen rest, so the time is moved by hand here.
            rule.mainClock.autoAdvance = false
            rule.onNodeWithText(add).performClick()
            repeat(20) { rule.mainClock.advanceTimeBy(100) }
            captureScreenRoboImage("shots/${name}_dialog.png")
            rule.onNodeWithText(save).performClick()
            repeat(20) { rule.mainClock.advanceTimeBy(100) }
            rule.mainClock.autoAdvance = true
            rule.waitUntil(20_000) { runBlocking { app.weights.all.first() }.last().date == today }
        }
        runBlocking {
            val l = app.weights.all.first()
            app.weights.delete(l.last())
            assertEquals(l.size - 1, app.weights.all.first().size)
            assertEquals(0.0, app.weights.everything().last().kg, 0.0)
            // The deleted reading does not come back, and a new one does come in.
            app.weights.import(listOf(l.last().copy(kg = 78.4, source = "Scale"), l.first().copy(day = l.first().day - 5, source = "Scale")))
            assertEquals(l.size, app.weights.all.first().size)
            println("SHOTLOG-PROMPT")
            println(AiCoach.prompt(app.workouts.all.first(), app.settings.profile.first(), ReportSettings(), TrainingSettings(), AiCoach.Options(), weights = app.weights.all.first()).lines().dropWhile { !it.startsWith("## ") }.take(6).joinToString("\n"))
            println("SHOTLOG-END")
        }
    }

    @Test fun weightHe() = flow(Lang.HE, "weight_he", "סטטיסטיקה", "⚖️ משקל ו-BMI", "+ הוספת שקילה", "שמירה", false)
    @Test @Config(qualifiers = "en-rUS-w392dp-h790dp-xhdpi") fun weightEn() = flow(Lang.EN, "weight_en", "Stats", "⚖️ Weight and BMI", "+ Add a weighing", "Save", false)

    /** A database of version 1.4.1 (9) opens as version 10, with its workouts. */
    @Test fun migration() {
        runBlocking { app.database.workoutDao().insertWorkout(TestData.workout(id = 7, distanceM = 1234.0)) }
        app.database.close()
        val f = app.getDatabasePath("walkrun.db")
        SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL("DROP TABLE weights"); it.version = 9 }
        val db = AppDatabase.build(app)
        runBlocking {
            assertEquals(1234.0, db.workoutDao().observeAll().first().single().distanceM, 0.0)
            assertTrue(db.workoutDao().allWeights().isEmpty())
            db.workoutDao().putWeights(listOf(WeightEntity(20000, 77.8, null, 1, 1)))
            assertEquals(77.8, db.workoutDao().lastWeight()!!.kg, 0.0)
        }
        assertEquals(10, db.openHelper.readableDatabase.version)
        db.close()
        println("SHOTLOG migration ok")
    }
}
