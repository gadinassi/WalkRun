package com.example.walkrun.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.walkrun.WalkRunApp
import com.example.walkrun.tracking.TrackingStore
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.example.walkrun.report.WeeklyReportReceiver
import java.util.Locale
import com.example.walkrun.data.DisplaySettings
import com.example.walkrun.AiPlanRequest
import com.example.walkrun.StartRequest
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.report.WalkRunWidget
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.update.AppUpdate
import com.example.walkrun.util.t

@Composable
fun AppNav(app: WalkRunApp) {
    var start by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        start = if (app.settings.account.first() == null) "login" else "home"
    }
    val startRoute = start
    if (startRoute == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    val nav = rememberNavController()
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()

    // After a workout is saved (from the screen or from the notification), open its summary.
    LaunchedEffect(tracking.lastSavedWorkoutId) {
        val id = tracking.lastSavedWorkoutId ?: return@LaunchedEffect
        TrackingStore.consumeSaved()
        nav.navigate("summary/$id") { popUpTo("home") }
    }
    val context = LocalContext.current
    LaunchedEffect(tracking.discardedMinKm) {
        val min = tracking.discardedMinKm ?: return@LaunchedEffect
        TrackingStore.consumeSaved()
        Toast.makeText(
            context,
            t(
                "האימון קצר מ-${String.format(Locale.US, "%.2f", min)} ק\"מ ולא נשמר בהיסטוריה.",
                "Workout shorter than ${String.format(Locale.US, "%.2f", min)} km was not saved to history."
            ),
            Toast.LENGTH_LONG
        ).show()
        nav.popBackStack("home", inclusive = false)
    }
    // The weekly report alarm. Setting it again is harmless; it keeps it after an update.
    // The widget ▶: start a workout (asks for permissions first when needed).
    val starter = rememberWorkoutStarter { nav.navigate("record") { launchSingleTop = true } }
    val startRequested by StartRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(startRequested) {
        if (!startRequested) return@LaunchedEffect
        // Like the card on the home screen: the workout of today from the plan, and without one a free workout.
        val today = LocalDate.now()
        val next = app.nextWorkout(app.workouts.allOnce(), today)?.takeIf { it.isFor(today) }
        // Only now: the change stops this effect at its next wait.
        StartRequest.pending.value = false
        if (TrackingStore.state.value.status == TrackingStatus.IDLE) {
            starter(next?.type ?: WorkoutType.WALK, null, next?.key)
        }
        else nav.navigate("record") { launchSingleTop = true }
    }
    // The reminder of the AI plan was tapped, or an answer was shared to the app: open the plan (after the first sign-in screen).
    var sharedPlan by remember { mutableStateOf<String?>(null) }
    val planRequest by AiPlanRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(planRequest) {
        val r = planRequest ?: return@LaunchedEffect
        if (app.settings.account.first() == null) return@LaunchedEffect
        AiPlanRequest.pending.value = null
        sharedPlan = r.text
        // Already there, for example after the request was sent from it: the open screen reads the text. A second one would lose it.
        if (nav.currentBackStackEntry?.destination?.route?.startsWith("ai_plan") != true) nav.navigate("ai_plan") { popUpTo("home"); launchSingleTop = true }
    }
    // The widget: now, and after every change of the plans or the workouts.
    LaunchedEffect(Unit) {
        val s = app.settings
        combine(listOf<Flow<Any?>>(s.aiPlan, s.wizardProgram, s.wizardDone, s.planActive, s.planDone, s.aiPlanReminder, app.workouts.all)) { it.toList() }
            .distinctUntilChanged().collect { WalkRunWidget.refresh(context) }
    }
    LaunchedEffect(Unit) {
        WeeklyReportReceiver.schedule(context)
        runCatching { com.example.walkrun.report.PlanReminders.schedule(app) }
        // Best times of workouts saved before personal records existed.
        runCatching { app.workouts.backfillBests() }
        // One time: climb, max speed and trend text of workouts saved before the 29.11.2026 fix.
        runCatching {
            if (app.settings.statsFixVersion.first() < 1) {
                app.workouts.recalcStats()
                app.settings.setStatsFixVersion(1)
            }
        }
        // Weather for recent workouts saved without it (no internet at the start, or older workouts).
        runCatching { app.workouts.backfillWeather() }
        // The newest weight from a scale or health app, when there is a new weighing.
        runCatching { com.example.walkrun.report.HealthSync.syncWeight(app) }
    }

    // Look for a newer version when the app comes to the front (at most twice a day, see AppUpdate).
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) { AppUpdate.checkIfDue(app) }
    }

    NavHost(navController = nav, startDestination = startRoute) {
        composable("login") {
            LoginScreen(app, onSignedIn = {
                nav.navigate("home") { popUpTo("login") { inclusive = true } }
            })
        }
        composable("home") {
            HomeScreen(
                app = app,
                onOpenWorkout = { nav.navigate("summary/$it") },
                onSettings = { nav.navigate("settings") },
                onRecording = { nav.navigate("record") { launchSingleTop = true } },
                onRecords = { nav.navigate("records") },
                onStats = { nav.navigate("stats") },
                onShoes = { nav.navigate("shoes") },
                onPlan = { nav.navigate("plan") },
                onRoutes = { nav.navigate("routes") },
                onWizard = { nav.navigate("wizard") },
                onProgram = { nav.navigate("program") },
                onBadges = { nav.navigate("badges") },
                onHistory = { nav.navigate("history") },
                onYear = { nav.navigate("year?y=$it") },
                onAiPlan = { nav.navigate("ai_plan") }
            )
        }
        composable("stats") {
            StatsScreen(app, onBack = { nav.popBackStack() }, onYear = { nav.navigate("year") }, onBadges = { nav.navigate("badges") },
                onRecords = { nav.navigate("records") }, onAiPlan = { nav.navigate("ai_plan") }, onWeight = { nav.navigate("weight") })
        }
        composable("records") {
            RecordsScreen(
                app, onBack = { nav.popBackStack() }, onOpenWorkout = { nav.navigate("summary/$it") },
                onSegments = { nav.navigate("segments") }
            )
        }
        composable("segments") {
            SegmentsScreen(app, onBack = { nav.popBackStack() }, onOpenWorkout = { nav.navigate("summary/$it") })
        }
        composable("record") {
            val display by app.settings.display.collectAsStateWithLifecycle(initialValue = DisplaySettings())
            RecordScreen(keepScreenOn = display.keepScreenOn, onBack = { nav.popBackStack() })
        }
        composable(
            "summary/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType })
        ) { entry ->
            SummaryScreen(
                app = app,
                id = entry.arguments?.getLong("id") ?: 0L,
                onBack = { nav.popBackStack() },
                onRecording = { nav.navigate("record") { popUpTo("home") } },
                onPlan = { gemini -> nav.navigate("ai_plan?ask=${if (gemini) "gemini" else "share"}") }
            )
        }
        composable("settings") {
            SettingsScreen(
                app = app,
                onBack = { nav.popBackStack() },
                onSignedOut = {
                    nav.navigate("login") { popUpTo(nav.graph.id) { inclusive = true } }
                },
                onShoes = { nav.navigate("shoes") },
                onWeight = { nav.navigate("weight") }
            )
        }
        composable("weight") {
            WeightScreen(app, onBack = { nav.popBackStack() }, onSettings = { nav.navigate("settings") })
        }
        composable("shoes") {
            ShoesScreen(app, onBack = { nav.popBackStack() })
        }
        composable("routes") {
            PlannedRoutesScreen(
                app, onBack = { nav.popBackStack() }, onNew = { nav.navigate("route_new") },
                onRecording = { nav.navigate("record") { launchSingleTop = true } }
            )
        }
        composable("route_new") {
            RoutePlannerScreen(app, onBack = { nav.popBackStack() })
        }
        composable("wizard") {
            WizardScreen(app, onBack = { nav.popBackStack() }, onRecording = { nav.navigate("record") { launchSingleTop = true } },
                onProgram = { nav.navigate("program") { popUpTo("home") } })
        }
        composable("program") {
            ProgramScreen(app, onBack = { nav.popBackStack() }, onRecording = { nav.navigate("record") { launchSingleTop = true } })
        }
        composable("history") {
            HistoryScreen(app, onBack = { nav.popBackStack() }, onOpenWorkout = { nav.navigate("summary/$it") },
                onRecording = { nav.navigate("record") { launchSingleTop = true } })
        }
        composable("badges") {
            AchievementsScreen(app, onBack = { nav.popBackStack() })
        }
        composable("year?y={y}", arguments = listOf(navArgument("y") { type = NavType.IntType; defaultValue = 0 })) { entry ->
            YearScreen(app, startYear = entry.arguments?.getInt("y")?.takeIf { it > 0 }, onBack = { nav.popBackStack() })
        }
        composable("ai_plan?ask={ask}", arguments = listOf(navArgument("ask") { type = NavType.StringType; nullable = true; defaultValue = null })) { entry ->
            // Only the screen on top reads the text: one that is just closing would take it and lose it.
            val top by nav.currentBackStackEntryAsState()
            AiPlanScreen(app, ask = entry.arguments?.getString("ask"), sharedText = sharedPlan.takeIf { top?.id == entry.id }, onSharedTextUsed = { sharedPlan = null }, onBack = { nav.popBackStack() },
                onRecording = { nav.navigate("record") { launchSingleTop = true } })
        }
        composable("plan") {
            PlanScreen(app, onBack = { nav.popBackStack() }, onRecording = { nav.navigate("record") { launchSingleTop = true } })
        }
    }
}
