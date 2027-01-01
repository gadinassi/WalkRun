package com.example.walkrun

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.example.walkrun.data.AppDatabase
import com.example.walkrun.data.NextWorkout
import com.example.walkrun.data.SettingsRepository
import com.example.walkrun.data.WeightRepository
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.WorkoutRepository
import org.osmdroid.config.Configuration
import kotlinx.coroutines.flow.first
import java.io.File
import java.time.LocalDate
import com.example.walkrun.util.t

class WalkRunApp : Application() {

    val database: AppDatabase by lazy { AppDatabase.build(this) }
    val settings: SettingsRepository by lazy { SettingsRepository(this) }
    val workouts: WorkoutRepository by lazy { WorkoutRepository(database) }
    val weights: WeightRepository by lazy { WeightRepository(database, settings) }

    /** The next workout of the active plan, for the widget and its ▶. */
    suspend fun nextWorkout(done: List<WorkoutEntity>, today: LocalDate): NextWorkout? = NextWorkout.of(
        settings.aiPlan.first(), settings.wizardProgram.first(), settings.wizardDone.first(), settings.planActive.first(),
        settings.planDone.first(), done, settings.profile.first(), today
    )

    override fun onCreate() {
        super.onCreate()
        com.example.walkrun.util.Lang.init(this)
        Configuration.getInstance().apply {
            // The OSM tile policy requires a User-Agent that identifies the app.
            // Generic values (like the default "com.example..." package name) can be blocked.
            // Identified by the Play app id. A contact page can be added after "; ".
            userAgentValue = "WalkRun/${BuildConfig.VERSION_NAME} (Android; com.gadinassi.walkrun)"
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        val channel = NotificationChannel(CHANNEL_ID, t("אימון פעיל", "Active workout"), NotificationManager.IMPORTANCE_LOW)
        val reports = NotificationChannel(REPORT_CHANNEL_ID, t("דוחות", "Reports"), NotificationManager.IMPORTANCE_DEFAULT)
        val plan = NotificationChannel(PLAN_CHANNEL_ID, t("תזכורת לאימון של היום", "Reminder of today's workout"), NotificationManager.IMPORTANCE_DEFAULT)
        getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(channel, reports, plan))
    }

    companion object {
        const val CHANNEL_ID = "workout_tracking"
        const val REPORT_CHANNEL_ID = "reports"
        const val PLAN_CHANNEL_ID = "ai_plan"
    }
}
