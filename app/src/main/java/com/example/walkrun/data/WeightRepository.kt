package com.example.walkrun.data

import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.ZoneId

/** The weight log. The weight in the profile (used for the calories) follows its last weighing. */
class WeightRepository(db: AppDatabase, private val settings: SettingsRepository) {
    private val dao = db.workoutDao()

    /** Oldest first, without the deleted ones. */
    val all: Flow<List<WeightEntity>> = dao.observeWeights()

    suspend fun everything(): List<WeightEntity> = dao.allWeights()

    /** A weighing typed by hand. It replaces the one of that day. */
    suspend fun add(date: LocalDate, kg: Double) {
        val now = System.currentTimeMillis()
        // A past day counts as weighed at its end, so an older reading from a scale does not replace it.
        val time = if (date == LocalDate.now()) now else date.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1
        change { dao.putWeights(listOf(WeightEntity(date.toEpochDay(), Math.round(kg * 10) / 10.0, null, time, now))) }
    }

    /** The number itself is erased. Only the day is kept, so the same weighing does not come back from Health Connect. */
    suspend fun delete(w: WeightEntity) = change { dao.putWeights(listOf(w.copy(kg = 0.0, source = null, hidden = true, savedAt = System.currentTimeMillis()))) }

    /** Weighings from Health Connect. The profile weight is set by the caller, which knows the newest one. */
    suspend fun import(incoming: List<WeightEntity>) {
        val fresh = WeightLog.fresh(incoming, dao.allWeights())
        if (fresh.isNotEmpty()) dao.putWeights(fresh)
    }

    private suspend fun change(block: suspend () -> Unit) {
        val before = dao.lastWeight()
        block()
        val after = dao.lastWeight()
        if (after != null && after != before) settings.setWeight(after.kg)
    }
}
