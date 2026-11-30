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
        TopAppBar(title = { Text("🎉 השנה שלך") }, navigationIcon = { TextButton(onClick = onBack) { Text("חזרה") } })
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { year-- }) { Text("→") }
                Text("$year", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                TextButton(enabled = year < LocalDate.now().year, onClick = { year++ }) { Text("←") }
            }
            if (r.count == 0) {
                Text("אין אימונים בשנה הזו.")
                return@Column
            }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0D47A1), contentColor = Color.White)) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(String.format(Locale.US, "%.1f", r.km), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                    Text("קילומטרים ב-$year", style = MaterialTheme.typography.titleMedium)
                    if (r.jerusalemTrips >= 1) Text("כמו ${String.format(Locale.US, "%.1f", r.jerusalemTrips)} פעמים מתל אביב לירושלים 🚶", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Tiles(listOf(
                "${r.count}" to "אימונים",
                "${r.hours.roundToInt()}" to "שעות",
                "${(r.kcal / 1000).let { if (it >= 10) it.roundToInt().toString() else String.format(Locale.US, "%.1f", it) }}K" to "קלוריות",
                "${r.climbM.roundToInt()}" to "מטר טיפוס",
                String.format(Locale.US, "%,d", r.steps) to "צעדים",
                "${r.longestStreak}" to "ימים ברצף"
            ))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("✨ רגעים מהשנה", fontWeight = FontWeight.Bold)
                    r.bestMonth?.let { Text("📅 החודש החזק: ${YearReview.MONTHS[it - 1]} – ${String.format(Locale.US, "%.1f", r.bestMonthKm)} ק\"מ") }
                    r.longest?.let { Text("🛣️ האימון הארוך: ${Format.km(it.distanceM)} ק\"מ ב-${Format.date(it.startTime).take(10)}") }
                    r.fastestPace?.let { Text("⚡ הקצב המהיר (3 ק\"מ ומעלה): ${Format.pace(it)} לק\"מ") }
                    r.favoriteDay?.let { Text("❤️ היום האהוב: יום ${YearReview.DAYS[it]}" + (r.favoriteTime?.let { t -> ", בעיקר ב$t" } ?: "")) }
                    if (r.badges > 0) Text("🏅 ${r.badges} הישגים חדשים השנה")
                }
            }
            Button(onClick = { scope.launch { share(context, r) } }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("שיתוף סיכום השנה")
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
    val text = "השנה שלי ב-WalkRun ${r.year}: ${String.format(Locale.US, "%.1f", r.km)} ק\"מ ב-${r.count} אימונים 🏃\n${ShareApp.PLAY_URL}"
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, text)
        clipData = ClipData.newUri(context.contentResolver, "year", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "שיתוף סיכום השנה"))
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
    c.drawText("השנה שלי ב-WalkRun", cx, 130f, p(56f, bold = true))
    c.drawText("${r.year}", cx, 210f, p(64f, soft, bold = true))
    c.drawText(String.format(Locale.US, "%.1f", r.km), cx, 420f, p(190f, bold = true))
    c.drawText("קילומטרים", cx, 490f, p(48f, soft))
    val tiles = listOf(
        "${r.count}" to "אימונים", "${r.hours.roundToInt()}" to "שעות", String.format(Locale.US, "%,d", r.steps) to "צעדים",
        "${r.climbM.roundToInt()}" to "מטר טיפוס", "${r.kcal.roundToInt()}" to "קלוריות", "${r.longestStreak}" to "ימים ברצף"
    )
    val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x26FFFFFF }
    tiles.forEachIndexed { i, (v, l) ->
        val col = i % 3
        val row = i / 3
        val left = 60f + (2 - col) * 330f // Right to left, like the text.
        val top = 570f + row * 230f
        c.drawRoundRect(RectF(left, top, left + 300f, top + 200f), 36f, 36f, box)
        c.drawText(v, left + 150f, top + 105f, p(64f, bold = true))
        c.drawText(l, left + 150f, top + 160f, p(36f, soft))
    }
    var y = 1100f
    r.bestMonth?.let { c.drawText("החודש החזק: ${YearReview.MONTHS[it - 1]}", cx, y, p(40f)); y += 60f }
    r.fastestPace?.let { c.drawText("הקצב המהיר: ${Format.pace(it)} לק\"מ", cx, y, p(40f)); y += 60f }
    c.drawText("WalkRun", cx, 1300f, p(34f, soft))
    val file = File(context.cacheDir, "reports/year_${r.year}.png")
    file.parentFile?.mkdirs()
    FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
    return file
}
