package com.example.walkrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.TrackPointEntity
import com.example.walkrun.data.Analysis
import androidx.compose.material3.FilterChip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.toArgb
import com.example.walkrun.report.GpxExport
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.tracking.LatLon
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore
import com.example.walkrun.util.Format
import com.example.walkrun.util.t
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private const val MAX_TITLE = 40

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SummaryScreen(app: WalkRunApp, id: Long, onBack: () -> Unit, onRecording: () -> Unit, onPlan: (gemini: Boolean) -> Unit = {}) {
    var workout by remember { mutableStateOf<WorkoutEntity?>(null) }
    var segments by remember { mutableStateOf<List<List<LatLon>>>(emptyList()) }
    var points by remember { mutableStateOf<List<TrackPointEntity>>(emptyList()) }
    var heatMap by remember { mutableStateOf(false) }
    /** Part of the route chosen for a new segment (meters from the start), shown in orange. */
    var segRange by remember { mutableStateOf<ClosedFloatingPointRange<Float>?>(null) }
    var compared by remember { mutableStateOf<WorkoutEntity?>(null) }
    var notFound by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editTitle by remember { mutableStateOf(false) }
    var titleDraft by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()
    val start = rememberWorkoutStarter(onRecording)

    LaunchedEffect(id) {
        val w = app.workouts.getWorkout(id)
        if (w == null) {
            notFound = true
            return@LaunchedEffect
        }
        points = app.workouts.getPoints(id)
        segments = points
            .groupBy { it.segment }
            .toSortedMap()
            .values
            .map { seg -> seg.map { LatLon(it.lat, it.lon) } }
        compared = w.comparedToId?.let { app.workouts.getWorkout(it) }
        workout = w
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("סיכום פעילות", "Workout summary")) },
                navigationIcon = { TextButton(onClick = onBack) { Text(t("חזרה", "Back")) } }
            )
        }
    ) { padding ->
        val w = workout
        if (w == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (notFound) Text(t("הפעילות לא נמצאה.", "Workout not found.")) else CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val routeColor = MaterialTheme.colorScheme.primary.toArgb()
            if (segments.isNotEmpty()) {
                // Pace heat map: each ~100 m piece colored by its pace against the workout average.
                val heat = remember(points) {
                    val avg = Format.avgPace(w.durationMs, w.distanceM)
                    if (avg == null) null
                    else Analysis.pacePieces(points).map { (pts, pace) -> pts to Analysis.heatColor(pace, avg) }
                }
                OsmMap(
                    segments = segments,
                    reference = emptyList(),
                    followLast = false,
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                    colored = segRange?.let { r ->
                        // The whole route in the theme color, and the chosen part in orange on top.
                        segments.map { it to routeColor } + listOf(
                            points.filter { it.distanceM in r.start..r.endInclusive }.map { LatLon(it.lat, it.lon) } to 0xFFFF8F00.toInt()
                        )
                    } ?: if (heatMap) heat else null
                )
                if (heat != null && heat.size > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !heatMap, onClick = { heatMap = false }, label = { Text(t("מסלול", "Route")) })
                        FilterChip(selected = heatMap, onClick = { heatMap = true }, label = { Text(t("מפת קצב", "Pace map")) })
                        if (heatMap) HeatLegend()
                    }
                }
            }
            // Route title: tap to add or change it. All workouts of the same route get it.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    w.title ?: t("מסלול ללא שם", "Unnamed route"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (w.title == null) MaterialTheme.colorScheme.outline else Color.Unspecified,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { titleDraft = w.title ?: ""; editTitle = true }) {
                    Icon(Icons.Filled.Edit, contentDescription = t("עריכת שם המסלול", "Edit route name"))
                }
            }
            Text(
                "${WorkoutType.from(w.type).label} · ${Format.date(w.startTime)}",
                style = MaterialTheme.typography.titleMedium
            )
            com.example.walkrun.report.Weather.line(w)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            StatGrid(
                listOf(
                    t("זמן", "Time") to Format.duration(w.durationMs),
                    t("מרחק (ק\"מ)", "Distance (km)") to Format.km(w.distanceM),
                    t("קצב ממוצע", "Avg pace") to Format.pace(Format.avgPace(w.durationMs, w.distanceM)),
                    t("מהירות מרבית (קמ\"ש)", "Max speed (km/h)") to String.format(Locale.US, "%.1f", w.maxSpeedMps * 3.6),
                    (if (w.stepsEstimated) t("צעדים (הערכה)", "Steps (est.)") else t("צעדים", "Steps")) to w.steps.toString(),
                    t("קלוריות (הערכה)", "Calories (est.)") to w.calories.roundToInt().toString(),
                    t("טיפוס (מ')", "Climb (m)") to w.elevationGainM.roundToInt().toString()
                ) + listOfNotNull(com.example.walkrun.data.Training.cadence(w)?.let { t("צעדים לדקה", "Steps/min") to it.toString() })
            )
            WorkoutLoadLine(app, w)

            PlanAfterWorkoutCard(app, w, onPlan)

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("מגמה", "Trend"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TrendBadge(w.trend)
                    }
                    // Saved in the language of that day: hide it when it does not match the current one.
                    w.trendText?.takeIf { s -> s.any { it in '֐'..'׿' } == com.example.walkrun.util.Lang.isHebrew }?.let { Text(it) }
                    compared?.let {
                        Text(
                            t("הושווה ל: ${WorkoutType.from(it.type).label} מתאריך ${Format.date(it.startTime)}",
                                "Compared with: ${WorkoutType.from(it.type).label} from ${Format.date(it.startTime)}"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            WorkoutShoeRow(app, w.id, w.shoeId) {
                scope.launch { workout = app.workouts.getWorkout(w.id) }
            }

            if (w.records.isNotEmpty()) {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3C4), contentColor = Color(0xFF3A2E00))
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(t("🏆 שיא אישי חדש", "🏆 New personal best"), fontWeight = FontWeight.Bold)
                        w.records.forEach { Text("${it.label}: ${it.display(w)}") }
                    }
                }
            }

            NewBadgesCard(app, w)

            SplitsSection(app, w)

            val userProfile by app.settings.profile.collectAsStateWithLifecycle(initialValue = com.example.walkrun.data.UserProfile())
            HeartRateCard(points, w.avgHr, w.maxHr, com.example.walkrun.tracking.HrZones.maxHr(userProfile.age))
            WatchHrImport(app, w) { updated ->
                scope.launch {
                    points = app.workouts.getPoints(id)
                    workout = updated
                }
            }

            val profile = remember(points) { Analysis.elevationProfile(points) }
            ElevationCard(profile, w.elevationGainM)

            WorkoutSegmentsCard(app, w)
            CreateSegmentCard(app, points) { segRange = it }

            Button(
                onClick = { start(WorkoutType.from(w.type), w.id, null) },
                enabled = tracking.status == TrackingStatus.IDLE && segments.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text(t("חזור על המסלול והשווה", "Repeat this route and compare")) }

            Button(
                onClick = { scope.launch { com.example.walkrun.report.ShareCard.toWhatsApp(context, w, points) } },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366), contentColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) { Text(t("שיתוף ב-WhatsApp", "Share on WhatsApp")) }

            AiWorkoutButton(app, w)

            if (points.size > 1) {
                OutlinedButton(
                    onClick = { GpxExport.share(context, w, points) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(t("ייצוא GPX (Strava, Garmin)", "Export GPX (Strava, Garmin)")) }
            }

            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                Text(t("מחיקת הפעילות", "Delete workout"))
            }
        }
    }

    if (editTitle) {
        AlertDialog(
            onDismissRequest = { editTitle = false },
            title = { Text(t("שם המסלול", "Route name")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = titleDraft,
                        onValueChange = { titleDraft = it.take(MAX_TITLE) },
                        singleLine = true,
                        placeholder = { Text(t("לדוגמה: סיבוב בפארק", "For example: Park loop")) }
                    )
                    Text(
                        t("השם יופיע בכל הפעילויות של המסלול הזה.", "The name will appear on every workout on this route."),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    editTitle = false
                    val current = workout ?: return@TextButton
                    scope.launch {
                        app.workouts.setRouteTitle(current, titleDraft)
                        workout = app.workouts.getWorkout(current.id)
                    }
                }) { Text(t("שמירה", "Save")) }
            },
            dismissButton = { TextButton(onClick = { editTitle = false }) { Text(t("ביטול", "Cancel")) } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(t("למחוק את הפעילות?", "Delete this workout?")) },
            text = { Text(t("אי אפשר לשחזר פעילות שנמחקה.", "A deleted workout can't be restored.")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        app.workouts.delete(id)
                        onBack()
                    }
                }) { Text(t("מחיקה", "Delete")) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(t("ביטול", "Cancel")) } }
        )
    }
}
