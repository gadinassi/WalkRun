package com.example.walkrun.report

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.Forecast
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/** The forecast for the plan from the AI, at the place where the user is, rounded to about 1 km. */
object PlanWeather {
    /**
     * [background]: for the reminder. The app does not read the location then, and uses the last place it had.
     * [keep]: how old, in ms, an answer may be before the service is asked again. Null without internet, or when no place is known.
     */
    suspend fun forecast(app: WalkRunApp, background: Boolean = false, keep: Long = 0): Forecast? = runCatching {
        val here = if (background) null else location(app)?.let { Weather.Place.of(it.latitude, it.longitude) }
        if (here != null) app.settings.setForecastPlace(here)
        val place = here ?: app.settings.forecastPlace.first() ?: lastWorkoutPlace(app) ?: return null
        Weather.forecast(place, File(app.cacheDir, "forecast.txt"), keep = keep)
    }.getOrNull()

    /** The start of the last workout that has a route. */
    private suspend fun lastWorkoutPlace(app: WalkRunApp): Weather.Place? = app.workouts.allOnce().sortedByDescending { it.startTime }.take(5)
        .firstNotNullOfOrNull { w -> app.workouts.getPoints(w.id).firstOrNull() }?.let { Weather.Place.of(it.lat, it.lon) }

    private suspend fun location(app: WalkRunApp): Location? {
        val allowed = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED }
        if (!allowed) return null
        return withTimeoutOrNull(3000) {
            suspendCancellableCoroutine { c ->
                runCatching {
                    @Suppress("MissingPermission")
                    LocationServices.getFusedLocationProviderClient(app).lastLocation
                        .addOnSuccessListener { if (c.isActive) c.resume(it) }
                        .addOnFailureListener { if (c.isActive) c.resume(null) }
                }.onFailure { if (c.isActive) c.resume(null) }
            }
        }
    }
}
