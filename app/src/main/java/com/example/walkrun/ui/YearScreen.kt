package com.example.walkrun.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.YearReview
import com.example.walkrun.util.Format
import com.example.walkrun.util.Lang
import com.example.walkrun.util.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** Statistics → "your year": the year's totals and highlights, and a picture to share. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearScreen(app: WalkRunApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    var year by remember { mutableStateOf(LocalDate.now().year) }
    val r = remember(workouts, year) { YearReview.of(workouts, year) }
    Scaffold(topBar = {
        TopAppBar(title = { Text(t("🎉 השנה שלך", "🎉 Your year")) }, navigationIcon = { TextButton(onClick = onBack) { Text(t("חזרה", "Back")) } })
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The previous year sits at the reading start: right in Hebrew, left in English.
                TextButton(onClick = { year-- }) { Text(if (Lang.isHebrew) "→" else "←") }
                Text("$year", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                TextButton(enabled = year < LocalDate.now().year, onClick = { year++ }) { Text(if (Lang.isHebrew) "←" else "→") }
            }
            if (r.count == 0) {
                Text(t("אין אימונים בשנה הזו.", "No workouts this year."))
                return@Column
            }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0D47A1), contentColor = Color.White)) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(String.format(Locale.US, "%.1f", r.km), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                    Text(t("קילומטרים ב-$year", "kilometers in $year"), style = MaterialTheme.typography.titleMedium)
                    if (r.jerusalemTrips >= 1) Text(t("כמו ${String.format(Locale.US, "%.1f", r.jerusalemTrips)} פעמים מתל אביב לירושלים 🚶", "Like ${String.format(Locale.US, "%.1f", r.jerusalemTrips)} trips from Tel Aviv to Jerusalem 🚶"), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Tiles(listOf(
                "${r.count}" to t("אימונים", "workouts"),
                "${r.hours.roundToInt()}" to t("שעות", "hours"),
                "${(r.kcal / 1000).let { if (it >= 10) it.roundToInt().toString() else String.format(Locale.US, "%.1f", it) }}K" to t("קלוריות", "kcal"),
                "${r.climbM.roundToInt()}" to t("מטר טיפוס", "m climbed"),
                String.format(Locale.US, "%,d", r.steps) to t("צעדים", "steps"),
                "${r.longestStreak}" to t("ימים ברצף", "day streak")
            ))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t("✨ רגעים מהשנה", "✨ Highlights of the year"), fontWeight = FontWeight.Bold)
                    r.bestMonth?.let { Text(t("📅 החודש החזק: ${YearReview.MONTHS[it - 1]} – ${String.format(Locale.US, "%.1f", r.bestMonthKm)} ק\"מ", "📅 Best month: ${YearReview.MONTHS[it - 1]} – ${String.format(Locale.US, "%.1f", r.bestMonthKm)} km")) }
                    r.longest?.let { Text(t("🛣️ האימון הארוך: ${Format.km(it.distanceM)} ק\"מ ב-${Format.date(it.startTime).take(10)}", "🛣️ Longest workout: ${Format.km(it.distanceM)} km on ${Format.date(it.startTime).take(10)}")) }
                    r.fastestPace?.let { Text(t("⚡ הקצב המהיר (3 ק\"מ ומעלה): ${Format.pace(it)} לק\"מ", "⚡ Fastest pace (3 km or more): ${Format.pace(it)} /km")) }
                    r.favoriteDay?.let { Text(t("❤️ היום האהוב: יום ${YearReview.DAYS[it]}", "❤️ Favorite day: ${YearReview.DAYS[it]}") + (r.favoriteTime?.let { ft -> YearReview.favoriteTimeText(ft) } ?: "")) }
                    if (r.badges > 0) Text(t("🏅 ${r.badges} הישגים חדשים השנה", "🏅 ${r.badges} new badges this year"))
                }
            }
            Button(onClick = { scope.launch { share(context, r) } }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(t("שיתוף סיכום השנה", "Share your year"))
            }
        }
    }
}

@Composable
private fun Tiles(items: List<Pair<String, String>>) {
    items.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (v, l) ->
                Card(Modifier.weight(1f)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(v, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(l, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** A 1080×1350 picture of the year, shared with a short text. */
private suspend fun share(context: Context, r: YearReview) {
    val file = withContext(Dispatchers.Default) { yearImage(context, r) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val text = t(
        "השנה שלי ב-WalkRun ${r.year}: ${String.format(Locale.US, "%.1f", r.km)} ק\"מ ב-${r.count} אימונים 🏃\n${ShareApp.PLAY_URL}",
        "My ${r.year} on WalkRun: ${String.format(Locale.US, "%.1f", r.km)} km in ${r.count} workouts 🏃\n${ShareApp.PLAY_URL}"
    )
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, text)
        clipData = ClipData.newUri(context.contentResolver, "year", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, t("שיתוף סיכום השנה", "Share your year")))
}

private fun yearImage(context: Context, r: YearReview): File {
    val w = 1080
    val h = 1350
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
        shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF0D47A1.toInt(), 0xFF2C6AA0.toInt(), Shader.TileMode.CLAMP)
    })
    fun p(size: Float, color: Int = 0xFFFFFFFF.toInt(), bold: Boolean = false) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; isFakeBoldText = bold; textAlign = Paint.Align.CENTER }
    val soft = 0xFFBBDEFB.toInt()
    val cx = w / 2f
    c.drawText(t("השנה שלי ב-WalkRun", "My year on WalkRun"), cx, 130f, p(56f, bold = true))
    c.drawText("${r.year}", cx, 210f, p(64f, soft, bold = true))
    c.drawText(String.format(Locale.US, "%.1f", r.km), cx, 420f, p(190f, bold = true))
    c.drawText(t("קילומטרים", "kilometers"), cx, 490f, p(48f, soft))
    val tiles = listOf(
        "${r.count}" to t("אימונים", "workouts"), "${r.hours.roundToInt()}" to t("שעות", "hours"),
        String.format(Locale.US, "%,d", r.steps) to t("צעדים", "steps"),
        "${r.climbM.roundToInt()}" to t("מטר טיפוס", "m climbed"), "${r.kcal.roundToInt()}" to t("קלוריות", "kcal"),
        "${r.longestStreak}" to t("ימים ברצף", "day streak")
    )
    val rtl = Lang.isHebrew
    val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x26FFFFFF }
    tiles.forEachIndexed { i, (v, l) ->
        val col = i % 3
        val row = i / 3
        val left = 60f + (if (rtl) 2 - col else col) * 330f // In the reading direction: right to left in Hebrew.
        val top = 570f + row * 230f
        c.drawRoundRect(RectF(left, top, left + 300f, top + 200f), 36f, 36f, box)
        c.drawText(v, left + 150f, top + 105f, p(64f, bold = true))
        c.drawText(l, left + 150f, top + 160f, p(36f, soft))
    }
    var y = 1100f
    r.bestMonth?.let { c.drawText(t("החודש החזק: ${YearReview.MONTHS[it - 1]}", "Best month: ${YearReview.MONTHS[it - 1]}"), cx, y, p(40f)); y += 60f }
    r.fastestPace?.let { c.drawText(t("הקצב המהיר: ${Format.pace(it)} לק\"מ", "Fastest pace: ${Format.pace(it)} /km"), cx, y, p(40f)); y += 60f }
    c.drawText("WalkRun", cx, 1300f, p(34f, soft))
    val file = File(context.cacheDir, "reports/year_${r.year}.png")
    file.parentFile?.mkdirs()
    FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
    return file
}
