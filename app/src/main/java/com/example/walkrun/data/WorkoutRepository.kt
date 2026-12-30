package com.example.walkrun.data

import com.example.walkrun.tracking.LatLon
import com.example.walkrun.util.t
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class WorkoutRepository(private val db: AppDatabase) {
    private val dao = db.workoutDao()

    val all: Flow<List<WorkoutEntity>> = dao.observeAll()

    suspend fun getWorkout(id: Long): WorkoutEntity? = dao.getWorkout(id)
    suspend fun getPoints(id: Long): List<TrackPointEntity> = dao.getPoints(id)
    /** Where the last workouts started, to guess the home point. */
    suspend fun lastStarts(limit: Int = 30): List<LatLon> = dao.lastStarts(limit).map { LatLon(it.lat, it.lon) }

    suspend fun delete(id: Long) {
        dao.delete(id)
        synchronized(splitCache) { splitCache.keys.removeAll { it.first == id } }
        clearEffortCache()
    }

    /** Empty or blank text removes the title. */
    suspend fun setRouteTitle(workout: WorkoutEntity, title: String) {
        dao.setRouteTitle(workout.routeRootId, title.trim().ifEmpty { null })
    }

    suspend fun history(type: String, from: Long, before: Long): List<WorkoutEntity> =
        dao.history(type, from, before)

    suspend fun between(from: Long, before: Long): List<WorkoutEntity> = dao.between(from, before)

    /** Points of a saved workout never change, so the splits are calculated one time and kept. */
    private val splitCache = HashMap<Pair<Long, SplitUnit>, List<Split>>()

    suspend fun splits(id: Long, unit: SplitUnit): List<Split> {
        val key = id to unit
        synchronized(splitCache) { splitCache[key] }?.let { return it }
        val points = dao.getPoints(id)
        val result = withContext(Dispatchers.Default) { Splits.of(points, unit) }
        synchronized(splitCache) { splitCache[key] = result }
        return result
    }

    /** Calculates the best times of workouts saved before version 3. Runs one time per workout. */
    suspend fun backfillBests() {
        for (w in dao.withoutBests()) {
            val points = dao.getPoints(w.id)
            dao.updateWorkout(withContext(Dispatchers.Default) { BestEfforts.fill(w, points) })
        }
    }

    /**
     * Recalculates climb, max speed and trend text of saved workouts from their points.
     * Workouts before this fix had barometer noise counted as climb (84 m on a flat walk),
     * a 2-point GPS jump as max speed (29 km/h walking), and route time for a partly walked route.
     */
    suspend fun recalcStats() {
        val all = dao.allOnce()
        for (w in all) {
            val points = dao.getPoints(w.id)
            if (points.size < 2) continue
            val fixed = withContext(Dispatchers.Default) { StatsRecalc.apply(w, points) }
            val prev = w.comparedToId?.let { id -> all.firstOrNull { it.id == id } }
            val out = if (prev != null) {
                val prevFixed = StatsRecalc.apply(prev, dao.getPoints(prev.id))
                val (trend, text) = TrendCalculator.compare(fixed, prevFixed)
                fixed.copy(trend = trend.name, trendText = text)
            } else fixed
            if (out != w) dao.updateWorkout(out)
        }
    }

    /**
     * Adds heart rate from another source (a Garmin watch through Health Connect) to a saved workout.
     * [samples] are (wall time ms, bpm). Returns the updated workout, or null when no sample fits the workout.
     */
    suspend fun addHeartRate(id: Long, samples: List<Pair<Long, Int>>): WorkoutEntity? {
        val w = dao.getWorkout(id) ?: return null
        val points = dao.getPoints(id)
        val merged = HrMerge.apply(points, samples) ?: return null
        db.withTransaction {
            dao.updatePoints(merged.points)
            dao.updateWorkout(w.copy(avgHr = merged.avg, maxHr = merged.max))
        }
        return dao.getWorkout(id)
    }

    /** Fills weather for workouts of the last 90 days that have none. Stops at the first network failure. */
    suspend fun backfillWeather() {
        // The weather service has no history: only the last hour or so can still be filled.
        val from = System.currentTimeMillis() - 2L * 3_600_000L
        for (w in dao.allOnce().filter { it.tempC == null && it.startTime >= from }) {
            val p = dao.getPoints(w.id).firstOrNull() ?: continue
            val now = com.example.walkrun.report.Weather.at(p.lat, p.lon, w.startTime) ?: return
            dao.updateWorkout(
                (dao.getWorkout(w.id) ?: continue).copy(
                    tempC = now.tempC, feelsC = now.feelsC, humidity = now.humidity, windKmh = now.windKmh, weatherCode = now.code
                )
            )
        }
    }

    suspend fun ofType(type: String): List<WorkoutEntity> = dao.ofType(type)

    suspend fun allOnce(): List<WorkoutEntity> = dao.allOnce()

    // ---------------- Shoes ----------------

    val shoes: Flow<List<ShoeEntity>> = dao.observeShoes()

    /** Meters per shoe id. */
    val shoeTotals: Flow<Map<Long, Double>> = dao.observeShoeTotals().map { l -> l.associate { it.shoeId to it.meters } }

    suspend fun addShoe(s: ShoeEntity): Long = dao.insertShoe(s)
    suspend fun updateShoe(s: ShoeEntity) = dao.updateShoe(s)
    suspend fun getShoe(id: Long): ShoeEntity? = dao.getShoe(id)
    suspend fun shoeMeters(id: Long): Double = dao.shoeMeters(id)
    suspend fun setWorkoutShoe(workoutId: Long, shoeId: Long?) = dao.setWorkoutShoe(workoutId, shoeId)

    /** The workouts stay; they lose the link to this shoe. */
    suspend fun deleteShoe(id: Long) = db.withTransaction {
        dao.clearShoe(id)
        dao.deleteShoe(id)
    }

    // ---------------- Planned routes ----------------

    val plannedRoutes: Flow<List<PlannedRouteEntity>> = dao.observePlannedRoutes()
    suspend fun addPlannedRoute(r: PlannedRouteEntity): Long = dao.insertPlannedRoute(r)
    suspend fun getPlannedRoute(id: Long): PlannedRouteEntity? = dao.getPlannedRoute(id)
    suspend fun deletePlannedRoute(id: Long) = dao.deletePlannedRoute(id)
    suspend fun setPlannedRoutePinned(id: Long, pinned: Boolean) = dao.setPlannedRoutePinned(id, pinned)

    // ---------------- Segments ----------------

    val segments: Flow<List<SegmentEntity>> = dao.observeSegments()

    suspend fun addSegment(s: SegmentEntity): Long = dao.insertSegment(s).also { clearEffortCache() }

    suspend fun deleteSegment(id: Long) {
        dao.deleteSegment(id)
        clearEffortCache()
    }

    /** Best time of each workout on the segment, fastest first. Cached until a workout or segment changes. */
    private val effortCache = HashMap<Long, List<SegmentEffort>>()

    private fun clearEffortCache() = synchronized(effortCache) { effortCache.clear() }

    suspend fun efforts(s: SegmentEntity): List<SegmentEffort> {
        synchronized(effortCache) { effortCache[s.id] }?.let { return it }
        val result = withContext(Dispatchers.Default) {
            dao.allOnce().mapNotNull { w ->
                SegmentMatcher.bestTime(s, dao.getPoints(w.id))?.let { SegmentEffort(w, it) }
            }.sortedBy { it.timeMs }
        }
        synchronized(effortCache) { effortCache[s.id] = result }
        return result
    }

    /** Segments where [w] set the best time (and at least one earlier pass existed). */
    suspend fun segmentRecords(w: WorkoutEntity): List<Pair<SegmentEntity, Long>> =
        dao.segmentsOnce().mapNotNull { s ->
            val all = efforts(s)
            val mine = all.firstOrNull { it.workout.id == w.id } ?: return@mapNotNull null
            if (all.size > 1 && all.first().workout.id == w.id) s to mine.timeMs else null
        }

    /** Saves the workout and its points, then calculates the trend and the new personal records. */
    suspend fun save(workout: WorkoutEntity, points: List<TrackPointEntity>): Long {
        backfillBests() // The record check needs the best times of all earlier workouts.
        val withBests = withContext(Dispatchers.Default) { BestEfforts.fill(workout, points) }
        val id = db.withTransaction {
            val newId = dao.insertWorkout(withBests)
            if (points.isNotEmpty()) dao.insertPoints(points.map { it.copy(workoutId = newId) })
            newId
        }
        val others = dao.ofType(workout.type).filter { it.id != id }
        val records = RecordBook.newIn(withBests, others)
        val saved = withBests.copy(id = id, newRecords = records.joinToString(",") { it.name }.ifEmpty { null })
        val route = saved.routeId
        // Skip workouts too short to compare (for example, stopped right after start).
        val minM = TrendCalculator.MIN_DISTANCE_M
        val previous = if (route != null) {
            dao.previousOnRoute(route, id, saved.startTime, minM)
        } else {
            dao.previousOfType(saved.type, id, saved.startTime, minM)
        }
        clearEffortCache() // The new workout can have segment times.
        val (trend, text) = TrendCalculator.compare(saved, previous)
        dao.updateWorkout(saved.copy(comparedToId = previous?.id, trend = trend.name, trendText = text))
        return id
    }
}

/**
 * Main metric: average pace (seconds per km).
 * A change smaller than THRESHOLD is reported as "no significant change".
 */
object TrendCalculator {
    const val MIN_DISTANCE_M = 200.0
    private const val THRESHOLD = 0.02

    fun compare(current: WorkoutEntity, previous: WorkoutEntity?): Pair<Trend, String> {
        if (previous == null) return Trend.FIRST to t("אין פעילות קודמת להשוואה.", "No previous activity to compare with.")
        if (current.distanceM < MIN_DISTANCE_M || previous.distanceM < MIN_DISTANCE_M) {
            return Trend.NOT_COMPARABLE to t("המרחק קצר מדי להשוואה.", "The distance is too short to compare.")
        }
        val curPace = current.durationMs / 1000.0 / (current.distanceM / 1000.0)
        val prevPace = previous.durationMs / 1000.0 / (previous.distanceM / 1000.0)
        val change = (prevPace - curPace) / prevPace
        val trend = when {
            change > THRESHOLD -> Trend.IMPROVED
            change < -THRESHOLD -> Trend.REGRESSED
            else -> Trend.SAME
        }
        val paceDiff = abs(curPace - prevPace).roundToInt()
        val sb = StringBuilder()
        sb.append(
            when (trend) {
                Trend.IMPROVED -> t("שיפור. הקצב הממוצע מהיר ב-$paceDiff שניות לקילומטר.", "Improved. Average pace is $paceDiff seconds per km faster.")
                Trend.REGRESSED -> t("נסיגה. הקצב הממוצע איטי ב-$paceDiff שניות לקילומטר.", "Slower. Average pace is $paceDiff seconds per km slower.")
                else -> t("אין שינוי משמעותי בקצב הממוצע.", "No significant change in average pace.")
            }
        )
        // Time and calories are compared only for about the same distance. A route walked only in part
        // (3.9 of 5.9 km) once showed "route time -1195 seconds, calories -190" as if it were better.
        val sameDistance = abs(current.distanceM - previous.distanceM) <= previous.distanceM * SAME_DISTANCE
        if (current.routeId != null && sameDistance) {
            val timeDiffSec = (current.durationMs - previous.durationMs) / 1000.0
            sb.append(t(" זמן המסלול: ${signed(timeDiffSec, 0)} שניות.", " Route time: ${signed(timeDiffSec, 0)} seconds."))
        } else if (current.routeId != null && current.distanceM < previous.distanceM) {
            sb.append(t(" המסלול לא הושלם: ${km(current.distanceM)} מתוך ${km(previous.distanceM)} קילומטר.", " Route not completed: ${km(current.distanceM)} of ${km(previous.distanceM)} km."))
        } else {
            sb.append(t(" מרחק: ${signed((current.distanceM - previous.distanceM) / 1000.0, 2)} קילומטר.", " Distance: ${signed((current.distanceM - previous.distanceM) / 1000.0, 2)} km."))
        }
        if (sameDistance) sb.append(t(" קלוריות: ${signed(current.calories - previous.calories, 0)}.", " Calories: ${signed(current.calories - previous.calories, 0)}."))
        return trend to sb.toString()
    }

    /** Distances within 10% count as the same distance (GPS differs a little between passes). */
    private const val SAME_DISTANCE = 0.10

    private fun km(m: Double): String = String.format(Locale.US, "%.2f", m / 1000.0)

    private fun signed(value: Double, decimals: Int): String =
        String.format(Locale.US, "%+.${decimals}f", value)
}

/**
 * Puts heart rate samples from a watch on the workout points by wall time.
 * A Garmin watch outside a watch activity measures about every 1-2 minutes, so between two samples
 * up to [MAX_GAP_MS] apart the value is interpolated; otherwise the nearest sample within [NEAR_MS] is used.
 * Points that already have a heart rate (from a strap) are kept.
 */
object HrMerge {
    const val MAX_GAP_MS = 5 * 60_000L
    const val NEAR_MS = 150_000L

    class Result(val points: List<TrackPointEntity>, val avg: Int, val max: Int)

    fun apply(points: List<TrackPointEntity>, samples: List<Pair<Long, Int>>): Result? {
        if (points.isEmpty()) return null
        val s = samples.filter { it.second in 30..240 }.sortedBy { it.first }
        if (s.isEmpty()) return null
        val times = s.map { it.first }
        val out = points.map { p ->
            if (p.heartRate != null) return@map p
            p.copy(heartRate = valueAt(p.time, s, times))
        }
        val hrs = out.mapNotNull { it.heartRate }
        if (hrs.size < 3) return null
        // Max from the real samples inside the workout, not from interpolated values.
        val from = points.first().time
        val to = points.last().time
        val inside = s.filter { it.first in from..to }.map { it.second }
        return Result(out, hrs.average().roundToInt(), maxOf(inside.maxOrNull() ?: 0, hrs.max()))
    }

    private fun valueAt(t: Long, s: List<Pair<Long, Int>>, times: List<Long>): Int? {
        val i = times.binarySearch(t)
        if (i >= 0) return s[i].second
        val after = -i - 1
        val a = s.getOrNull(after - 1)
        val b = s.getOrNull(after)
        if (a != null && b != null && b.first - a.first <= MAX_GAP_MS) {
            val f = (t - a.first).toDouble() / (b.first - a.first)
            return (a.second + (b.second - a.second) * f).roundToInt()
        }
        val near = listOfNotNull(a, b).minByOrNull { abs(it.first - t) } ?: return null
        return if (abs(near.first - t) <= NEAR_MS) near.second else null
    }
}

/** Climb and max speed of a saved workout, calculated the same way as during recording. */
object StatsRecalc {
    fun apply(w: WorkoutEntity, points: List<TrackPointEntity>): WorkoutEntity {
        if (points.size < 2) return w
        var climb = 0.0
        for (seg in points.groupBy { it.segment }.values) {
            val t = com.example.walkrun.tracking.ElevationGainTracker(
                com.example.walkrun.tracking.TrackingService.BARO_CLIMB_THRESHOLD_M
            )
            seg.forEach { p -> p.altitude?.let { t.add(it) } }
            climb += t.gain
        }
        val max = com.example.walkrun.tracking.SpeedWindow.of(points.map { Triple(it.elapsedMs, it.distanceM, it.segment) })
        return w.copy(elevationGainM = climb, maxSpeedMps = max)
    }
}
