package com.example.walkrun.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.walkrun.util.t
import java.time.LocalDate
import kotlin.math.floor
import kotlin.math.roundToInt

/** One weighing for each day (the last one of the day). */
@Entity(tableName = "weights")
data class WeightEntity(
    /** Epoch day. */
    @PrimaryKey val day: Long,
    val kg: Double,
    /** The app or scale it came from, through Health Connect. Null = typed by hand. */
    val source: String? = null,
    /** When the weighing was, epoch ms. A later one on the same day replaces it. */
    val timeMs: Long,
    /** When it was saved here, epoch ms. Tells the nightly backup that there is something new. */
    val savedAt: Long,
    /** Deleted by the user. The row stays without the number, so the same weighing does not come back from Health Connect. */
    val hidden: Boolean = false
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(day)
}

/** Body mass index: weight in kg divided by the height in meters, squared. The limits are of the World Health Organization, for adults. */
object Bmi {
    const val MIN_AGE = 18
    const val HEALTHY_FROM = 18.5
    const val OVER_FROM = 25.0
    const val OBESE_FROM = 30.0

    enum class Category {
        UNDER, HEALTHY, OVER, OBESE;

        val label: String
            get() = when (this) {
                UNDER -> t("תת-משקל", "Underweight")
                HEALTHY -> t("משקל תקין", "Healthy weight")
                OVER -> t("עודף משקל", "Overweight")
                OBESE -> t("השמנה", "Obesity")
            }
    }

    /** One decimal, as it is shown. The category is of the shown number, so "25.0" is never called healthy. */
    fun of(kg: Double, heightCm: Int): Double = round1(kg / (heightCm / 100.0 * heightCm / 100.0))

    fun category(bmi: Double): Category = when {
        bmi < HEALTHY_FROM -> Category.UNDER
        bmi < OVER_FROM -> Category.HEALTHY
        bmi < OBESE_FROM -> Category.OVER
        else -> Category.OBESE
    }

    /** The weights with a healthy BMI for this height, in kg. */
    fun healthyRange(heightCm: Int): ClosedFloatingPointRange<Double> {
        val m2 = heightCm / 100.0 * heightCm / 100.0
        return kotlin.math.ceil(HEALTHY_FROM * m2 * 10) / 10..floor((OVER_FROM - 0.1) * m2 * 10) / 10
    }

    private fun round1(v: Double) = (v * 10).roundToInt() / 10.0
}

object WeightLog {
    val RANGE = 30.0..250.0

    /** The change until the last weighing, since the one about [days] days before it. */
    data class Change(val kg: Double, val since: LocalDate)

    /** Null when there is only one weighing. [log]: oldest first. */
    fun change(log: List<WeightEntity>, days: Long = 30): Change? {
        val last = log.lastOrNull() ?: return null
        val before = log.dropLast(1)
        // The last one that is at least [days] old, else the first there is.
        val from = before.lastOrNull { it.day <= last.day - days } ?: before.firstOrNull() ?: return null
        return Change(((last.kg - from.kg) * 10).roundToInt() / 10.0, from.date)
    }

    /**
     * What to save of the weighings that came from Health Connect: the last of each day, and only when that day has none
     * here or an earlier one. A day that the user deleted is left deleted.
     */
    fun fresh(incoming: List<WeightEntity>, saved: List<WeightEntity>): List<WeightEntity> {
        val byDay = saved.associateBy { it.day }
        return incoming.filter { it.kg in RANGE }.groupBy { it.day }.values.map { l -> l.maxBy { it.timeMs } }
            .filter { w -> byDay[w.day].let { it == null || (!it.hidden && it.timeMs < w.timeMs) } }
            .sortedBy { it.day }
    }

    /** "+0.4", "-1.2" or "0", with a real minus sign. */
    fun signed(kg: Double): String = when {
        kg > 0 -> "+" + num(kg)
        kg < 0 -> "\u2212" + num(-kg)
        else -> "0"
    }

    fun num(kg: Double): String = String.format(java.util.Locale.US, "%.1f", kg)
}
