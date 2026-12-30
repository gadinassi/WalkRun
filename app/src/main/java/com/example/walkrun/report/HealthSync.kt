package com.example.walkrun.report

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.WeightEntity
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.WorkoutType
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId

/**
 * Writes each saved workout to Health Connect: an exercise session, distance, steps and calories.
 * Each record has a fixed client id (from the workout id), so writing it again replaces it, not duplicates it.
 */
object HealthSync {
    private const val TAG = "HealthSync"

    val PERMISSIONS = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class)
    )

    /** Reading heart rate written by another app, for example Garmin Connect from a Garmin watch. */
    val HR_READ = setOf(HealthPermission.getReadPermission(HeartRateRecord::class))

    suspend fun canReadHr(context: Context): Boolean = available(context) &&
        HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions().containsAll(HR_READ)

    /**
     * Heart rate samples (wall time ms, bpm) from other apps during the workout, from 2 minutes
     * before the start to 2 minutes after the end (so the edges can be interpolated).
     */
    suspend fun readHeartRate(context: Context, w: WorkoutEntity): List<Pair<Long, Int>> {
        if (!canReadHr(context)) return emptyList()
        val client = HealthConnectClient.getOrCreate(context)
        val from = Instant.ofEpochMilli(w.startTime - 120_000)
        val to = Instant.ofEpochMilli(maxOf(w.endTime, w.startTime + 1000) + 120_000)
        val out = ArrayList<Pair<Long, Int>>()
        var token: String? = null
        do {
            val res = client.readRecords(
                ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.between(from, to), pageToken = token)
            )
            for (r in res.records) {
                if (r.metadata.dataOrigin.packageName == context.packageName) continue
                r.samples.forEach { out += it.time.toEpochMilli() to it.beatsPerMinute.toInt() }
            }
            token = res.pageToken
        } while (token != null)
        return out
    }

    /** Reads heart rate for a saved workout and stores it. Returns the updated workout, or null when none was found. */
    suspend fun importHeartRate(app: WalkRunApp, w: WorkoutEntity): WorkoutEntity? {
        val samples = runCatching { readHeartRate(app, w) }.onFailure { Log.w(TAG, "HR read failed", it) }.getOrDefault(emptyList())
        if (samples.isEmpty()) return null
        return app.workouts.addHeartRate(w.id, samples)
    }

    /** Steps of the whole day, from the phone's step counting (Google Fit, Samsung Health...) and watches. */
    val STEPS_READ = setOf(HealthPermission.getReadPermission(StepsRecord::class))

    suspend fun canReadSteps(context: Context): Boolean = available(context) &&
        HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions().containsAll(STEPS_READ)

    /** Steps since midnight, all sources (Health Connect removes the overlaps). Null = no access. */
    suspend fun stepsToday(context: Context): Long? {
        if (!canReadSteps(context)) return null
        val client = HealthConnectClient.getOrCreate(context)
        val from = java.time.LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()
        val res = client.aggregate(
            androidx.health.connect.client.request.AggregateRequest(
                setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(from, Instant.now())
            )
        )
        return res[StepsRecord.COUNT_TOTAL] ?: 0L
    }

    /** Reading body weight written by a scale or health app (Samsung Health, Garmin Connect, Fit...). */
    val WEIGHT_READ = setOf(HealthPermission.getReadPermission(WeightRecord::class))

    suspend fun canReadWeight(context: Context): Boolean = available(context) &&
        HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions().containsAll(WEIGHT_READ)

    data class Weight(val kg: Double, val timeMs: Long, val source: String)

    /** The newest weight of the last year, or null. */
    suspend fun latestWeight(context: Context): Weight? {
        if (!canReadWeight(context)) return null
        val client = HealthConnectClient.getOrCreate(context)
        val now = Instant.now()
        val res = client.readRecords(
            ReadRecordsRequest(
                WeightRecord::class,
                TimeRangeFilter.between(now.minus(java.time.Duration.ofDays(365)), now),
                ascendingOrder = false,
                pageSize = 1
            )
        )
        val r = res.records.firstOrNull() ?: return null
        return Weight(r.weight.inKilograms, r.time.toEpochMilli(), appName(context, r.metadata.dataOrigin.packageName))
    }

    private fun appName(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    /**
     * Adds the weighings of other apps to the weight log: of the last year the first time, and then only the new ones.
     * Two more days are read each time, because a scale can send a weighing late.
     */
    private suspend fun importWeights(app: WalkRunApp) {
        if (!canReadWeight(app)) return
        val client = HealthConnectClient.getOrCreate(app)
        val now = Instant.now()
        val until = app.settings.weightsReadUntil.first()
        val from = maxOf(now.minus(java.time.Duration.ofDays(365)), Instant.ofEpochMilli(until).minus(java.time.Duration.ofDays(2)))
        val found = mutableListOf<WeightEntity>()
        var token: String? = null
        do {
            val res = client.readRecords(ReadRecordsRequest(WeightRecord::class, TimeRangeFilter.between(from, now), pageToken = token))
            res.records.forEach { r ->
                found += WeightEntity(
                    day = r.time.atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(),
                    kg = Math.round(r.weight.inKilograms * 10) / 10.0,
                    source = appName(app, r.metadata.dataOrigin.packageName),
                    timeMs = r.time.toEpochMilli(), savedAt = now.toEpochMilli()
                )
            }
            token = res.pageToken
        } while (token != null)
        app.weights.import(found)
        app.settings.setWeightsReadUntil(now.toEpochMilli())
    }

    /**
     * Takes the newest weight when it is newer than the last one taken, so a weight typed by hand
     * stays until the next weighing. Returns the weight that was set, or null.
     */
    suspend fun syncWeight(app: WalkRunApp, force: Boolean = false): Weight? {
        runCatching { importWeights(app) }.onFailure { Log.w(TAG, "Weight history read failed", it) }
        val w = runCatching { latestWeight(app) }.onFailure { Log.w(TAG, "Weight read failed", it) }.getOrNull() ?: return null
        if (w.kg !in 30.0..250.0) return null
        val (lastTime, _) = app.settings.externalWeight.first()
        if (!force && w.timeMs <= lastTime) return null
        // A scale can send a weighing late. One that was typed after it is the newer one.
        if (!force && app.weights.everything().any { !it.hidden && it.timeMs > w.timeMs }) return null
        app.settings.setExternalWeight(Math.round(w.kg * 10) / 10.0, w.timeMs, w.source)
        return w
    }

    fun available(context: Context) =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    suspend fun hasPermissions(context: Context): Boolean = available(context) &&
        HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions().containsAll(PERMISSIONS)

    /** Writes one workout. Returns false when Health Connect is not available or not allowed. */
    suspend fun write(context: Context, w: WorkoutEntity): Boolean {
        if (!hasPermissions(context)) return false
        val client = HealthConnectClient.getOrCreate(context)
        val start = Instant.ofEpochMilli(w.startTime)
        // The session covers the whole workout, pauses included (end = the time it was stopped).
        val end = Instant.ofEpochMilli(maxOf(w.endTime, w.startTime + 1000))
        val zone = ZoneId.systemDefault().rules.getOffset(start)
        val device = Device(type = Device.TYPE_PHONE)
        fun meta(kind: String) = Metadata.activelyRecorded(device = device, clientRecordId = "walkrun-${w.id}-$kind", clientRecordVersion = 1)
        val type = WorkoutType.from(w.type)
        val records = buildList {
            add(
                ExerciseSessionRecord(
                    startTime = start, startZoneOffset = zone, endTime = end, endZoneOffset = zone,
                    exerciseType = if (type == WorkoutType.RUN) ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
                    else ExerciseSessionRecord.EXERCISE_TYPE_WALKING,
                    title = w.title ?: "AI Walking – ${type.label}",
                    metadata = meta("session")
                )
            )
            if (w.distanceM > 0) add(
                DistanceRecord(
                    startTime = start, startZoneOffset = zone, endTime = end, endZoneOffset = zone,
                    distance = Length.meters(w.distanceM), metadata = meta("distance")
                )
            )
            if (w.steps > 0) add(
                StepsRecord(
                    startTime = start, startZoneOffset = zone, endTime = end, endZoneOffset = zone,
                    count = w.steps.toLong(), metadata = meta("steps")
                )
            )
            if (w.calories > 0) add(
                TotalCaloriesBurnedRecord(
                    startTime = start, startZoneOffset = zone, endTime = end, endZoneOffset = zone,
                    energy = Energy.kilocalories(w.calories), metadata = meta("calories")
                )
            )
        }
        client.insertRecords(records)
        return true
    }

    /** After a new workout is saved. Errors are logged, never shown: the workout is saved anyway. */
    suspend fun afterSave(app: WalkRunApp, w: WorkoutEntity) {
        if (!app.settings.healthConnect.first()) return
        runCatching { write(app, w) }.onFailure { Log.w(TAG, "Write failed", it) }
    }

    /** All saved workouts, for example after Health Connect was turned on. Returns how many were written. */
    suspend fun writeAll(app: WalkRunApp): Int {
        var n = 0
        for (w in app.workouts.allOnce()) {
            if (runCatching { write(app, w) }.onFailure { Log.w(TAG, "Write failed", it) }.getOrDefault(false)) n++
        }
        return n
    }
}
