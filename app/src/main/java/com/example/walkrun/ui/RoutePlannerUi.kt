package com.example.walkrun.ui

import android.annotation.SuppressLint
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Switch
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.example.walkrun.data.SavedPlace
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.PlannedRouteEntity
import com.example.walkrun.data.RouteGeometry
import com.example.walkrun.data.RouteSnapper
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.tracking.LatLon
import com.example.walkrun.tracking.TrackingService
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore
import com.example.walkrun.util.Format
import com.example.walkrun.util.t
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay

/** The saved planned routes: start one with navigation, or plan a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlannedRoutesScreen(app: WalkRunApp, onBack: () -> Unit, onNew: () -> Unit, onRecording: () -> Unit) {
    val routes by app.workouts.plannedRoutes.collectAsStateWithLifecycle(initialValue = emptyList())
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()
    val start = rememberWorkoutStarter(onRecording)
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf<PlannedRouteEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("מסלולים מתוכננים", "Planned routes")) },
                navigationIcon = { TextButton(onClick = onBack) { Text(t("חזרה", "Back")) } }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(onClick = onNew, modifier = Modifier.fillMaxWidth()) { Text(t("🗺️ תכנון מסלול חדש", "🗺️ Plan a new route")) }
            if (routes.isEmpty()) Text(t("אין עדיין מסלולים. תכנן מסלול על המפה, ובאימון תשמע הנחיות בכל פנייה.", "No routes yet. Plan a route on the map, and during the workout you will hear directions at every turn."))
            routes.forEach { r ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text((if (r.pinned) "📌 " else "") + r.name, fontWeight = FontWeight.Bold)
                            Text(
                                t("${Format.km(r.lengthM)} ק\"מ · ${RouteGeometry.turns(r.points).size} פניות", "${Format.km(r.lengthM)} km · ${RouteGeometry.turns(r.points).size} turns"),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        IconButton(onClick = { scope.launch { app.workouts.setPlannedRoutePinned(r.id, !r.pinned) } }) {
                            Text("📌", modifier = Modifier.alpha(if (r.pinned) 1f else 0.35f),
                                style = MaterialTheme.typography.titleMedium)
                        }
                        IconButton(onClick = { confirmDelete = r }) { Icon(Icons.Filled.Delete, contentDescription = t("מחיקה", "Delete")) }
                        RoundIconButton(
                            glyph = Glyph.PLAY, color = StartGreen, size = 48.dp,
                            description = t("אימון עם ניווט במסלול", "Workout with route navigation"), enabled = tracking.status == TrackingStatus.IDLE
                        ) { start(WorkoutType.WALK, null, TrackingService.ROUTE_PREFIX + r.id) }
                    }
                }
            }
        }
    }

    confirmDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(t("למחוק את \"${r.name}\"?", "Delete \"${r.name}\"?")) },
            text = { Text(t("האימונים שנעשו במסלול לא נמחקים.", "Workouts done on this route are not deleted.")) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = null; scope.launch { app.workouts.deletePlannedRoute(r.id) } }) { Text(t("מחיקה", "Delete")) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(t("ביטול", "Cancel")) } }
        )
    }
}

/** A point of the planned route: the start or a stop, with the name shown in the list. */
private enum class StopKind(val icon: String) { MY("📍"), HOME("🏠"), WORK("💼"), PLACE("📌"), MAP("📌"), LOOP("🔄") }

private data class Stop(val id: Long, val point: LatLon, val label: String, val kind: StopKind)

private var stopIds = 0L

/**
 * Plan a route like a directions app: a start (my location, home, work, an address or a point on the map),
 * stops in order, and a way back to the start. The line follows streets and paths.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("MissingPermission")
@Composable
fun RoutePlannerScreen(app: WalkRunApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = LocalDarkTheme.current
    val lineColor = MaterialTheme.colorScheme.primary.toArgb()
    val home by app.settings.homePlace.collectAsStateWithLifecycle(initialValue = null)
    val work by app.settings.workPlace.collectAsStateWithLifecycle(initialValue = null)
    var start by remember { mutableStateOf<Stop?>(null) }
    val stops = remember { mutableStateListOf<Stop>() }
    var path by remember { mutableStateOf<List<LatLon>>(emptyList()) }
    var snap by remember { mutableStateOf(true) }
    var loop by remember { mutableStateOf(true) }
    var routing by remember { mutableStateOf(false) }
    var snapFailed by remember { mutableStateOf(false) }
    var askName by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var askLoop by remember { mutableStateOf(false) }
    var loopKm by remember { mutableStateOf(5) }
    var loopBusy by remember { mutableStateOf(false) }
    var pickStart by remember { mutableStateOf(false) }
    var startOnMap by remember { mutableStateOf(false) }
    var addStop by remember { mutableStateOf(false) }
    var setPlace by remember { mutableStateOf<StopKind?>(null) }

    val map = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(16.0)
            controller.setCenter(GeoPoint(32.08, 34.78))
        }
    }
    val line = remember { Polyline().apply { outlinePaint.strokeWidth = 12f } }
    val dots = remember { mutableListOf<Polygon>() }

    fun show(p: LatLon) { map.controller.setZoom(17.0); map.controller.animateTo(GeoPoint(p.lat, p.lon)) }

    /** A point tapped on the map: named "נקודה על המפה" until the street name arrives. */
    fun mapStop(p: LatLon, asStart: Boolean) {
        val s = Stop(++stopIds, p, t("נקודה על המפה", "Point on the map"), StopKind.MAP)
        if (asStart) start = s else stops += s
        scope.launch {
            val n = AddressLookup.nameOf(context, p) ?: return@launch
            if (start?.id == s.id) start = s.copy(label = n)
            val i = stops.indexOfFirst { it.id == s.id }
            if (i >= 0) stops[i] = stops[i].copy(label = n)
        }
    }

    fun myLocation(then: (LatLon) -> Unit) {
        runCatching {
            LocationServices.getFusedLocationProviderClient(context).lastLocation.addOnSuccessListener { loc ->
                if (loc != null) then(LatLon(loc.latitude, loc.longitude))
                else Toast.makeText(context, t("המיקום עדיין לא ידוע. נסה שוב בעוד רגע.", "Location not known yet. Try again in a moment."), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun setStart(s: Stop) { start = s; show(s.point) }

    DisposableEffect(map) {
        map.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                val ll = LatLon(p.latitude, p.longitude)
                if (startOnMap || start == null) { startOnMap = false; mapStop(ll, asStart = true) } else mapStop(ll, asStart = false)
                return true
            }
            override fun longPressHelper(p: GeoPoint) = false
        }))
        map.overlays.add(line)
        map.onResume()
        // Like a directions app: start from where the user is (the permission was given for the workouts).
        myLocation { p ->
            if (start == null) start = Stop(++stopIds, p, t("המיקום שלי", "My location"), StopKind.MY)
            map.controller.setCenter(GeoPoint(p.lat, p.lon))
        }
        onDispose { map.onPause(); map.onDetach() }
    }

    val waypoints = listOfNotNull(start?.point) + stops.map { it.point }

    // Recalculate the path after each change. A short wait joins quick taps into one request.
    LaunchedEffect(waypoints, snap, loop) {
        val pts = if (loop && waypoints.size >= 2) waypoints + waypoints.first() else waypoints
        if (pts.size < 2) { path = pts; return@LaunchedEffect }
        if (!snap) { path = pts; snapFailed = false; return@LaunchedEffect }
        delay(400)
        routing = true
        val snapped = RouteSnapper.route(pts)
        routing = false
        snapFailed = snapped == null
        path = snapped ?: pts
    }

    /** An automatic loop of [loopKm] from the start (or the map center). */
    fun buildLoop() {
        val c = map.mapCenter
        val from = start?.point ?: LatLon(c.latitude, c.longitude)
        loopBusy = true
        scope.launch {
            val res = com.example.walkrun.data.LoopRoute.build(from, loopKm * 1000.0, Math.random() * 360)
            loopBusy = false
            if (res == null) {
                Toast.makeText(context, t("אין חיבור לשרת המסלולים. נסה שוב.", "No connection to the routing server. Try again."), Toast.LENGTH_LONG).show()
                return@launch
            }
            snap = true
            loop = true
            if (start == null) start = Stop(++stopIds, from, t("מרכז המפה", "Map center"), StopKind.MAP)
            stops.clear()
            res.waypoints.drop(1).forEachIndexed { i, p -> stops += Stop(++stopIds, p, t("נקודה ${i + 1} בסיבוב", "Loop point ${i + 1}"), StopKind.LOOP) }
            runCatching {
                map.zoomToBoundingBox(org.osmdroid.util.BoundingBox.fromGeoPoints(res.path.map { GeoPoint(it.lat, it.lon) }), true, 60)
            }
            name = t("סיבוב $loopKm ק\"מ", "$loopKm km loop")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("תכנון מסלול", "Plan route")) },
                navigationIcon = { TextButton(onClick = onBack) { Text(t("חזרה", "Back")) } }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Directions: start, stops, back to the start.
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    PlaceRow(
                        dot = 0xFF2E7D32, title = t("התחלה", "Start"),
                        text = start?.let { "${it.kind.icon} ${it.label}" } ?: t("בחירת נקודת התחלה", "Choose a starting point"),
                        onClick = { pickStart = true }
                    ) { TextButton(onClick = { pickStart = true }) { Text(t("שינוי", "Change")) } }
                    stops.forEachIndexed { i, s ->
                        PlaceRow(dot = 0xFFFF8F00, title = t("עצירה ${i + 1}", "Stop ${i + 1}"), text = "${s.kind.icon} ${s.label}", onClick = { show(s.point) }) {
                            if (i > 0) IconButton(onClick = { stops.add(i - 1, stops.removeAt(i)) }) { Text("↑", fontWeight = FontWeight.Bold) }
                            IconButton(onClick = { stops.removeAt(i) }) { Icon(Icons.Filled.Close, contentDescription = t("הסרת העצירה", "Remove stop")) }
                        }
                    }
                    val s0 = start
                    if (loop && s0 != null && stops.isNotEmpty()) {
                        PlaceRow(dot = 0xFF2E7D32, title = t("סיום", "Finish"), text = t("🏁 חזרה ל${s0.label}", "🏁 Back to ${s0.label}"), onClick = { show(s0.point) }) {}
                    }
                }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(enabled = start != null, onClick = { addStop = true }) { Text(t("＋ הוספת עצירה", "＋ Add stop")) }
                        Spacer(Modifier.weight(1f))
                        Text(t("חזרה להתחלה", "Return to start"), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.width(6.dp))
                        Switch(checked = loop, onCheckedChange = { loop = it })
                    }
                }
            }
            AndroidView(factory = { map }, modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(), update = { m ->
                m.overlayManager.tilesOverlay.setColorFilter(if (dark) TilesOverlay.INVERT_COLORS else null)
                line.outlinePaint.color = lineColor
                line.setPoints(path.map { GeoPoint(it.lat, it.lon) })
                dots.forEach { m.overlays.remove(it) }
                dots.clear()
                waypoints.forEachIndexed { i, w ->
                    dots += Polygon().apply {
                        points = Polygon.pointsAsCircle(GeoPoint(w.lat, w.lon), if (i == 0) 22.0 else 14.0)
                        fillPaint.color = if (i == 0) 0xFF2E7D32.toInt() else 0xFFFF8F00.toInt()
                        outlinePaint.color = 0xFFFFFFFF.toInt()
                        outlinePaint.strokeWidth = 3f
                    }.also { m.overlays.add(it) }
                }
                m.invalidate()
            })
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    when {
                        startOnMap -> t("הקש על המפה בנקודת ההתחלה.", "Tap the map at the starting point.")
                        start == null -> t("בחר נקודת התחלה, או הקש עליה במפה.", "Choose a starting point, or tap it on the map.")
                        stops.isEmpty() -> t("הוסף עצירה, או הקש על המפה בכל נקודה שבה רוצים לעבור.", "Add a stop, or tap the map wherever you want to pass.")
                        routing -> t("מחשב מסלול...", "Calculating route...")
                        else -> t("${Format.km(RouteGeometry.length(path))} ק\"מ · ${RouteGeometry.turns(path).size} פניות", "${Format.km(RouteGeometry.length(path))} km · ${RouteGeometry.turns(path).size} turns")
                    },
                    fontWeight = FontWeight.Bold
                )
                if (snapFailed) Text(t("אין חיבור לשרת המסלולים. הקו ישר בין הנקודות.", "No connection to the routing server. Straight lines between the points."), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !loopBusy, onClick = { askLoop = true }, modifier = Modifier.weight(1.4f)) {
                        Text(if (loopBusy) t("בונה...", "Building...") else t("🔄 סיבוב", "🔄 Loop"), maxLines = 1)
                    }
                    OutlinedButton(enabled = stops.isNotEmpty(), onClick = { stops.clear() }, modifier = Modifier.weight(1f)) {
                        Text(t("ניקוי", "Clear"), maxLines = 1)
                    }
                    Button(enabled = path.size >= 2 && !routing, onClick = {
                        if (name.isBlank()) name = defaultName(start, stops, loop)
                        askName = true
                    }, modifier = Modifier.weight(1f)) { Text(t("שמירה", "Save"), maxLines = 1) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = snap, onCheckedChange = { snap = it })
                    Text(
                        t("צמוד לרחובות ולשבילים", "Follow streets and paths") + if (snap) t(
                            " (הנקודות, ובסטייה מהמסלול גם המיקום, נשלחים ל-routing.openstreetmap.de)",
                            " (the points, and your location when you leave the route, are sent to routing.openstreetmap.de)"
                        ) else "",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }

    if (pickStart) {
        AlertDialog(
            onDismissRequest = { pickStart = false },
            title = { Text(t("נקודת התחלה", "Starting point")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ChoiceRow("📍", t("המיקום שלי", "My location"), null) {
                        pickStart = false
                        myLocation { setStart(Stop(++stopIds, it, t("המיקום שלי", "My location"), StopKind.MY)) }
                    }
                    SavedChoice("🏠", t("בית", "Home"), home, onPick = { p -> pickStart = false; setStart(Stop(++stopIds, p.point, t("בית", "Home"), StopKind.HOME)) },
                        onEdit = { pickStart = false; setPlace = StopKind.HOME })
                    SavedChoice("💼", t("עבודה", "Work"), work, onPick = { p -> pickStart = false; setStart(Stop(++stopIds, p.point, t("עבודה", "Work"), StopKind.WORK)) },
                        onEdit = { pickStart = false; setPlace = StopKind.WORK })
                    ChoiceRow("🗺️", t("בחירה על המפה", "Pick on the map"), t("הקשה אחת על המפה", "One tap on the map")) { pickStart = false; startOnMap = true }
                    AddressSearchBar(
                        near = { map.mapCenter.let { LatLon(it.latitude, it.longitude) } },
                        onShow = { },
                        onAdd = { p -> pickStart = false; setStart(Stop(++stopIds, p.point, p.title, StopKind.PLACE)) },
                        addLabel = t("בחירה", "Choose")
                    )
                }
            },
            confirmButton = { TextButton(onClick = { pickStart = false }) { Text(t("סגירה", "Close")) } }
        )
    }

    if (addStop) {
        AlertDialog(
            onDismissRequest = { addStop = false },
            title = { Text(t("הוספת עצירה", "Add stop")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(t("חפש כתובת, או סגור והקש על המפה.", "Search for an address, or close and tap the map."), style = MaterialTheme.typography.bodySmall)
                    home?.let { h -> ChoiceRow("🏠", t("בית", "Home"), h.label) { addStop = false; stops += Stop(++stopIds, h.point, t("בית", "Home"), StopKind.HOME) } }
                    work?.let { w -> ChoiceRow("💼", t("עבודה", "Work"), w.label) { addStop = false; stops += Stop(++stopIds, w.point, t("עבודה", "Work"), StopKind.WORK) } }
                    AddressSearchBar(
                        near = { map.mapCenter.let { LatLon(it.latitude, it.longitude) } },
                        onShow = { },
                        onAdd = { p -> addStop = false; stops += Stop(++stopIds, p.point, p.title, StopKind.PLACE); show(p.point) },
                        addLabel = t("הוספה", "Add")
                    )
                }
            },
            confirmButton = { TextButton(onClick = { addStop = false }) { Text(t("סגירה", "Close")) } }
        )
    }

    setPlace?.let { kind ->
        val label = if (kind == StopKind.HOME) t("בית", "Home") else t("עבודה", "Work")
        val current = if (kind == StopKind.HOME) home else work
        fun save(p: SavedPlace?) {
            setPlace = null
            scope.launch {
                if (kind == StopKind.HOME) app.settings.setHomePlace(p) else app.settings.setWorkPlace(p)
                if (p != null) {
                    setStart(Stop(++stopIds, p.point, label, kind))
                    Toast.makeText(context, t("\"$label\" נשמר.", "\"$label\" saved."), Toast.LENGTH_SHORT).show()
                }
            }
        }
        AlertDialog(
            onDismissRequest = { setPlace = null },
            title = { Text(t("${kind.icon} הגדרת $label", "${kind.icon} Set $label")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    current?.let { Text(t("עכשיו: ${it.label}", "Now: ${it.label}"), style = MaterialTheme.typography.bodySmall) }
                    ChoiceRow("📍", t("המיקום שלי עכשיו", "My current location"), null) {
                        myLocation { p -> scope.launch { save(SavedPlace(p, AddressLookup.nameOf(context, p) ?: t("המיקום שלי", "My location"))) } }
                    }
                    start?.takeIf { it.kind != kind }?.let { s ->
                        ChoiceRow("🟢", t("נקודת ההתחלה", "The starting point"), s.label) { save(SavedPlace(s.point, s.label)) }
                    }
                    AddressSearchBar(
                        near = { map.mapCenter.let { LatLon(it.latitude, it.longitude) } },
                        onShow = { },
                        onAdd = { p -> save(SavedPlace(p.point, p.title)) },
                        addLabel = t("שמירה", "Save")
                    )
                }
            },
            confirmButton = { TextButton(onClick = { setPlace = null }) { Text(t("סגירה", "Close")) } },
            dismissButton = { if (current != null) TextButton(onClick = { save(null) }) { Text(t("מחיקה", "Delete")) } }
        )
    }

    if (askLoop) {
        AlertDialog(
            onDismissRequest = { askLoop = false },
            title = { Text(t("סיבוב אוטומטי", "Automatic loop")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        t(
                            "מסלול שמתחיל ונגמר ב" + (start?.label ?: "מרכז המפה") + ". העצירות הקיימות יוחלפו.",
                            "A route that starts and ends at " + (start?.label ?: "the map center") + ". Existing stops will be replaced."
                        )
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(2, 3, 5, 7, 10).forEach { k ->
                            androidx.compose.material3.FilterChip(selected = loopKm == k, onClick = { loopKm = k }, label = { Text("$k") })
                        }
                    }
                    Text(t("ק\"מ. כל לחיצה נוספת בונה מסלול בכיוון אחר.", "km. Each extra tap builds a route in a different direction."), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { askLoop = false; buildLoop() }) { Text(t("בניית מסלול", "Build route")) } },
            dismissButton = { TextButton(onClick = { askLoop = false }) { Text(t("ביטול", "Cancel")) } }
        )
    }

    if (askName) {
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text(t("שם המסלול", "Route name")) },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(40) }, singleLine = true,
                    placeholder = { Text(t("לדוגמה: סיבוב הפארק הגדול", "For example: Big park loop")) }
                )
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    askName = false
                    val r = PlannedRouteEntity(
                        name = name.trim(), pointsText = RouteGeometry.encode(path), lengthM = RouteGeometry.length(path),
                        // The stops and the destination: a new way to them is calculated when leaving the route.
                        targetsText = RouteGeometry.encode(waypoints.drop(1) + if (loop) waypoints.take(1) else emptyList()),
                        onStreets = snap
                    )
                    scope.launch {
                        app.workouts.addPlannedRoute(r)
                        Toast.makeText(context, t("המסלול \"${r.name}\" נשמר.", "Route \"${r.name}\" saved."), Toast.LENGTH_SHORT).show()
                        onBack()
                    }
                }) { Text(t("שמירה", "Save")) }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text(t("ביטול", "Cancel")) } }
        )
    }
}

/** Default route name: "בית ← הפארק ← בית". */
private fun defaultName(start: Stop?, stops: List<Stop>, loop: Boolean): String {
    val from = start?.label ?: return ""
    val last = stops.lastOrNull()?.label
    val text = when {
        last == null -> from
        loop -> "$from ← $last ← $from"
        else -> "$from ← $last"
    }
    return text.take(40)
}

/** One line of the directions card: a colored dot, a small title and the place. */
@Composable
private fun PlaceRow(dot: Long, title: String, text: String, onClick: () -> Unit, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(dot)))
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp), maxLines = 1)
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
private fun ChoiceRow(icon: String, title: String, sub: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Home or work: pick it when set, or set it first. "עריכה" changes it. */
@Composable
private fun SavedChoice(icon: String, title: String, place: SavedPlace?, onPick: (SavedPlace) -> Unit, onEdit: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            ChoiceRow(icon, title, place?.label ?: t("לא הוגדר. הקש להגדרה", "Not set. Tap to set")) { if (place != null) onPick(place) else onEdit() }
        }
        if (place != null) TextButton(onClick = onEdit) { Text(t("עריכה", "Edit")) }
    }
}
