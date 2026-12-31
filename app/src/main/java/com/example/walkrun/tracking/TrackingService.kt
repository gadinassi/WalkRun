package com.example.walkrun.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.example.walkrun.MainActivity
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.AnnounceSettings
import android.util.Log
import com.example.walkrun.data.TrackPointEntity
import com.example.walkrun.data.TrainingSettings
import com.example.walkrun.data.ShoeWear
import com.example.walkrun.data.PlanSession
import com.example.walkrun.data.TrainingPlan
import com.example.walkrun.data.PlannedRouteEntity
import com.example.walkrun.data.RouteNavigator
import com.example.walkrun.data.RouteSnapper
import com.example.walkrun.data.Trend
import com.example.walkrun.data.Week
import com.example.walkrun.report.Reports
import com.example.walkrun.report.HealthSync
import com.example.walkrun.report.WalkRunWidget
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.util.Format
import com.example.walkrun.util.t
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Foreground service that records one workout:
 * GPS location, distance, speed, steps, climb, calories, voice announcements and route comparison.
 */
class TrackingService : LifecycleService(), SensorEventListener {

    companion object {
        const val ACTION_START = "com.example.walkrun.START"
        const val ACTION_PAUSE = "com.example.walkrun.PAUSE"
        const val ACTION_RESUME = "com.example.walkrun.RESUME"
        const val ACTION_STOP = "com.example.walkrun.STOP"
        private const val EXTRA_TYPE = "type"
        private const val EXTRA_GHOST_ID = "ghost_id"
        private const val EXTRA_PLAN = "plan_session"
        /** Program value for a planned route: "route:<id>". */
        const val ROUTE_PREFIX = "route:"
        private const val NOTIF_ID = 1

        private const val MAX_ACCURACY_M = 25f
        private const val MIN_STEP_M = 2.0
        private const val MAX_SPEED_MPS = 12.0
        // Climb thresholds. The barometer at 1 m counted 84 m of climb on a walk whose altitude
        // varied by only 18 m (pressure noise, sampled 5 times a second). Now one sample per point.
        const val BARO_CLIMB_THRESHOLD_M = 3.0
        const val GPS_CLIMB_THRESHOLD_M = 4.0
        private const val GHOST_TOLERANCE_MS = 5_000L
        private const val ALERT_INTERVAL_MS = 60_000L
        private const val OFF_ROUTE_M = 50f
        private const val MIN_ANNOUNCE_GAP_MS = 30_000L
        private const val PACE_WINDOW_MS = 30_000L
        /** 2.2 m/s = 7.9 km/h = pace 7:35 per km. Faster on average = run. */
        private const val RUN_SPEED_MPS = 2.2
        /** A run is held at most this long after its time ends. */
        private const val MAX_RUN_EXTEND_MS = 10 * 60_000L
        private const val AUTO_TYPE_MIN_M = 200.0
        private const val MIN_PACE_DISTANCE_M = 20.0
        /** No accepted movement for this long = the user stopped. */
        private const val AUTO_PAUSE_MS = 12_000L
        private const val AUTO_RESUME_M = 15f
        private const val PACE_ALERT_GAP_MS = 60_000L
        private const val PACE_ALERT_MIN_M = 200.0
        /** The pace is an average of half a minute, so in a new phase it is not checked before this. */
        private const val PHASE_SETTLE_MS = 45_000L
        private const val PHASE_ENDING_MS = 20_000L
        /** The heart rate goes up slowly: a low one is not mentioned before this. */
        private const val PULSE_WARMUP_MS = 5 * 60_000L
        /** At most one new way to the destination in this time (also between tries without internet). */
        private const val REROUTE_GAP_MS = 20_000L

        /** [planKey]: a training plan session ("2-3") whose intervals this workout follows. */
        fun start(context: Context, type: WorkoutType, ghostWorkoutId: Long?, planKey: String? = null) {
            val intent = Intent(context, TrackingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_TYPE, type.name)
                .putExtra(EXTRA_GHOST_ID, ghostWorkoutId ?: -1L)
                .putExtra(EXTRA_PLAN, planKey)
            ContextCompat.startForegroundService(context, intent)
        }

        fun send(context: Context, action: String) {
            context.startService(Intent(context, TrackingService::class.java).setAction(action))
        }
    }

    private lateinit var fused: FusedLocationProviderClient
    private lateinit var sensorManager: SensorManager
    private lateinit var voice: VoiceAnnouncer
    private val app get() = application as WalkRunApp

    // Configuration of the current workout
    private var type = WorkoutType.WALK
    private var profile = UserProfile()
    private var announce = AnnounceSettings()
    private var ghost: GhostComparator? = null
    private var ghostId: Long? = null
    private var routeId: Long? = null
    /** A repeated route keeps the title of the route. */
    private var routeTitle: String? = null

    // Workout state
    private var status = TrackingStatus.IDLE
    private var startWallTime = 0L
    private var activeAccumMs = 0L
    private var segmentStartRealtime = 0L
    private var segment = 0
    private var distanceM = 0.0
    private var currentSpeed = 0f
    private var speedWindow = SpeedWindow()
    private var activeKcal = 0.0
    private var lastLoc: Location? = null
    private var lastAlt: Double? = null
    private var lastAcceptRealtime = 0L
    private val points = mutableListOf<TrackPointEntity>()
    private val segments = mutableListOf<MutableList<LatLon>>()
    /** Read-only copy of [segments] for the UI. Updated only when the route changes, not on every tick. */
    private var segmentsSnapshot: List<List<LatLon>> = emptyList()

    // Steps
    private var useStepSensor = false
    private var stepsAccum = 0
    private var lastStepCounter: Float? = null
    /** (realtime ms, steps) of the last 30 seconds of sensor events, for the live cadence. */
    private val stepTimes = ArrayDeque<Pair<Long, Int>>()

    // Altitude
    private var hasBarometer = false
    private var baroAlt: Double? = null
    private var elevation = ElevationGainTracker(GPS_CLIMB_THRESHOLD_M)

    // Announcements and comparison
    private var nextAnnounceDistance = 0.0
    private var nextAnnounceMs = 0L
    private var ghostState = 0 // -1 = faster, 1 = slower, 0 = unknown
    private var lastGhostAlert = 0L
    private var lastOffRouteAlert = 0L
    private var lastStatusAnnounce = 0L
    /** Weekly goal and the distance of this week's saved workouts, in meters. 0 = no goal. */
    private var goalM = 0.0
    private var weekDoneM = 0.0
    private var goalAnnounced = false
    /** Monthly goal and the distance of this month's saved workouts, in meters. 0 = no goal. */
    private var monthGoalM = 0.0
    private var monthDoneM = 0.0
    private var monthGoalAnnounced = false
    /** Next week / month total (m) at which the goal is reminded: every 5 km of the week, every 10 km of the month. */
    private var nextWeekRemindM = 0.0
    private var nextMonthRemindM = 0.0

    // Training: auto-pause, pace alert, intervals
    private var training = TrainingSettings()
    /** True while the workout is paused because the user stopped moving (not the pause button). */
    private var autoPaused = false
    private var lastPaceAlert = 0L
    private var intervals: Intervals? = null
    private var intervalPhase = -1
    private var intervalWarned = -1
    /** The current interval phase is a run. */
    private var intervalPhaseWork = false
    /** Time the program clock is held back, because the user kept running after a run ended. */
    private var intervalShiftMs = 0L
    /** Held time in the current run, to stop holding after [MAX_RUN_EXTEND_MS]. */
    private var runExtendedMs = 0L
    private var runExtending = false
    private var kmSplitter = KmSplitter()
    /** The training plan session of this workout. Null = a free workout. */
    private var planSession: PlanSession? = null
    /** A workout made by the workout wizard. Null = none. */
    private var wizard: com.example.walkrun.data.WizardWorkout? = null
    /** Today's workout of the plan from an AI app. Null = none. */
    private var aiDay: com.example.walkrun.data.AiDay? = null
    private var aiDayDone = false
    /** The voice follows the pace and the heart rate of [aiDay]. */
    private var aiGuide = false
    private var liveGuide = LiveGuide()
    private var halfway = Halfway()
    /** When the interval phase now began (elapsedRealtime). */
    private var phaseSince = 0L

    // Heart rate
    private val hrMonitor by lazy { HeartRateMonitor(this) }
    /** Weather at the start, asked once at the first location. */
    private var weather: com.example.walkrun.report.Weather.Now? = null
    private var weatherAsked = false

    private var hrSum = 0L
    private var hrCount = 0
    private var hrMax = 0
    private var userMaxHr = 180

    // Planned route navigation
    private var route: PlannedRouteEntity? = null
    /** The way to the destination now. It is calculated again when the user leaves it. */
    private var nav: RouteNavigator? = null
    private var nextTurn = 0
    private var turnFarWarned = -1
    private var turnNearWarned = -1
    private var rerouteJob: Job? = null
    private var lastReroute = 0L
    private var lastRerouteVoice = 0L
    private var lastOffRouteNav = 0L
    private var navText: String? = null

    private var tickJob: Job? = null
    private var stopJob: Job? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach { onLocation(it) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
        sensorManager = getSystemService(SensorManager::class.java)
        voice = VoiceAnnouncer(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START -> if (status == TrackingStatus.IDLE) {
                stopJob?.cancel()
                stopJob = null
                reset()
                type = WorkoutType.from(intent.getStringExtra(EXTRA_TYPE))
                status = TrackingStatus.RECORDING
                startWallTime = System.currentTimeMillis()
                segmentStartRealtime = SystemClock.elapsedRealtime()
                if (!startForegroundSafe()) return START_NOT_STICKY
                val g = intent.getLongExtra(EXTRA_GHOST_ID, -1L).takeIf { it > 0 }
                // The program: a plan session key ("2-3") or a planned route ("route:12").
                val program = intent.getStringExtra(EXTRA_PLAN)
                planSession = TrainingPlan.byKey(program)
                wizard = com.example.walkrun.data.WizardWorkout.decode(program)
                aiDay = com.example.walkrun.data.AiDay.byKey(program)
                aiDayDone = false
                val routeId = program?.removePrefix(ROUTE_PREFIX)?.takeIf { program.startsWith(ROUTE_PREFIX) }?.toLongOrNull()
                lifecycleScope.launch { begin(g, routeId) }
            } else {
                // A workout is already active. The request is ignored, but the system requires
                // startForeground() after every startForegroundService(), else the app is stopped.
                runCatching {
                    ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), foregroundType())
                }
            }
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_STOP -> lifecycleScope.launch { finish() }
        }
        if (status == TrackingStatus.IDLE && stopJob == null && intent?.action != ACTION_STOP) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopSensorsAndLocation()
        voice.shutdown()
        super.onDestroy()
    }

    // ---------------- Lifecycle of a workout ----------------

    private fun reset() {
        ghost = null; ghostId = null; routeId = null; routeTitle = null
        activeAccumMs = 0; segment = 0; distanceM = 0.0; currentSpeed = 0f; speedWindow = SpeedWindow(); activeKcal = 0.0
        lastLoc = null; lastAlt = null; lastAcceptRealtime = 0L
        points.clear(); segments.clear(); segments.add(mutableListOf()); refreshSegmentsSnapshot()
        useStepSensor = false; stepsAccum = 0; lastStepCounter = null; stepTimes.clear()
        hasBarometer = false; baroAlt = null; elevation = ElevationGainTracker(GPS_CLIMB_THRESHOLD_M)
        ghostState = 0; lastGhostAlert = 0L; lastOffRouteAlert = 0L; lastStatusAnnounce = 0L
        goalM = 0.0; weekDoneM = 0.0; goalAnnounced = false
        monthGoalM = 0.0; monthDoneM = 0.0; monthGoalAnnounced = false
        autoPaused = false; lastPaceAlert = 0L; intervals = null; intervalPhase = -1; intervalWarned = -1
        intervalPhaseWork = false; intervalShiftMs = 0L; runExtendedMs = 0L; runExtending = false
        aiGuide = false; phaseSince = 0L
        liveGuide = LiveGuide()
        halfway = Halfway()
        kmSplitter = KmSplitter()
        hrSum = 0; hrCount = 0; hrMax = 0
        HeartRateHub.clear()
        route = null; nav = null; rerouteJob?.cancel(); rerouteJob = null
        nextTurn = 0; turnFarWarned = -1; turnNearWarned = -1
        lastReroute = 0L; lastRerouteVoice = 0L; lastOffRouteNav = 0L
        navText = null
    }

    /**
     * Voice guidance to the destination of a planned route: turns ahead and the arrival.
     * When the user leaves the way, a new one is calculated from the current location (see [reroute]).
     */
    private fun checkRouteGuidance(loc: Location) {
        val n = nav ?: return
        if (n.arrived) return
        val here = LatLon(loc.latitude, loc.longitude)
        n.onLocation(here)
        if (n.needsReroute) reroute(n, here)
        if (n.offRoute) {
            navText = if (rerouteJob?.isActive == true) t("מחשב מסלול חדש ליעד...", "Calculating a new route...")
            else t("מחוץ למסלול · ${n.offM.toInt()} מ'", "Off route · ${n.offM.toInt()} m")
            return
        }
        guide(n)
    }

    /** The next turn, or the distance left, on the way the user follows now. */
    private fun guide(n: RouteNavigator) {
        if (n.arrived) {
            rerouteJob?.cancel()
            voice.speak(t("הגעת לסוף המסלול.", "You reached the end of the planned route."))
            navText = t("הגעת לסוף המסלול", "End of route reached")
            return
        }
        while (nextTurn < n.turns.size && n.turns[nextTurn].atM < n.alongM - 10) nextTurn++
        val turn = n.turns.getOrNull(nextTurn)
        navText = if (turn != null) {
            val d = turn.atM - n.alongM
            if (d in 40.0..120.0 && turnFarWarned != nextTurn) {
                turnFarWarned = nextTurn
                voice.speak(t("עוד ${((d / 10).toInt() * 10)} מטר ${turn.speech}.", "In ${((d / 10).toInt() * 10)} meters, ${turn.speech.replaceFirstChar { it.lowercase() }}."))
            }
            if (d <= 25 && turnNearWarned != nextTurn) {
                turnNearWarned = nextTurn
                voice.speak("${turn.speech}.")
            }
            t("בעוד ${d.toInt().coerceAtLeast(0)} מ' ${turn.speech}", "In ${d.toInt().coerceAtLeast(0)} m ${turn.speech.replaceFirstChar { it.lowercase() }}")
        } else t("ישר עד הסוף · נותרו ${Format.km(n.leftM)} ק\"מ", "Straight to the end · ${Format.km(n.leftM)} km left")
    }

    /**
     * A new way from [here], through the stops not reached yet, to the destination. It replaces the way chosen at
     * the start: the map, the turns, the distance left and the progress follow it.
     * Without internet the old way stays, and the next locations try again.
     */
    private fun reroute(n: RouteNavigator, here: LatLon) {
        val r = route ?: return
        val now = SystemClock.elapsedRealtime()
        if (rerouteJob?.isActive == true || (lastReroute != 0L && now - lastReroute < REROUTE_GAP_MS)) return
        lastReroute = now
        rerouteJob = lifecycleScope.launch {
            val points = n.waypointsFrom(here)
            // A route planned with straight lines stays that way, and nothing is sent to the server.
            val path = if (r.onStreets) RouteSnapper.route(points) else points
            // Meanwhile the workout ended, or the user came back to the way.
            if (nav !== n || !n.offRoute || (status != TrackingStatus.RECORDING && status != TrackingStatus.PAUSED)) return@launch
            val time = SystemClock.elapsedRealtime()
            if (path == null || path.size < 2) {
                navText = t("מחוץ למסלול · ${n.offM.toInt()} מ'", "Off route · ${n.offM.toInt()} m")
                if (lastOffRouteNav == 0L || time - lastOffRouteNav > ALERT_INTERVAL_MS) {
                    lastOffRouteNav = time
                    voice.speak(t("יצאת מהמסלול. אין חיבור לאינטרנט, והמסלול עוד לא התעדכן.", "You left the route. No connection to update the route."))
                }
                return@launch
            }
            n.replacePath(path, here, distanceM)
            nextTurn = 0; turnFarWarned = -1; turnNearWarned = -1
            if (lastRerouteVoice == 0L || time - lastRerouteVoice > ALERT_INTERVAL_MS) {
                lastRerouteVoice = time
                voice.speak(t("יש מסלול חדש ליעד. נשארו ${Format.distanceSpeech(n.leftM)}.", "Route updated. ${Format.distanceSpeech(n.leftM)} left."))
            }
            guide(n)
            publish()
        }
    }

    private suspend fun begin(requestedGhostId: Long?, plannedRouteId: Long? = null) {
        plannedRouteId?.let { id ->
            app.workouts.getPlannedRoute(id)?.let { r ->
                route = r
                nav = RouteNavigator(r.points, r.targets)
                routeTitle = r.name
            }
        }
        weather = null
        weatherAsked = false
        // Calories use the weight: take a new weighing from a scale app first.
        com.example.walkrun.report.HealthSync.syncWeight(app)
        profile = app.settings.profile.first()
        announce = app.settings.announce.first()
        voice.duckMusic = announce.duckMusic
        voice.choice = app.settings.voice.first()
        userMaxHr = HrZones.maxHr(profile.age)
        app.settings.hrDevice.first()?.let { (address, _) -> hrMonitor.connect(address) }
        training = app.settings.training.first()
        aiGuide = aiDay != null && app.settings.aiGuide.first()
        // The plan says how often to report. With the reports switched off in the settings, they stay off.
        if (aiGuide) announce = com.example.walkrun.data.AiTuning.apply(announce, aiDay?.voice)
        // A plan session has its own intervals, in place of the intervals in the settings.
        // A day of the AI plan without rounds has no intervals at all.
        intervals = if (aiDay != null) aiDay?.intervals() else wizard?.intervals() ?: planSession?.intervals() ?: if (training.intervals && training.intervalsByTime) {
            IntervalPlanner.plan(training.totalMin * 60, training.workSec, training.warmupSec, training.cooldownSec)?.intervals()
        } else if (training.intervals) {
            Intervals(training.workSec * 1000L, training.restSec * 1000L, training.repeats.coerceAtLeast(1))
        } else null
        intervals = intervals?.withMinWarmup()
        val goals = app.settings.reports.first()
        goalM = goals.weeklyGoalKm * 1000.0
        if (goalM > 0) {
            val (from, to) = Week.currentRange()
            weekDoneM = app.workouts.between(from, to).sumOf { it.distanceM }
        }
        monthGoalM = goals.monthlyGoalKm * 1000.0
        if (monthGoalM > 0) {
            val (from, to) = Week.monthRange()
            monthDoneM = app.workouts.between(from, to).sumOf { it.distanceM }
        }
        nextWeekRemindM = GoalReminder.next(weekDoneM, GoalReminder.WEEK_STEP_M)
        nextMonthRemindM = GoalReminder.next(monthDoneM, GoalReminder.MONTH_STEP_M)
        if (requestedGhostId != null) {
            val ref = app.workouts.getWorkout(requestedGhostId)
            val refPoints = app.workouts.getPoints(requestedGhostId)
            if (ref != null && refPoints.size > 1) {
                ghost = GhostComparator(refPoints)
                ghostId = ref.id
                routeId = ref.routeRootId
                routeTitle = ref.title
            }
        }
        // The user can stop the workout while the data loads.
        if (status != TrackingStatus.RECORDING && status != TrackingStatus.PAUSED) return
        nextAnnounceDistance = announce.distanceKm.coerceAtLeast(0.1) * 1000.0
        nextAnnounceMs = announce.timeMin.coerceAtLeast(1) * 60_000L

        if (!hasFineLocation()) {
            voice.speak(t("אין הרשאת מיקום. האימון לא נשמר.", "No location permission. The workout was not saved."))
            abortWithoutSaving()
            return
        }
        registerSensors()
        requestLocation()
        startTicker()
        publish()
        voice.speak(
            when {
                ghost != null -> t("האימון התחיל, עם השוואה לפעם הקודמת במסלול.", "Workout started. Comparing with your previous time on this route.")
                route != null -> t(
                    "האימון התחיל. ניווט במסלול ${route!!.name}, ${Format.distanceSpeech(route!!.lengthM)}.",
                    "Workout started. Navigating route ${route!!.name}, ${Format.distanceSpeech(route!!.lengthM)}."
                )
                else -> t("האימון התחיל.", "Workout started.")
            }
        )
        val plan = planSession
        val wiz = wizard
        val ai = aiDay
        if (ai != null) {
            val rounds = ai.rounds
            voice.speak(
                t("התוכנית להיום: ", "Today's plan: ") + when {
                    rounds != null -> t(
                        "${rounds.repeats} סבבים של ${Format.durationSpeech(rounds.workSec * 1000L)} ${if (type == WorkoutType.RUN) "ריצה" else "הליכה מהירה"} " +
                            "ו-${Format.durationSpeech(rounds.restSec * 1000L)} הליכה.",
                        "${rounds.repeats} rounds of ${Format.durationSpeech(rounds.workSec * 1000L)} ${if (type == WorkoutType.RUN) "running" else "brisk walking"} " +
                            "and ${Format.durationSpeech(rounds.restSec * 1000L)} walking."
                    )
                    else -> listOfNotNull(
                        type.label,
                        ai.targetM?.let { Format.distanceSpeech(it) } ?: ai.targetMs?.let { Format.durationSpeech(it) }
                    ).joinToString(" ") + "."
                } + paceOfDay(ai) + (ai.pulse?.takeIf { aiGuide }?.let { t(" דופק בין ${it.min} ל-${it.max}.", " Heart rate between ${it.min} and ${it.max}.") } ?: "")
            )
        } else if (wiz != null) {
            voice.speak(
                t("אימון מותאם: ${wiz.goal.label}", "Custom workout: ${wiz.goal.label}") +
                    (wiz.programId?.let { id ->
                        t(", שבוע ${id.substringBefore('-')}, אימון ${id.substringAfter('-')}", ", week ${id.substringBefore('-')}, workout ${id.substringAfter('-')}")
                    } ?: "") + ". " +
                    (if (wiz.repeats == 1) t(
                        "${wiz.workName} ${Format.durationSpeech(wiz.workSec * 1000L)} ברצף.",
                        "${wiz.workName} ${Format.durationSpeech(wiz.workSec * 1000L)} continuously."
                    )
                    else t(
                        "${wiz.repeats} סבבים של ${Format.durationSpeech(wiz.workSec * 1000L)} ${wiz.workName} " +
                            "ו-${Format.durationSpeech(wiz.restSec * 1000L)} ${wiz.restName}.",
                        "${wiz.repeats} rounds of ${Format.durationSpeech(wiz.workSec * 1000L)} ${wiz.workName} " +
                            "and ${Format.durationSpeech(wiz.restSec * 1000L)} ${wiz.restName}."
                    ))
            )
        } else if (plan != null) {
            voice.speak(
                t("תוכנית אימונים, שבוע ${plan.week}, אימון ${plan.day}. ", "Training plan, week ${plan.week}, workout ${plan.day}. ") +
                    (if (plan.repeats == 1) t(
                        "ריצה של ${Format.durationSpeech(plan.runSec * 1000L)} ברצף.",
                        "Run ${Format.durationSpeech(plan.runSec * 1000L)} continuously."
                    )
                    else t(
                        "${plan.repeats} סבבים של ${Format.durationSpeech(plan.runSec * 1000L)} ריצה " +
                            "ו-${Format.durationSpeech(plan.walkSec * 1000L)} הליכה.",
                        "${plan.repeats} rounds of ${Format.durationSpeech(plan.runSec * 1000L)} running " +
                            "and ${Format.durationSpeech(plan.walkSec * 1000L)} walking."
                    ))
            )
        } else intervals?.let {
            voice.speak(
                t(
                    "אינטרוולים: ${it.repeats} סבבים של ${Format.durationSpeech(it.workMs)} ריצה " +
                        "ו-${Format.durationSpeech(it.restMs)} הליכה.",
                    "Intervals: ${it.repeats} rounds of ${Format.durationSpeech(it.workMs)} running " +
                        "and ${Format.durationSpeech(it.restMs)} walking."
                ) +
                    (if (it.endMs > it.totalMs) t(
                        " בסוף הליכת שחרור של ${Format.durationSpeech(it.cooldownMs)}.",
                        " Then ${Format.durationSpeech(it.cooldownMs)} cool-down walk."
                    ) else "")
            )
        }
    }

    /**
     * [auto]: the user stopped moving. The standing time since the last movement is not counted.
     * A manual pause during an auto-pause turns it into a manual pause.
     */
    private fun pause(auto: Boolean = false) {
        if (status == TrackingStatus.PAUSED && autoPaused && !auto) {
            autoPaused = false
            voice.speak(t("האימון בהפסקה.", "Workout paused."))
            publish()
            return
        }
        if (status != TrackingStatus.RECORDING) return
        val now = SystemClock.elapsedRealtime()
        val end = if (auto && lastAcceptRealtime > segmentStartRealtime) lastAcceptRealtime else now
        activeAccumMs += end - segmentStartRealtime
        status = TrackingStatus.PAUSED
        autoPaused = auto
        currentSpeed = 0f
        voice.speak(if (auto) t("זיהיתי עצירה. האימון בהפסקה.", "Stopped. Auto-pause.") else t("האימון בהפסקה.", "Workout paused."))
        publish()
        updateNotification()
    }

    /** Moved again after an auto-pause. The distance from the stop point is counted; the line continues. */
    private fun autoResume(loc: Location) {
        // The user started moving before the 15 m were reached. Count that time too:
        // distance from the stop point divided by the current speed (at most 15 seconds).
        val moved = lastLoc?.distanceTo(loc)?.toDouble() ?: 0.0
        val speed = if (loc.hasSpeed() && loc.speed > 0.5f) loc.speed.toDouble() else 1.3
        val walkedMs = (moved / speed * 1000).toLong().coerceIn(0L, 15_000L)
        segmentStartRealtime = SystemClock.elapsedRealtime() - walkedMs
        status = TrackingStatus.RECORDING
        autoPaused = false
        liveGuide.restart()
        voice.speak(t("ממשיכים.", "Resuming."))
        publish()
        updateNotification()
    }

    private fun resume() {
        if (status != TrackingStatus.PAUSED) return
        autoPaused = false
        stepTimes.clear()
        segmentStartRealtime = SystemClock.elapsedRealtime()
        segment++
        segments.add(mutableListOf())
        refreshSegmentsSnapshot()
        // Do not count the distance or the climb between the pause point and the resume point.
        lastLoc = null
        lastAlt = null
        elevation.reset()
        speedWindow.reset()
        status = TrackingStatus.RECORDING
        liveGuide.restart()
        voice.speak(t("ממשיכים באימון.", "Workout resumed."))
        publish()
        updateNotification()
    }

    private suspend fun finish() {
        if (status == TrackingStatus.IDLE || status == TrackingStatus.SAVING) {
            if (status == TrackingStatus.IDLE && stopJob == null) stopSelf()
            return
        }
        if (status == TrackingStatus.RECORDING) {
            activeAccumMs += SystemClock.elapsedRealtime() - segmentStartRealtime
        }
        status = TrackingStatus.SAVING
        stopSensorsAndLocation()
        publish()

        val duration = activeAccumMs
        val reports = app.settings.reports.first()
        if (distanceM < reports.minSaveKm * 1000.0) {
            // Too short (for example, stopped right after start): not saved in the history.
            status = TrackingStatus.IDLE
            TrackingStore.update(TrackingSnapshot(discardedMinKm = reports.minSaveKm)); WearBridge.push(this, TrackingStore.state.value)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            voice.speak(
                t(
                    "האימון קצר מ-${Format.distanceSpeech(reports.minSaveKm * 1000.0)} ולא נשמר.",
                    "The workout is shorter than ${Format.distanceSpeech(reports.minSaveKm * 1000.0)} and was not saved."
                )
            )
            stopJob = lifecycleScope.launch {
                delay(8_000)
                stopSelf()
            }
            return
        }
        type = autoType()
        val (steps, estimated) = stepsInfo()
        val shoe = app.settings.currentShoe.first().takeIf { it > 0 }
            ?.let { app.workouts.getShoe(it) }?.takeIf { !it.retired }
        hrMonitor.disconnect()
        val workout = WorkoutEntity(
            shoeId = shoe?.id,
            avgHr = if (hrCount > 0) (hrSum / hrCount).toInt() else null,
            maxHr = hrMax.takeIf { it > 0 },
            type = type.name,
            startTime = startWallTime,
            endTime = System.currentTimeMillis(),
            durationMs = duration,
            distanceM = distanceM,
            steps = steps,
            stepsEstimated = estimated,
            calories = totalCalories(duration),
            elevationGainM = elevation.gain,
            avgSpeedMps = if (duration > 0) distanceM / (duration / 1000.0) else 0.0,
            maxSpeedMps = speedWindow.max,
            routeId = routeId,
            ghostWorkoutId = ghostId,
            title = routeTitle,
            tempC = weather?.tempC,
            feelsC = weather?.feelsC,
            humidity = weather?.humidity,
            windKmh = weather?.windKmh,
            weatherCode = weather?.code
        )
        val id = app.workouts.save(workout, points.toList())
        val saved = app.workouts.getWorkout(id)

        status = TrackingStatus.IDLE
        TrackingStore.update(TrackingSnapshot(lastSavedWorkoutId = id)); WearBridge.push(this, TrackingStore.state.value)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val records = saved?.records.orEmpty()
        val recordText = if (records.isEmpty()) "" else
            t(" שיא אישי חדש! ", " New personal record! ") + records.joinToString(". ") { "${it.speech}: ${it.spoken(saved!!)}" } + "."
        val segmentText = saved?.let { w ->
            runCatching { app.workouts.segmentRecords(w) }.getOrDefault(emptyList())
                .joinToString("") { (s, ms) -> t(" שיא חדש בקטע ${s.name}: ${Format.durationSpeech(ms)}.", " New record on segment ${s.name}: ${Format.durationSpeech(ms)}.") }
        }.orEmpty()
        val goalText = if (goalM > 0) {
            val left = goalM - weekDoneM - distanceM
            if (left > 0) t(" ליעד השבועי נשארו ${Format.distanceSpeech(left)}.", " ${Format.distanceSpeech(left)} to your weekly goal.") else ""
        } else ""
        val monthText = if (monthGoalM > 0) {
            val left = monthGoalM - monthDoneM - distanceM
            if (left > 0) t(" ליעד החודשי נשארו ${Format.distanceSpeech(left)}.", " ${Format.distanceSpeech(left)} to your monthly goal.") else ""
        } else ""
        // A plan session is done when all its run/walk rounds were done (the cool-down is optional).
        val planText = planSession?.let { s ->
            if (duration >= s.intervals().totalMs) {
                app.settings.markPlanDone(s.key)
                t(" האימון של שבוע ${s.week}, יום ${s.day} בתוכנית הושלם.", " Plan workout for week ${s.week}, day ${s.day} completed.")
            } else t(" האימון בתוכנית לא הושלם, אפשר לחזור עליו.", " The plan workout was not completed. You can repeat it.")
        }.orEmpty() + wizard?.programId?.let { id ->
            // A program session is done when its rounds were done (the cool-down is optional).
            if (duration >= (wizard?.intervals()?.totalMs ?: Long.MAX_VALUE)) {
                app.settings.markWizardDone(id)
                t(
                    " אימון ${id.substringAfter('-')} של שבוע ${id.substringBefore('-')} בתוכנית הושלם.",
                    " Workout ${id.substringAfter('-')} of week ${id.substringBefore('-')} in the plan completed."
                )
            } else t(" האימון בתוכנית לא הושלם, אפשר לחזור עליו.", " The plan workout was not completed. You can repeat it.")
        }.orEmpty()
        val shoeText = shoe?.let { s ->
            val total = app.workouts.shoeMeters(s.id)
            if (ShoeWear.crossedLimit(total, distanceM, s.limitKm)) {
                t(
                    " הנעליים ${s.name} עברו ${s.limitKm.toInt()} קילומטר. הגיע הזמן להחליף אותן.",
                    " Your shoes ${s.name} passed ${s.limitKm.toInt()} kilometers. Time to replace them."
                )
            } else ""
        }.orEmpty()
        voice.speak(t("האימון הסתיים. ", "Workout finished. ") + "${saved?.trendText ?: ""}$recordText$segmentText$goalText$monthText$planText$shoeText")
        saved?.let { HealthSync.afterSave(app, it) }
        WalkRunWidget.refresh(this)
        if (saved != null && reports.onImprovement && (saved.trend == Trend.IMPROVED.name || records.isNotEmpty())) {
            runCatching { Reports.notifyImprovement(this, app, saved) }
                .onFailure { Log.w("Reports", "Improvement report failed", it) }
        }
        // Keep the service alive for a short time, so the final announcement can complete.
        stopJob = lifecycleScope.launch {
            delay(12_000)
            stopSelf()
        }
    }

    private fun abortWithoutSaving() {
        status = TrackingStatus.IDLE
        stopSensorsAndLocation()
        TrackingStore.update(TrackingSnapshot()); WearBridge.push(this, TrackingStore.state.value)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------------- Location ----------------

    private fun hasFineLocation() = ContextCompat.checkSelfPermission(
        this, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun requestLocation() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
            .setMinUpdateIntervalMillis(1000L)
            .build()
        fused.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
    }

    private fun onLocation(loc: Location) {
        if (loc.hasAccuracy() && loc.accuracy > MAX_ACCURACY_M) return
        // Auto-paused: resume when the user moved away from the stop point.
        if (status == TrackingStatus.PAUSED && autoPaused) {
            val stop = lastLoc
            if (stop == null || stop.distanceTo(loc) >= AUTO_RESUME_M) autoResume(loc) else return
        }
        if (status != TrackingStatus.RECORDING) return

        val alt = currentAltitude(loc)
        val elapsed = elapsedMs()
        val prev = lastLoc
        if (prev == null) {
            accept(loc, alt, elapsed, 0.0)
            return
        }
        val d = prev.distanceTo(loc).toDouble()
        val dt = (loc.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1e9
        if (dt <= 0) return
        if (d < MIN_STEP_M) return            // GPS noise while standing
        val v = d / dt
        if (v > MAX_SPEED_MPS) return         // GPS jump

        val prevAlt = lastAlt
        val grade = if (alt != null && prevAlt != null) ((alt - prevAlt) / d).coerceIn(0.0, 0.2) else 0.0
        activeKcal += Metrics.activeKcal(type, v, grade, dt, profile.weightKg)
        distanceM += d

        accept(loc, alt, elapsed, v)
        checkGhost(loc)
        // Before the report of the distance: in the middle there is one report, and it comes after this message.
        checkHalfway()
        checkDistanceAnnouncement()
        checkWeeklyGoal()
    }

    private fun accept(loc: Location, alt: Double?, elapsed: Long, speed: Double) {
        lastLoc = loc
        lastAlt = alt
        lastAcceptRealtime = SystemClock.elapsedRealtime()
        if (!weatherAsked) {
            weatherAsked = true
            lifecycleScope.launch {
                val now = com.example.walkrun.report.Weather.current(loc.latitude, loc.longitude) ?: return@launch
                weather = now
                com.example.walkrun.report.Weather.heatWarning(now)?.let { voice.speak(it) }
            }
        }
        if (alt != null) elevation.add(alt)
        speedWindow.add(elapsed, distanceM)
        currentSpeed = if (loc.hasSpeed()) loc.speed else speed.toFloat()
        segments.last().add(LatLon(loc.latitude, loc.longitude))
        refreshSegmentsSnapshot()
        val hr = HeartRateHub.current()
        if (hr != null) {
            hrSum += hr; hrCount++
            if (hr > hrMax) hrMax = hr
        }
        checkRouteGuidance(loc)
        points.add(
            TrackPointEntity(
                workoutId = 0,
                time = loc.time,
                elapsedMs = elapsed,
                lat = loc.latitude,
                lon = loc.longitude,
                altitude = alt,
                speedMps = speed.toFloat(),
                distanceM = distanceM,
                steps = stepsInfo().first,
                segment = segment,
                heartRate = hr
            )
        )
        val kms = kmSplitter.add(distanceM, elapsed)
        if (announce.enabled && announce.kmSummary) {
            kms.forEach { voice.speak(KmSplitter.speech(it, Format::durationSpeech)) }
        }
        publish()
    }

    private fun currentAltitude(loc: Location): Double? = when {
        hasBarometer -> baroAlt
        loc.hasAltitude() -> loc.altitude
        else -> null
    }

    // ---------------- Sensors ----------------

    private fun registerSensors() {
        val stepPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED
        val stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (stepSensor != null && stepPermission) {
            useStepSensor = sensorManager.registerListener(this, stepSensor, SensorManager.SENSOR_DELAY_UI)
        }
        val pressure = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
        if (pressure != null && sensorManager.registerListener(this, pressure, SensorManager.SENSOR_DELAY_NORMAL)) {
            hasBarometer = true
            elevation = ElevationGainTracker(BARO_CLIMB_THRESHOLD_M)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                // The counter is cumulative since boot. Count only the increase while recording.
                val value = event.values[0]
                val last = lastStepCounter
                if (last != null && status == TrackingStatus.RECORDING) {
                    stepsAccum += (value - last).toInt().coerceAtLeast(0)
                    val now = SystemClock.elapsedRealtime()
                    stepTimes.addLast(now to stepsAccum)
                    while (stepTimes.size > 1 && now - stepTimes.first().first > 30_000) stepTimes.removeFirst()
                }
                lastStepCounter = value
            }
            Sensor.TYPE_PRESSURE -> {
                val alt = SensorManager.getAltitude(
                    SensorManager.PRESSURE_STANDARD_ATMOSPHERE, event.values[0]
                ).toDouble()
                val prev = baroAlt
                val smoothed = if (prev == null) alt else prev + 0.1 * (alt - prev)
                baroAlt = smoothed
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun stopSensorsAndLocation() {
        hrMonitor.disconnect()
        fused.removeLocationUpdates(locationCallback)
        sensorManager.unregisterListener(this)
        tickJob?.cancel()
        tickJob = null
        rerouteJob?.cancel()
        rerouteJob = null
    }

    // ---------------- Calculations ----------------

    private fun elapsedMs(): Long = activeAccumMs +
        if (status == TrackingStatus.RECORDING) SystemClock.elapsedRealtime() - segmentStartRealtime else 0L

    private fun totalCalories(elapsed: Long) = activeKcal + Metrics.restingKcal(profile, elapsed)

    /** Returns steps and a flag: true if the value is an estimate from distance and stride length. */
    private fun stepsInfo(): Pair<Int, Boolean> {
        if (useStepSensor && (stepsAccum > 0 || distanceM < 200)) return stepsAccum to false
        return (distanceM / Metrics.strideM(profile, type)).toInt() to true
    }

    /** Steps per minute over the last 10..30 seconds, from the step sensor. Null = no sensor or standing. */
    private fun cadence(): Int? {
        if (!useStepSensor || status != TrackingStatus.RECORDING || stepTimes.size < 2) return null
        val now = SystemClock.elapsedRealtime()
        val (t0, s0) = stepTimes.first()
        val (t1, s1) = stepTimes.last()
        if (now - t1 > 5_000 || t1 - t0 < 10_000) return null
        return ((s1 - s0) * 60_000L / (t1 - t0)).toInt()
    }

    private fun ghostDiffMs(elapsed: Long): Long? {
        val g = ghost ?: return null
        if (distanceM < 100) return null
        val ref = g.timeAtDistance(distanceM) ?: return null
        return elapsed - ref
    }

    // ---------------- Announcements ----------------

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = lifecycleScope.launch {
            var n = 0
            while (isActive) {
                delay(1000)
                if (status == TrackingStatus.RECORDING) {
                    if (SystemClock.elapsedRealtime() - lastAcceptRealtime > 6000) currentSpeed = 0f
                    // A new phase is told first: then a report belongs to it, and does not delay it.
                    checkIntervals()
                    checkHalfway()
                    checkTimeAnnouncement()
                    checkAiDay()
                    checkTargets()
                    checkPaceAlert()
                    checkAutoPause()
                }
                publish()
                if (++n % 5 == 0) updateNotification()
            }
        }
    }

    private fun checkDistanceAnnouncement() {
        if (!announce.enabled || !announce.byDistance) return
        if (distanceM < nextAnnounceDistance) return
        val step = announce.distanceKm.coerceAtLeast(0.1) * 1000.0
        while (nextAnnounceDistance <= distanceM) nextAnnounceDistance += step
        speakStatus()
    }

    private fun checkAutoPause() {
        if (!training.autoPause || points.isEmpty()) return
        // Start after the first movement, and only from a recording segment.
        val since = SystemClock.elapsedRealtime() - maxOf(lastAcceptRealtime, segmentStartRealtime)
        if (since >= AUTO_PAUSE_MS) pause(auto = true)
    }

    /** The pace of today's plan, as a sentence. In rounds, the fast part is told when it starts. */
    private fun paceOfDay(d: com.example.walkrun.data.AiDay): String {
        val fast = d.paceSec?.let { Format.paceSpeech(it.toDouble()) } ?: return ""
        val slow = d.slowSec?.let { Format.paceSpeech(it.toDouble()) }
        return when {
            slow == null -> t(" בקצב של $fast לקילומטר.", " At $fast per kilometer.")
            d.rounds != null -> t(" החלק המהיר בקצב של $fast לקילומטר, והקל בקצב של $slow.", " The fast part at $fast per kilometer, the easy part at $slow.")
            else -> t(" הקצב: בין $fast ל-$slow לקילומטר.", " Pace: between $fast and $slow per kilometer.")
        }
    }

    /** What today's plan asks for right now. Null = nothing to follow. */
    private fun liveTargets(): LiveTargets? {
        val day = aiDay?.takeIf { aiGuide && !aiDayDone } ?: return null
        return LiveTargets.of(day, intervals?.at(programMs())).takeIf { it.hasPace || it.hasPulse }
    }

    /**
     * The pace of now belongs to the phase of now: it is an average of half a minute, so not at the start of a phase.
     * In a steady workout it is always so, after the first [PACE_ALERT_MIN_M].
     */
    private fun phaseSettled(): Boolean = distanceM >= PACE_ALERT_MIN_M &&
        (intervals == null || (!runExtending && SystemClock.elapsedRealtime() - phaseSince >= PHASE_SETTLE_MS))

    /** The voice of today's plan: too fast, too slow, or a heart rate that is not as planned. */
    private fun checkTargets() {
        val target = liveTargets() ?: return
        if (!phaseSettled()) return
        // A few seconds before the next phase there is no time to change anything.
        if (intervals?.at(programMs())?.remainingMs?.let { it < PHASE_ENDING_MS } == true) return
        val pulse = HeartRateHub.current()?.takeIf { elapsedMs() >= PULSE_WARMUP_MS || target.pulseSide(it) > 0 }
        liveGuide.check(target, recentPaceSecPerKm()?.takeIf { it <= 3600 }, pulse, SystemClock.elapsedRealtime())?.let { voice.speak(it) }
    }

    /** Spoken when the recent pace is outside the range in the settings. A plan with its own pace has its own check. */
    private fun checkPaceAlert() {
        if (aiGuide && aiDay?.paceSec != null) return
        if (!training.paceAlert || distanceM < PACE_ALERT_MIN_M) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastPaceAlert < PACE_ALERT_GAP_MS) return
        val pace = recentPaceSecPerKm()?.takeIf { it <= 3600 } ?: return
        val text = when {
            pace > training.slowPaceSec -> t("הקצב איטי, ${Format.paceSpeech(pace)} לקילומטר. אפשר להגביר.", "Slow pace, ${Format.paceSpeech(pace)} per kilometer. Speed up.")
            pace < training.fastPaceSec -> t("הקצב מהיר, ${Format.paceSpeech(pace)} לקילומטר. כדאי להוריד קצב.", "Fast pace, ${Format.paceSpeech(pace)} per kilometer. Slow down.")
            else -> return
        }
        lastPaceAlert = now
        voice.speak(text)
    }

    /** The interval program clock: active time, minus the time a run was extended. */
    private fun programMs(): Long = elapsedMs() - intervalShiftMs

    /** Running now, from the recent pace (faster than the walk/run threshold). */
    private fun runningNow(): Boolean =
        recentPaceSecPerKm()?.let { it <= 1000.0 / RUN_SPEED_MPS } ?: false

    /** Announces each change of phase, and 5 seconds before it. */
    private fun checkIntervals() {
        val iv = intervals ?: return
        val p = iv.at(programMs())
        // The run time is over but the user still runs: keep the run, and start the walk when they slow down.
        if (intervalPhaseWork && p.index == intervalPhase + 1 && runExtendedMs < MAX_RUN_EXTEND_MS && runningNow()) {
            val ago = iv.walkAfterRunStartedAgo(p)
            if (ago != null) {
                intervalShiftMs += ago + 1
                runExtendedMs += ago + 1
                if (!runExtending) {
                    runExtending = true
                    voice.speak(t("ממשיכים בריצה. ההליכה תתחיל כשהקצב יירד.", "Keep running. The walk will start when you slow down."))
                }
                return
            }
        }
        if (p.index != intervalPhase) {
            intervalPhase = p.index
            intervalPhaseWork = p.work
            phaseSince = SystemClock.elapsedRealtime()
            liveGuide.restart()
            // The pace of the plan for this part, for example "בקצב של 6 דקות ו-30 שניות".
            val at = aiDay?.takeIf { aiGuide }?.let { if (p.work) it.paceSec else it.slowSec }
                ?.let { t(" בקצב של ${Format.paceSpeech(it.toDouble())} לקילומטר.", " At ${Format.paceSpeech(it.toDouble())} per kilometer.") }.orEmpty()
            runExtending = false
            runExtendedMs = 0L
            val workMs = iv.workMs
            val restMs = iv.restMs
            voice.speak(
                when {
                    p.warmup -> t("מתחילים בחימום. הליכה של ${Format.durationSpeech(iv.warmupMs)}.", "Warm-up: walk ${Format.durationSpeech(iv.warmupMs)}.")
                    p.cooldown -> t(
                        "סיימת את כל הסבבים. כל הכבוד! " +
                            "עכשיו הליכת שחרור של ${Format.durationSpeech(iv.cooldownMs)}.",
                        "You finished all ${iv.repeats} rounds. Well done! " +
                            "Now ${Format.durationSpeech(iv.cooldownMs)} cool-down walk."
                    )
                    p.remainingMs == null && iv.cooldownMs > 0 -> t("השחרור הסתיים. סיימת את האימון.", "Cool-down finished. Workout complete.")
                    p.remainingMs == null -> t("סיימת את כל הסבבים. כל הכבוד!", "You finished all ${iv.repeats} rounds. Well done!") +
                        (planSession?.let {
                            t(
                                " עכשיו הליכת שחרור של ${Format.durationSpeech(it.cooldownSec * 1000L)}.",
                                " Now ${Format.durationSpeech(it.cooldownSec * 1000L)} cool-down walk."
                            )
                        } ?: "")
                    p.work && iv.repeats == 1 -> "${iv.workName}! ${Format.durationSpeech(workMs)}.$at"
                    p.work -> t(
                        "${iv.workName}! ${Format.durationSpeech(workMs)}.$at סבב ${p.round} מתוך ${iv.repeats}.",
                        "${iv.workName}! ${Format.durationSpeech(workMs)}.$at Round ${p.round} of ${iv.repeats}."
                    )
                    // The easy pace is told once: it is the same in every round.
                    else -> "${iv.restName}. ${Format.durationSpeech(restMs)}." + if (p.round == 1) at else ""
                }
            )
            return
        }
        val left = p.remainingMs ?: return
        if (left <= 5_000 && intervalWarned != p.index) {
            intervalWarned = p.index
            voice.speak(t("עוד 5 שניות.", "5 seconds."))
        }
    }

    /** Text for the workout screen, for example "ריצה · סבב 3/8 · 1:12". */
    private fun intervalLabel(): String? {
        val iv = intervals ?: return null
        val p = iv.at(programMs())
        if (runExtending && p.work) return t("${iv.workName} · ממשיך · סבב ${p.round}/${iv.repeats}", "${iv.workName} · continuing · round ${p.round}/${iv.repeats}")
        val left = p.remainingMs ?: return if (planSession != null) t("שחרור: הליכה", "Cool-down: walk") else t("אינטרוולים: הסתיים", "Intervals: done")
        if (p.warmup) return t("חימום · הליכה · ${Format.duration(left + 999)}", "Warm-up · walk · ${Format.duration(left + 999)}")
        if (p.cooldown) return t("שחרור · הליכה · ${Format.duration(left + 999)}", "Cool-down · walk · ${Format.duration(left + 999)}")
        if (iv.repeats == 1 && p.work) return "${iv.workName} · ${Format.duration(left + 999)}"
        return t(
            "${if (p.work) iv.workName else iv.restName} · סבב ${p.round}/${iv.repeats} · ${Format.duration(left + 999)}",
            "${if (p.work) iv.workName else iv.restName} · round ${p.round}/${iv.repeats} · ${Format.duration(left + 999)}"
        )
    }

    /**
     * One announcement when this workout brings the week (or month) to the goal, and a reminder of
     * the goal every 5 km of the week and every 10 km of the month.
     */
    private fun checkWeeklyGoal() {
        val parts = mutableListOf<String>()
        val week = weekDoneM + distanceM
        val month = monthDoneM + distanceM
        var weekReached = false
        var monthReached = false
        if (goalM > 0 && !goalAnnounced && weekDoneM < goalM && week >= goalM) {
            goalAnnounced = true; weekReached = true
            parts += t("כל הכבוד! הגעת ליעד השבועי של ${Format.kmSpeech(goalM)} קילומטר.", "Well done! You reached your weekly goal of ${Format.kmSpeech(goalM)} kilometers.")
        }
        if (monthGoalM > 0 && !monthGoalAnnounced && monthDoneM < monthGoalM && month >= monthGoalM) {
            monthGoalAnnounced = true; monthReached = true
            parts += t("כל הכבוד! הגעת ליעד החודשי של ${Format.kmSpeech(monthGoalM)} קילומטר.", "Well done! You reached your monthly goal of ${Format.kmSpeech(monthGoalM)} kilometers.")
        }
        if (goalM > 0 && week >= nextWeekRemindM) {
            nextWeekRemindM = GoalReminder.next(week, GoalReminder.WEEK_STEP_M)
            if (!weekReached) parts += GoalReminder.text(t("השבועי", "weekly"), t("השבוע", "this week"), week, goalM)
        }
        if (monthGoalM > 0 && month >= nextMonthRemindM) {
            nextMonthRemindM = GoalReminder.next(month, GoalReminder.MONTH_STEP_M)
            if (!monthReached) parts += GoalReminder.text(t("החודשי", "monthly"), t("החודש", "this month"), month, monthGoalM)
        }
        if (parts.isNotEmpty()) voice.speak(parts.joinToString(" "))
    }

    /** One announcement in the middle of a workout with a goal, with the usual report after it. */
    private fun checkHalfway() {
        // In rounds the phases have their own messages, so there is no long report, and none just before the next phase.
        val iv = intervals
        if (iv != null && (runExtending || iv.at(programMs()).remainingMs?.let { it < PHASE_ENDING_MS } == true)) return
        val report = announce.enabled && iv == null &&
            (lastStatusAnnounce == 0L || SystemClock.elapsedRealtime() - lastStatusAnnounce >= MIN_ANNOUNCE_GAP_MS)
        voice.speak(halfwayText(report) ?: return)
        if (report) speakStatus()
    }

    /** What to say when the half of the goal of this workout was just passed. Null = not now. A free workout has no goal. */
    private fun halfwayText(report: Boolean): String? {
        val day = aiDay
        val iv = intervals
        val n = nav
        val g = ghost
        val dayM = day?.targetM
        val dayMs = day?.targetMs
        return when {
            // Rounds of a plan or of the wizard: the whole program, with its warm-up and cool-down.
            iv != null && (day != null || planSession != null || wizard != null) -> roundsHalfway(iv)
            dayM != null -> if (halfway.passed(distanceM, dayM, Halfway.LEAST_M)) Halfway.distance(dayM - distanceM) else null
            dayMs != null -> elapsedMs().let { e -> if (halfway.passed(e.toDouble(), dayMs.toDouble(), Halfway.LEAST_MS)) Halfway.time(dayMs - e) else null }
            day != null -> null
            n != null -> {
                // The progress is not known off the route. The end of the route is a goal also when intervals are on.
                val p = n.progress?.takeIf { !n.offRoute && n.lengthM >= Halfway.LEAST_M } ?: return null
                if (halfway.passed(p.toDouble(), 1.0)) Halfway.route(n.leftM.takeIf { !report }) else null
            }
            g != null -> if (halfway.passed(distanceM, g.totalDistance, Halfway.LEAST_M)) Halfway.route((g.totalDistance - distanceM).takeIf { !report }) else null
            iv != null -> roundsHalfway(iv)
            else -> null
        }
    }

    private fun roundsHalfway(iv: Intervals): String? {
        val at = programMs()
        // The beginners' plan has its cool-down after the program.
        val total = iv.endMs + (planSession?.takeIf { iv.cooldownMs == 0L }?.let { it.cooldownSec * 1000L } ?: 0L)
        if (!halfway.passed(at.toDouble(), total.toDouble(), Halfway.LEAST_MS)) return null
        return Halfway.rounds(total - at, iv.repeats - iv.at(at).round)
    }

    /** One announcement when the distance or the time of today's plan is reached. The rounds have their own. */
    private fun checkAiDay() {
        val day = aiDay ?: return
        if (aiDayDone || day.rounds != null) return
        val targetM = day.targetM
        val targetMs = day.targetMs
        val reached = when {
            targetM != null -> distanceM >= targetM
            targetMs != null -> elapsedMs() >= targetMs
            else -> false
        }
        if (!reached) return
        aiDayDone = true
        voice.speak(t("כל הכבוד! השלמת את התוכנית להיום. אפשר לסיים בכמה דקות של הליכה קלה.",
            "Well done! You completed today's plan. You can finish with a few minutes of easy walking."))
    }

    private fun checkTimeAnnouncement() {
        if (!announce.enabled || !announce.byTime) return
        val e = elapsedMs()
        if (e < nextAnnounceMs) return
        val step = announce.timeMin.coerceAtLeast(1) * 60_000L
        while (nextAnnounceMs <= e) nextAnnounceMs += step
        speakStatus()
    }

    /**
     * With both modes on, a distance point and a time point can come close together.
     * The same status is not spoken twice within [MIN_ANNOUNCE_GAP_MS].
     */
    private fun speakStatus() {
        val now = SystemClock.elapsedRealtime()
        if (lastStatusAnnounce != 0L && now - lastStatusAnnounce < MIN_ANNOUNCE_GAP_MS) return
        lastStatusAnnounce = now
        voice.speak(buildAnnouncement())
    }

    /**
     * Order: distance, time, current pace, average pace,
     * then (only with route comparison) remaining distance and the difference from the reference.
     */
    private fun buildAnnouncement(): String {
        val e = elapsedMs()
        val sb = StringBuilder()
        sb.append(t("עד עכשיו ${Format.distanceSpeech(distanceM)}. ", "Distance ${Format.distanceSpeech(distanceM)}. "))
        sb.append(t("זמן ${Format.durationSpeech(e)}. ", "Time ${Format.durationSpeech(e)}. "))
        // Slower than 60 minutes per km is treated as standing.
        val current = recentPaceSecPerKm()?.takeIf { it <= 3600 }
        if (current != null) {
            val side = liveTargets()?.takeIf { it.hasPace && phaseSettled() }?.paceSide(current)
            val against = when (side) {
                null -> ""
                0 -> t(", לפי התוכנית", ", as planned")
                1 -> t(", מהר מהתוכנית", ", faster than planned")
                else -> t(", לאט מהתוכנית", ", slower than planned")
            }
            sb.append(t("הקצב עכשיו ${Format.paceSpeech(current)} לקילומטר$against. ", "Current pace ${Format.paceSpeech(current)} per kilometer$against. "))
        } else {
            sb.append(t("כרגע בעצירה. ", "Current pace: stopped. "))
        }
        if (distanceM >= 100) {
            sb.append(
                t(
                    "בממוצע ${Format.paceSpeech(e / 1000.0 / (distanceM / 1000.0))} לקילומטר. ",
                    "Average pace ${Format.paceSpeech(e / 1000.0 / (distanceM / 1000.0))} per kilometer. "
                )
            )
        }
        ghost?.let { g ->
            val remaining = g.totalDistance - distanceM
            sb.append(
                if (remaining > 0) t("נשארו ${Format.distanceSpeech(remaining)} לפי המסלול. ", "${Format.distanceSpeech(remaining)} left on the route. ")
                else t("המרחק כבר ארוך יותר מהפעם הקודמת. ", "You passed the length of the previous route. ")
            )
        }
        ghostDiffMs(e)?.let { sb.append(ghostPhrase(it)) }
        HeartRateHub.current()?.let { hr ->
            val z = HrZones.zone(hr, userMaxHr)
            sb.append(t("דופק $hr", "Heart rate $hr") + (if (z > 0) t(", אזור $z, ${HrZones.NAMES[z - 1]}", ", zone $z, ${HrZones.NAMES[z - 1]}") else "") + ". ")
        }
        nav?.let { n ->
            if (n.leftM > 0) sb.append(t("נשארו ${Format.distanceSpeech(n.leftM)} עד סוף המסלול. ", "${Format.distanceSpeech(n.leftM)} left to the end of the route. "))
        }
        val toGoal = goalM - weekDoneM - distanceM
        if (goalM > 0 && toGoal > 0) sb.append(t("ליעד השבועי נשארו ${Format.distanceSpeech(toGoal)}. ", "${Format.distanceSpeech(toGoal)} to your weekly goal. "))
        return sb.toString()
    }

    /**
     * Pace over the last [PACE_WINDOW_MS] of the current segment, in seconds per km.
     * The instant GPS speed jumps too much to be spoken. Null = standing, or not enough data.
     */
    private fun recentPaceSecPerKm(): Double? {
        val last = points.lastOrNull() ?: return null
        // No accepted point for some time: the user stopped.
        if (SystemClock.elapsedRealtime() - lastAcceptRealtime > 10_000) return null
        var first = last
        for (i in points.indices.reversed()) {
            val p = points[i]
            if (p.segment != last.segment || last.elapsedMs - p.elapsedMs > PACE_WINDOW_MS) break
            first = p
        }
        val dd = last.distanceM - first.distanceM
        val dt = (last.elapsedMs - first.elapsedMs) / 1000.0
        if (dd >= MIN_PACE_DISTANCE_M && dt > 0) return dt / (dd / 1000.0)
        // Fallback: the GPS speed, if the window is too short (start, or just after a pause).
        return if (currentSpeed >= 0.3f) 1000.0 / currentSpeed else null
    }

    private fun ghostPhrase(diffMs: Long): String {
        val sec = abs(diffMs) / 1000
        return when {
            diffMs > GHOST_TOLERANCE_MS -> t("$sec שניות לאט יותר מהפעם הקודמת.", "$sec seconds behind your previous time.")
            diffMs < -GHOST_TOLERANCE_MS -> t("$sec שניות מהר יותר מהפעם הקודמת.", "$sec seconds ahead of your previous time.")
            else -> t("באותו קצב כמו בפעם הקודמת.", "On pace with your previous time.")
        }
    }

    /** Announces when the state changes between faster and slower than the reference, and when off route. */
    private fun checkGhost(loc: Location) {
        val g = ghost ?: return
        val now = SystemClock.elapsedRealtime()

        val off = g.distanceFromRoute(loc.latitude, loc.longitude)
        if (off > OFF_ROUTE_M && now - lastOffRouteAlert > ALERT_INTERVAL_MS) {
            lastOffRouteAlert = now
            voice.speak(t("יצאת מהמסלול. המרחק ממנו ${off.toInt()} מטר.", "Off route: ${off.toInt()} meters."))
        }

        val diff = ghostDiffMs(elapsedMs()) ?: return
        val newState = when {
            diff > GHOST_TOLERANCE_MS -> 1
            diff < -GHOST_TOLERANCE_MS -> -1
            else -> ghostState
        }
        if (newState != ghostState && now - lastGhostAlert > ALERT_INTERVAL_MS) {
            ghostState = newState
            lastGhostAlert = now
            voice.speak(ghostPhrase(diff))
        }
    }

    // ---------------- State and notification ----------------

    /**
     * Walk or run is not chosen by the user. It follows the average speed of the workout so far.
     * The first [AUTO_TYPE_MIN_M] keep the start value, because the average is not stable yet.
     */
    private fun autoType(): WorkoutType {
        val e = elapsedMs()
        if (distanceM < AUTO_TYPE_MIN_M || e <= 0) return type
        return if (distanceM / (e / 1000.0) >= RUN_SPEED_MPS) WorkoutType.RUN else WorkoutType.WALK
    }

    /**
     * Repeated workout: distance done against the reference distance.
     * Planned route: the furthest point reached along the way to the destination, as it is now.
     */
    private fun routeProgress(): Float? {
        ghost?.let { g -> if (g.totalDistance > 0) return (distanceM / g.totalDistance).toFloat().coerceIn(0f, 1f) }
        return nav?.progress
    }

    private fun publish() {
        type = autoType()
        val elapsed = elapsedMs()
        val (steps, estimated) = stepsInfo()
        val snapshot =
            TrackingSnapshot(
                status = status,
                type = type,
                elapsedMs = elapsed,
                distanceM = distanceM,
                currentSpeedMps = currentSpeed,
                steps = steps,
                stepsEstimated = estimated,
                calories = totalCalories(elapsed),
                elevationGainM = elevation.gain,
                segments = segmentsSnapshot,
                reference = ghost?.path ?: nav?.path.orEmpty(),
                ghostDiffMs = ghostDiffMs(elapsed),
                autoPaused = autoPaused,
                intervalLabel = intervalLabel(),
                heartRate = HeartRateHub.current(),
                hrZone = HeartRateHub.current()?.let { HrZones.zone(it, userMaxHr) } ?: 0,
                navText = navText,
                routeProgress = routeProgress(),
                cadence = cadence(),
                intervalWork = intervals?.let { it.at(programMs()).work } ?: false,
                targets = liveTargets(),
                recentPaceSec = if (aiGuide) recentPaceSecPerKm()?.takeIf { it <= 3600 } else null
            )
        TrackingStore.update(snapshot)
        WearBridge.push(this, snapshot)
    }

    /**
     * Earlier segments do not change after a pause, so their copies are reused.
     * Only the current segment is copied again.
     */
    private fun refreshSegmentsSnapshot() {
        val kept = segmentsSnapshot.take(segments.size - 1)
        segmentsSnapshot = if (kept.size == segments.size - 1) kept + listOf(segments.last().toList())
        else segments.map { it.toList() }
    }

    private fun foregroundType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
    } else 0

    private fun startForegroundSafe(): Boolean = try {
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), foregroundType())
        true
    } catch (e: Exception) {
        // Example: the location permission was removed before the start.
        status = TrackingStatus.IDLE
        stopSelf()
        false
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val paused = status == TrackingStatus.PAUSED
        val toggleLabel = if (paused) t("המשך", "Resume") else t("השהיה", "Pause")
        val toggleAction = if (paused) ACTION_RESUME else ACTION_PAUSE
        return NotificationCompat.Builder(this, WalkRunApp.CHANNEL_ID)
            .setSmallIcon(com.example.walkrun.R.drawable.ic_launcher_monochrome)
            .setContentTitle("${type.label} · ${if (paused) (if (autoPaused) t("עצירה אוטומטית", "Auto-paused") else t("מושהה", "Paused")) else t("פעיל", "Active")}")
            .setContentText(t("${Format.km(distanceM)} ק\"מ · ${Format.duration(elapsedMs())}", "${Format.km(distanceM)} km · ${Format.duration(elapsedMs())}"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, toggleLabel, servicePending(toggleAction, 1))
            .addAction(0, t("סיום", "Finish"), servicePending(ACTION_STOP, 2))
            .build()
    }

    private fun servicePending(action: String, code: Int): PendingIntent = PendingIntent.getService(
        this, code, Intent(this, TrackingService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun updateNotification() {
        if (status != TrackingStatus.RECORDING && status != TrackingStatus.PAUSED) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }
}
