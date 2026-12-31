package com.example.walkrun.data

import com.example.walkrun.tracking.LiveTargets
import com.example.walkrun.util.TimeText
import com.example.walkrun.util.t

/**
 * The training values of a plan (rounds, fast and slow pace, how often the voice reports), for the settings of the app:
 * then workouts that are not from the plan use them too. What is switched on or off stays the user's choice.
 */
data class AiTuning(val rounds: AiDay.Rounds?, val fastSec: Int?, val slowSec: Int?, val voice: AiDay.Voice?) {
    data class Change(val name: String, val before: String, val after: String)

    fun apply(s: TrainingSettings): TrainingSettings {
        val r = if (rounds == null) s else s.copy(
            workSec = rounds.workSec, restSec = rounds.restSec, repeats = rounds.repeats,
            totalMin = ((rounds.totalSec + 59) / 60).coerceIn(10, 180),
            warmupSec = rounds.warmupMin * 60, cooldownSec = rounds.cooldownMin * 60
        )
        return if (fastSec == null || slowSec == null) r else r.copy(fastPaceSec = fastSec, slowPaceSec = slowSec)
    }

    fun apply(s: AnnounceSettings): AnnounceSettings = apply(s, voice)

    /** What will change, for the user to see before it does. Only values that are really different. */
    fun changes(training: TrainingSettings, announce: AnnounceSettings): List<Change> {
        val newTraining = apply(training)
        val newAnnounce = apply(announce)
        // Intervals by total time: the app itself finds how many rounds fit.
        fun rounds(s: TrainingSettings) =
            if (s.intervalsByTime) t("${TimeText.mmss(s.workSec)}, סה\"כ ${s.totalMin} דק'", "${TimeText.mmss(s.workSec)}, ${s.totalMin} min in all")
            else "${s.repeats} × ${TimeText.mmss(s.workSec)} / ${TimeText.mmss(s.restSec)}"
        return listOf(
            Change(t("אינטרוולים", "Intervals"), rounds(training), rounds(newTraining)),
            Change(t("קצב מהיר", "Fast pace"), TimeText.mmss(training.fastPaceSec), TimeText.mmss(newTraining.fastPaceSec)),
            Change(t("קצב איטי", "Slow pace"), TimeText.mmss(training.slowPaceSec), TimeText.mmss(newTraining.slowPaceSec)),
            Change(t("תדירות הדיווח הקולי", "Voice report"), often(announce), often(newAnnounce))
        ).filter { it.before != it.after }
    }

    companion object {
        /** The limits of the pace alert in the settings. */
        private val PACES = 120..1800

        fun of(plan: AiPlan): AiTuning {
            val days = plan.days.filter { !it.rest }
            // The pace alert is one range for every workout, so it covers all the steady workouts of the plan.
            val steady = days.filter { it.rounds == null }.map { LiveTargets.of(it, null) }.filter { it.hasPace }
            val fast = steady.mapNotNull { it.fastSec }.minOrNull() ?: days.mapNotNull { d -> d.paceSec.takeIf { d.slowSec != null } }.minOrNull()
            val slow = steady.mapNotNull { it.slowSec }.maxOrNull() ?: days.mapNotNull { it.slowSec }.maxOrNull()
            val both = fast != null && slow != null && fast in PACES && slow in PACES && fast < slow
            return AiTuning(
                days.mapNotNull { it.rounds }.maxByOrNull { it.repeats * it.workSec },
                fast.takeIf { both }, slow.takeIf { both },
                days.mapNotNull { it.voice }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            )
        }

        /** The voice reports as [voice] asks. Null = no change. */
        fun apply(s: AnnounceSettings, voice: AiDay.Voice?): AnnounceSettings = when {
            voice?.km != null -> s.copy(byDistance = true, byTime = false, distanceKm = voice.km)
            voice?.minutes != null -> s.copy(byDistance = false, byTime = true, timeMin = voice.minutes)
            else -> s
        }

        private fun often(s: AnnounceSettings): String = listOfNotNull(
            AiDay.Voice(km = s.distanceKm).label.takeIf { s.byDistance }, AiDay.Voice(minutes = s.timeMin).label.takeIf { s.byTime }
        ).joinToString(" + ").ifEmpty { t("כבוי", "Off") }
    }
}
