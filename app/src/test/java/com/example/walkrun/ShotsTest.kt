package com.example.walkrun

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.walkrun.data.*
import com.example.walkrun.ui.*
import com.example.walkrun.util.Lang
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w392dp-h1500dp-xhdpi", application = android.app.Application::class)
class ShotsTest {
    private val zone = ZoneId.systemDefault()
    private fun w(id: Long, date: LocalDate, km: Double, min: Int = 45) =
        TestData.workout(id = id, distanceM = km * 1000, durationMs = min * 60_000L, startTime = date.atTime(8, 0).atZone(zone).toInstant().toEpochMilli())

    private fun shot(name: String, mode: ThemeMode = ThemeMode.LIGHT, lang: String = Lang.HE, content: @Composable () -> Unit) {
        Lang.force(lang)
        captureRoboImage("shots/$name.png") {
            WalkRunTheme(mode) {
                CompositionLocalProvider(LocalLayoutDirection provides if (lang == Lang.HE) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Surface { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() } }
                }
            }
        }
    }

    private fun months(vararg ages: Int?) = ages.mapIndexedNotNull { i, a ->
        a?.let { FitnessAge.Month(YearMonth.of(2027, 6).minusMonths((ages.size - 1 - i).toLong()), FitnessAge.Result(it, 40.0, FitnessAge.Basis.RUN)) }
    }

    @Composable private fun Trends() {
        FitnessTrendCard(months(48, 46, null, 43, 40))
        FitnessTrendCard(months(52, 51, 49, 50, 47, 47, 45, 44, 46, 42, 41, 38))
        FitnessTrendCard(months(35, 38))
        FitnessTrendCard(months(35))
    }

    @Composable private fun Challenges() {
        val jan = MonthlyChallenge(YearMonth.of(2027, 1), MonthlyChallenge.Kind.DISTANCE, 55.0)
        ChallengeCard(MonthlyChallenges.State(jan, 0.0, 31, 2))
        ChallengeCard(MonthlyChallenges.State(jan, 32.4, 12, 0))
        ChallengeCard(MonthlyChallenges.State(jan, 57.1, 3, 0))
        ChallengeCard(MonthlyChallenges.State(MonthlyChallenge(YearMonth.of(2027, 4), MonthlyChallenge.Kind.LONGEST, 7.5), 5.2, 1, 0))
        CompletedChallenges(listOf(MonthlyChallenge(YearMonth.of(2027, 2), MonthlyChallenge.Kind.DAYS, 12.0), jan))
    }

    private val today: LocalDate = LocalDate.now()
    private val plan = AiPlan(listOf(
        AiDay(today.minusDays(1), WorkoutType.WALK, km = 4.0, paceSec = 600, note = "הליכה קלה"),
        AiDay(today, WorkoutType.RUN, rounds = AiDay.Rounds(6, 60, 120), note = "בלי לרוץ מהר מדי. דופק עד 145"),
        AiDay(today.plusDays(1), null),
        AiDay(today.plusDays(2), WorkoutType.WALK, km = 5.5, paceSec = 570, note = "קצב נוח, אפשר לדבר"),
        AiDay(today.plusDays(3), WorkoutType.WALK, minutes = 40)
    ))
    private val history = (1L..12L).map { w(it, today.minusDays(it * 2 - 1), 1.2) }

    @Test fun trend() = shot("trend") { Trends() }
    @Test fun trendDark() = shot("trend_dark", ThemeMode.DARK) { Trends() }
    @Test fun challenge() = shot("challenge") { Challenges() }
    @Test fun challengeEn() = shot("challenge_en_dark", ThemeMode.DARK, Lang.EN) { Challenges() }
    @Test fun planDraft() = shot("plan_draft") { PlanDraft(plan, history, PlanReminder(), AiWishes(days = setOf(java.time.DayOfWeek.SUNDAY, java.time.DayOfWeek.WEDNESDAY)), {}, {}, {}, {}) }
    @Test fun planActive() = shot("plan_active") {
        PlanToday(plan, history, today, true) {}
        PlanToday(plan, history, today.plusDays(1), true) {}
        ReminderCard(PlanReminder(), false) {}
        HowTo(true, {}, {})
    }
    @Test fun planActiveDark() = shot("plan_active_dark", ThemeMode.DARK, Lang.EN) {
        PlanToday(plan, history, today, true) {}
        ReminderCard(PlanReminder(), true) {}
        HowTo(false, {}, {})
    }
}
