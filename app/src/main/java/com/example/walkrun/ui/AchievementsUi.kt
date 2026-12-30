package com.example.walkrun.ui

import com.example.walkrun.util.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.Achievements
import com.example.walkrun.data.Badge
import com.example.walkrun.data.MonthlyChallenges
import com.example.walkrun.data.WorkoutEntity
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AchievementsScreen(app: WalkRunApp, onBack: () -> Unit) {
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val totals = remember(workouts) { Achievements.totals(workouts) }
    val earned = Achievements.ALL.filter { it.value(totals) >= it.target }
    Scaffold(topBar = {
        TopAppBar(title = { Text(t("🏅 הישגים", "🏅 Badges")) }, navigationIcon = { TextButton(onClick = onBack) { Text(t("חזרה", "Back")) } })
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(t("${earned.size} מתוך ${Achievements.ALL.size} הישגים", "${earned.size} of ${Achievements.ALL.size} badges"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LinearProgressIndicator(
                progress = { earned.size / Achievements.ALL.size.toFloat() },
                modifier = Modifier.fillMaxWidth().height(8.dp), strokeCap = StrokeCap.Round, drawStopIndicator = {}
            )
            if (workouts.isNotEmpty()) {
                val challenge = remember(workouts, java.time.LocalDate.now()) { MonthlyChallenges.current(workouts) }
                ChallengeCard(challenge)
                CompletedChallenges(remember(workouts) { MonthlyChallenges.completed(workouts) })
            }
            // Earned first, then the closest to being earned.
            val order = Achievements.ALL.sortedWith(compareByDescending<Badge> { it.value(totals) >= it.target }.thenByDescending { Achievements.progress(it, totals) })
            order.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { b -> BadgeTile(b, totals, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BadgeTile(b: Badge, totals: Achievements.Totals, modifier: Modifier) {
    val done = b.value(totals) >= b.target
    Card(
        modifier,
        colors = if (done) CardDefaults.cardColors(containerColor = Color(0xFFFFF3C4), contentColor = Color(0xFF3A2E00))
        else CardDefaults.cardColors()
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(b.icon, style = MaterialTheme.typography.headlineMedium, modifier = if (done) Modifier else Modifier.alpha(0.35f))
            Text(b.title, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(b.about, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            if (!done) {
                LinearProgressIndicator(
                    progress = { Achievements.progress(b, totals) },
                    modifier = Modifier.fillMaxWidth().height(6.dp), strokeCap = StrokeCap.Round, drawStopIndicator = {}
                )
                Text("${(Achievements.progress(b, totals) * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
            } else Text(t("✓ הושג", "✓ Earned"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

/** Summary screen: the badges this workout earned. Nothing when there are none. */
@Composable
fun NewBadgesCard(app: WalkRunApp, w: WorkoutEntity) {
    val all by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    if (all.none { it.id == w.id }) return
    val fresh = remember(all, w.id, com.example.walkrun.util.Lang.choice) { Achievements.newIn(w, all) }
    val challenge = remember(all, w.id) { MonthlyChallenges.completedBy(w, all) }
    if (fresh.isEmpty() && challenge == null) return
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3C4), contentColor = Color(0xFF3A2E00))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            challenge?.let { Text(t("🎯 השלמת את ${it.name}: ${it.goal}", "🎯 You completed the ${it.name}: ${it.goal}"), fontWeight = FontWeight.Bold) }
            if (fresh.isNotEmpty()) Text(t("🏅 הישג חדש!", "🏅 New badge!"), fontWeight = FontWeight.Bold)
            fresh.forEach { Text("${it.icon} ${it.title} – ${it.about}") }
        }
    }
}
