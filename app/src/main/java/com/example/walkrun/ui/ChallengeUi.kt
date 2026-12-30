package com.example.walkrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.walkrun.data.MonthlyChallenge
import com.example.walkrun.data.MonthlyChallenges
import com.example.walkrun.util.t

/** The challenge of the month: the goal, the progress and the days left. [onClick]: null when a tap does nothing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChallengeCard(s: MonthlyChallenges.State, onClick: (() -> Unit)? = null) {
    val colors = if (s.done) CardDefaults.cardColors(containerColor = Color(0xFFFFF3C4), contentColor = Color(0xFF3A2E00))
    else CardDefaults.cardColors()
    if (onClick != null) Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = colors) { ChallengeText(s) }
    else Card(modifier = Modifier.fillMaxWidth(), colors = colors) { ChallengeText(s) }
}

@Composable
private fun ChallengeText(s: MonthlyChallenges.State) {
    val c = s.challenge
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("🎯 ${c.name}", style = MaterialTheme.typography.labelLarge)
        Text(c.goal, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        when {
            s.upcoming -> Text(
                if (s.startsIn == 1) t("מתחיל מחר. היעד לפי האימונים שלך עד עכשיו.", "Starts tomorrow. The goal is based on your workouts so far.")
                else t("מתחיל בעוד ${s.startsIn} ימים. היעד לפי האימונים שלך עד עכשיו.", "Starts in ${s.startsIn} days. The goal is based on your workouts so far."),
                style = MaterialTheme.typography.bodySmall
            )
            s.done -> Text(t("✓ השלמת את האתגר. כל הכבוד!", "✓ Challenge completed. Well done!"), fontWeight = FontWeight.Bold)
            else -> {
                LinearProgressIndicator(
                    progress = { s.progress }, modifier = Modifier.fillMaxWidth().height(8.dp),
                    strokeCap = StrokeCap.Round, drawStopIndicator = {}
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(c.soFar(s.value), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text(
                        if (s.daysLeft == 1) t("היום האחרון", "Last day") else t("נשארו ${s.daysLeft} ימים", "${s.daysLeft} days left"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

/** Badges screen: the challenges that were completed, newest first. Nothing when there are none. */
@Composable
fun CompletedChallenges(list: List<MonthlyChallenge>) {
    if (list.isEmpty()) return
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3C4), contentColor = Color(0xFF3A2E00))) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(t("🎯 אתגרים שהשלמת: ${list.size}", "🎯 Completed challenges: ${list.size}"), fontWeight = FontWeight.Bold)
            list.forEach { Text("✓ ${it.name} ${it.month.year} – ${it.goal}") }
        }
    }
}
