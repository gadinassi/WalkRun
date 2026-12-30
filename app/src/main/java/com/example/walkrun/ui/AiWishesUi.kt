package com.example.walkrun.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.walkrun.data.AiGoal
import com.example.walkrun.data.AiWishes
import com.example.walkrun.data.YearReview
import com.example.walkrun.util.t
import java.time.DayOfWeek

/** The goals, the preferred days and a note, for the request to the AI. All of them are optional. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiWishesEditor(w: AiWishes, offered: Set<AiGoal>, onChange: (AiWishes) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(t("🎯 מה המטרות שלך?", "🎯 What are your goals?"), fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AiGoal.entries.filter { it in offered }.forEach { g ->
                val on = g in w.goals
                FilterChip(on, { onChange(w.copy(goals = if (on) w.goals - g else w.goals + g)) }, { Text(g.label) }, colors = strongChips())
            }
        }
        // Closed until it is needed, so the dialog stays short and the keyboard does not open by itself.
        var noteOpen by rememberSaveable { mutableStateOf(w.note.isNotEmpty()) }
        if (!noteOpen) TextButton(onClick = { noteOpen = true }) { Text(t("+ מטרה אחרת או הערה", "+ Another goal or a note")) }
        else OutlinedTextField(
            w.note, { onChange(w.copy(note = it.take(AiWishes.MAX_NOTE))) }, modifier = Modifier.fillMaxWidth(), maxLines = 3,
            label = { Text(t("מטרה אחרת או הערה", "Another goal or a note")) },
            placeholder = { Text(t("למשל: מרוץ 5 ק\"מ ב-20 במרץ", "For example: a 5K race on 20 March")) }
        )
        Text(t("📅 באילו ימים נוח לך להתאמן?", "📅 Which days suit you?"), fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AiWishes.WEEK.forEach { d ->
                val on = d in w.days
                val name = YearReview.DAYS.getValue(d)
                Box(
                    Modifier.weight(1f).aspectRatio(1f).clip(CircleShape)
                        .then(
                            if (on) Modifier.background(MaterialTheme.colorScheme.primary)
                            else Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        )
                        .toggleable(on, role = Role.Checkbox) { onChange(w.copy(days = if (on) w.days - d else w.days + d)) }
                        .semantics { contentDescription = name },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        shortDay(d), modifier = Modifier.clearAndSetSemantics {}, fontWeight = FontWeight.Bold,
                        color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Text(
            if (w.days.isEmpty()) t("לא נבחרו ימים, ולכן ה-AI יחליט.", "No days chosen, so the AI decides.")
            else t("האימונים יתוכננו רק בימים: ${AiWishes.names(w.days)}.", "Workouts will be planned only on: ${AiWishes.names(w.days)}."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** A chosen chip in the same blue as the chosen days: the pale color of the theme is hard to see on a card. */
@Composable
internal fun strongChips() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary
)

private fun shortDay(d: DayOfWeek): String = when (d) {
    DayOfWeek.SUNDAY -> t("א", "Su")
    DayOfWeek.MONDAY -> t("ב", "Mo")
    DayOfWeek.TUESDAY -> t("ג", "Tu")
    DayOfWeek.WEDNESDAY -> t("ד", "We")
    DayOfWeek.THURSDAY -> t("ה", "Th")
    DayOfWeek.FRIDAY -> t("ו", "Fr")
    DayOfWeek.SATURDAY -> t("ש", "Sa")
}
