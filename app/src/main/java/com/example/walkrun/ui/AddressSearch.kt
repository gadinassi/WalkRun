package com.example.walkrun.ui

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.walkrun.tracking.LatLon
import com.example.walkrun.util.Lang
import com.example.walkrun.util.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** Address search with the phone's own geocoder (no extra service, no key). */
object AddressLookup {
    data class Place(val title: String, val point: LatLon)

    /**
     * Up to [max] places for [query], nearest to [near] first (searched about ±50 km around it,
     * then everywhere when nothing is found there). Empty when there is no geocoder or no internet.
     */
    suspend fun search(context: Context, query: String, near: LatLon?, max: Int = 5): List<Place> {
        if (!Geocoder.isPresent() || query.isBlank()) return emptyList()
        val g = Geocoder(context, Lang.locale)
        val local = if (near != null) find(g, query, max, near) else emptyList()
        val found = local.ifEmpty { find(g, query, max, null) }
        return found.map { a -> Place(title(a), LatLon(a.latitude, a.longitude)) }
            .sortedBy { p -> if (near != null) dist2(near, p.point) else 0.0 }
    }

    private fun dist2(a: LatLon, b: LatLon): Double {
        val dx = (a.lon - b.lon) * Math.cos(Math.toRadians(a.lat))
        val dy = a.lat - b.lat
        return dx * dx + dy * dy
    }

    private suspend fun find(g: Geocoder, q: String, max: Int, near: LatLon?): List<Address> {
        val d = 0.5
        return runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                suspendCancellableCoroutine { c ->
                    val listener = object : Geocoder.GeocodeListener {
                        override fun onGeocode(list: MutableList<Address>) { if (c.isActive) c.resume(list.toList()) }
                        override fun onError(errorMessage: String?) { if (c.isActive) c.resume(emptyList()) }
                    }
                    if (near == null) g.getFromLocationName(q, max, listener)
                    else g.getFromLocationName(q, max, near.lat - d, near.lon - d, near.lat + d, near.lon + d, listener)
                }
            } else {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    val l = if (near == null) g.getFromLocationName(q, max)
                    else g.getFromLocationName(q, max, near.lat - d, near.lon - d, near.lat + d, near.lon + d)
                    l.orEmpty()
                }
            }
        }.getOrDefault(emptyList())
    }

    /** A short name for a point (street and number, or the place), for the stops list. Null offline. */
    suspend fun nameOf(context: Context, p: LatLon): String? {
        if (!Geocoder.isPresent()) return null
        val g = Geocoder(context, Lang.locale)
        val a: Address? = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                suspendCancellableCoroutine<Address?> { c ->
                    g.getFromLocation(p.lat, p.lon, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(list: MutableList<Address>) { if (c.isActive) c.resume(list.firstOrNull()) }
                        override fun onError(errorMessage: String?) { if (c.isActive) c.resume(null) }
                    })
                }
            } else withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                g.getFromLocation(p.lat, p.lon, 1)?.firstOrNull()
            }
        }.getOrNull()
        a ?: return null
        val street = listOfNotNull(a.thoroughfare, a.subThoroughfare).joinToString(" ")
        return street.ifBlank { a.featureName ?: a.locality }
    }

    private fun title(a: Address): String =
        (0..a.maxAddressLineIndex).mapNotNull { a.getAddressLine(it) }.joinToString(", ").ifBlank {
            listOfNotNull(a.featureName, a.thoroughfare, a.locality).joinToString(", ")
        }
}

/**
 * A search field and its results. A tap on a result moves the map there ([onShow]);
 * "+ נקודה" also adds it to the route ([onAdd]).
 */
@Composable
fun AddressSearchBar(
    near: () -> LatLon?, onShow: (LatLon) -> Unit, onAdd: (AddressLookup.Place) -> Unit,
    addLabel: String = t("+ נקודה", "+ Point")
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AddressLookup.Place>?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun go() {
        if (query.isBlank()) return
        focus.clearFocus()
        busy = true
        scope.launch {
            results = AddressLookup.search(context, query.trim(), near())
            busy = false
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; if (it.isBlank()) results = null },
                singleLine = true,
                placeholder = { Text(t("חיפוש כתובת או מקום", "Search address or place")) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { go() }),
                modifier = Modifier.weight(1f)
            )
            TextButton(enabled = query.isNotBlank() && !busy, onClick = { go() }) {
                Text(if (busy) t("מחפש...", "Searching...") else t("חיפוש", "Search"))
            }
        }
        results?.let { list ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    if (list.isEmpty()) {
                        Text(
                            t("לא נמצא. נסה כתובת מלאה, עם עיר.", "Not found. Try a full address with the city."),
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    list.forEachIndexed { i, p ->
                        if (i > 0) HorizontalDivider()
                        Row(
                            Modifier.fillMaxWidth().clickable { onShow(p.point); results = null }.padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "📍 ${p.title}",
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onAdd(p); results = null }) { Text(addLabel) }
                        }
                    }
                }
            }
        }
    }
}
