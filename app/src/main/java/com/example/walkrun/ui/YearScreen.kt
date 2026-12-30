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
import android.net.Uri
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.walkrun.data.FitnessAge
import com.example.walkrun.data.Perspective
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.YearReview
import com.example.walkrun.tracking.LatLon
import com.example.walkrun.util.Format
import com.example.walkrun.util.Lang
import com.example.walkrun.util.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Statistics → "your year": the totals and highlights of one year or of everything since the first workout, the
 * fitness age, the totals in perspective, and a picture to share. [startYear]: the year to open. Null = this year.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearScreen(app: WalkRunApp, startYear: Int? = null, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    val configured by app.settings.profileConfigured.collectAsStateWithLifecycle(initialValue = true)
    val homePlace by app.settings.homePlace.collectAsStateWithLifecycle(initialValue = null)
    var year by rememberSaveable { mutableStateOf(startYear ?: LocalDate.now().year) }
    var allTime by rememberSaveable { mutableStateOf(false) }
    val shown = if (allTime) null else year
    val r = remember(workouts, shown) { YearReview.of(workouts, shown) }
    val fitness = remember(workouts, shown, profile, configured) {
        if (configured) FitnessAge.of(YearReview.select(workouts, shown), profile) else null
    }
    // Home from the route planner, else where most of the workouts start. It stays on the phone.
    var usualStart by remember { mutableStateOf<LatLon?>(null) }
    LaunchedEffect(workouts.size) { usualStart = Perspective.usualStart(app.workouts.lastStarts()) }
    val perspective = remember(r, homePlace, usualStart) { Perspective.of(r.km, r.climbM, r.kcal, homePlace?.point ?: usualStart) }
    Scaffold(topBar = {
        TopAppBar(title = { Text(t("🎉 השנה שלך", "🎉 Your year")) }, navigationIcon = { TextButton(onClick = onBack) { Text(t("חזרה", "Back")) } })
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !allTime, onClick = { allTime = false }, label = { Text(t("שנה", "Year")) })
                FilterChip(selected = allTime, onClick = { allTime = true }, label = { Text(t("הכל מאז ההתחלה", "Since you started")) })
            }
            if (!allTime) Row(verticalAlignment = Alignment.CenterVertically) {
                // The previous year sits at the reading start: right in Hebrew, left in English.
                TextButton(onClick = { year-- }) { Text(if (Lang.isHebrew) "→" else "←") }
                Text("$year", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                TextButton(enabled = year < LocalDate.now().year, onClick = { year++ }) { Text(if (Lang.isHebrew) "←" else "→") }
            }
            if (r.count == 0) {
                Text(if (allTime) t("אין עדיין אימונים.", "No workouts yet.") else t("אין אימונים בשנה הזו.", "No workouts this year."))
                return@Column
            }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0D47A1), contentColor = Color.White)) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(String.format(Locale.US, "%.1f", r.km), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                    Text(if (allTime) t("קילומטרים מאז ההתחלה", "kilometers since you started") else t("קילומטרים ב-$year", "kilometers in $year"), style = MaterialTheme.typography.titleMedium)
                    if (allTime) r.firstStart?.let {
                        Text(t("האימון הראשון: ${Format.date(it).take(10)}", "First workout: ${Format.date(it).take(10)}"), style = MaterialTheme.typography.bodyMedium)
                    }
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
                    Text(if (allTime) t("✨ רגעי השיא", "✨ Highlights") else t("✨ רגעים מהשנה", "✨ Highlights of the year"), fontWeight = FontWeight.Bold)
                    r.bestMonth?.let { Text(t("📅 החודש החזק: ${YearReview.MONTHS[it - 1]} – ${String.format(Locale.US, "%.1f", r.bestMonthKm)} ק\"מ", "📅 Best month: ${YearReview.MONTHS[it - 1]} – ${String.format(Locale.US, "%.1f", r.bestMonthKm)} km")) }
                    r.longest?.let { Text(t("🛣️ האימון הארוך: ${Format.km(it.distanceM)} ק\"מ ב-${Format.date(it.startTime).take(10)}", "🛣️ Longest workout: ${Format.km(it.distanceM)} km on ${Format.date(it.startTime).take(10)}")) }
                    r.fastestPace?.let { Text(t("⚡ הקצב המהיר (3 ק\"מ ומעלה): ${Format.pace(it)} לק\"מ", "⚡ Fastest pace (3 km or more): ${Format.pace(it)} /km")) }
                    r.favoriteDay?.let { Text(t("❤️ היום האהוב: יום ${YearReview.DAYS[it]}", "❤️ Favorite day: ${YearReview.DAYS[it]}") + (r.favoriteTime?.let { ft -> YearReview.favoriteTimeText(ft) } ?: "")) }
                    if (r.badges > 0) Text(
                        if (allTime) t("🏅 ${r.badges} הישגים", "🏅 ${r.badges} badges")
                        else t("🏅 ${r.badges} הישגים חדשים השנה", "🏅 ${r.badges} new badges this year")
                    )
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t("🔭 בפרספקטיבה", "🔭 In perspective"), fontWeight = FontWeight.Bold)
                    perspective.lines().forEach { Text(it) }
                }
            }
            FitnessAgeCard(fitness, configured, profile, allTime, year)
            if (configured) {
                // The 12 months up to the end of the year shown (up to now, in this year).
                val trend = remember(workouts, shown, profile) {
                    val now = YearMonth.now()
                    FitnessAge.byMonth(workouts, profile, last = if (allTime) now else minOf(now, YearMonth.of(year, 12)), count = if (allTime) 24 else 12)
                }
                FitnessTrendCard(trend)
            }
            Button(onClick = { scope.launch { share(context, r, fitness, perspective) } }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (allTime) t("שיתוף הסיכום", "Share the summary") else t("שיתוף סיכום השנה", "Share your year"))
            }
        }
    }
}

/** The fitness age, how it was estimated, and how it is calculated. */
@Composable
private fun FitnessAgeCard(f: FitnessAge.Result?, configured: Boolean, profile: UserProfile, allTime: Boolean, year: Int) {
    var explain by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF1B5E20), contentColor = Color.White)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(t("🧬 גיל הכושר שלך", "🧬 Your fitness age"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (f == null) {
                Text(
                    if (!configured) t("כדי לחשב, הזן תאריך לידה, מין ומשקל בהגדרות.", "To calculate it, enter your date of birth, sex and weight in Settings.")
                    else t("צריך הליכה של קילומטר ו-10 דקות לפחות, או ריצה של קילומטר.", "It needs a walk of at least 1 km and 10 minutes, or a 1 km run."),
                    textAlign = TextAlign.Center
                )
            } else {
                // For a past year: the age at its end.
                val today = LocalDate.now()
                val age = FitnessAge.ageOn(profile.birthDate, if (allTime || year >= today.year) today else LocalDate.of(year, 12, 31))
                val diff = age - f.age
                Text("${f.age}", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        diff > 1 -> t("צעיר ב-$diff שנים מהגיל שלך ($age) 🔥", "$diff years younger than your age ($age) 🔥")
                        diff == 1 -> t("צעיר בשנה מהגיל שלך ($age) 🔥", "1 year younger than your age ($age) 🔥")
                        diff == 0 -> t("בדיוק כמו הגיל שלך 👍", "Exactly your age 👍")
                        diff == -1 -> t("מבוגר בשנה מהגיל שלך ($age). יש לאן להשתפר 💪", "1 year older than your age ($age). Room to improve 💪")
                        else -> t("מבוגר ב-${-diff} שנים מהגיל שלך ($age). יש לאן להשתפר 💪", "${-diff} years older than your age ($age). Room to improve 💪")
                    },
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                )
                val vo2 = f.vo2max.roundToInt()
                val period = if (allTime) t("מכל האימונים", "of all your workouts") else t("של השנה", "of the year")
                Text(
                    when (f.basis) {
                        FitnessAge.Basis.RUN -> t("לפי הריצה הטובה $period · VO₂max משוער $vo2.", "From the best run $period · estimated VO₂max $vo2.")
                        FitnessAge.Basis.WALK_WITH_HR -> t("לפי ההליכה הטובה $period, עם הדופק שנמדד · VO₂max משוער $vo2.",
                            "From the best walk $period, with your measured heart rate · estimated VO₂max $vo2.")
                        FitnessAge.Basis.WALK_ESTIMATED_HR -> t("לפי ההליכה המהירה $period, עם דופק משוער · VO₂max משוער $vo2. עם מד דופק התוצאה מדויקת יותר.",
                            "From the fastest walk $period, with an estimated heart rate · estimated VO₂max $vo2. A heart rate sensor makes it more accurate.")
                    },
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
                )
            }
            TextButton(onClick = { explain = true }) {
                Text(t("הערכה בכיף, לא בדיקה רפואית · איך זה מחושב?", "A fun estimate, not a medical test · How is it calculated?"),
                    color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
        }
    }
    if (explain) {
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text(t("איך מחושב גיל הכושר", "How the fitness age is calculated")) },
            text = {
                Text(
                    t(
                        "מכל אימון מחושב VO₂max משוער, מדד לכושר אירובי, והגבוה ביותר קובע.\n\n" +
                            "ריצה של קילומטר ומעלה: מהזמן והמרחק, בנוסחה של דניאלס וגילברט.\n\n" +
                            "הליכה של קילומטר ו-10 דקות ומעלה: בנוסחה של מבחן ההליכה של רוקפורט, לפי הקצב, הדופק, המשקל, הגיל והמין. " +
                            "בלי מד דופק, הדופק מוערך לפי מהירות ההליכה.\n\n" +
                            "גיל הכושר הוא הגיל שבו הממוצע של גברים או נשים שווה לערך שלך.",
                        "Each workout gives an estimated VO₂max, a measure of aerobic fitness. The highest one counts.\n\n" +
                            "A run of 1 km or more: from time and distance, by the Daniels–Gilbert formula.\n\n" +
                            "A walk of 1 km and 10 minutes or more: by the Rockport walking test formula, from pace, heart rate, weight, age and sex. " +
                            "Without a sensor, the heart rate is estimated from your walking speed.\n\n" +
                            "Your fitness age is the age at which the average for men or women equals your value."
                    ),
                    Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = { TextButton(onClick = { explain = false }) { Text(t("סגירה", "Close")) } },
            dismissButton = {
                TextButton(onClick = {
                    val url = t("https://gadinassi.github.io/articles/fitness-age.html", "https://gadinassi.github.io/articles/en/fitness-age.html")
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) { Text(t("להסבר המלא", "Full explanation")) }
            }
        )
    }
}

/** Home screen, in December and January: opens the review of the year that ends or has just ended. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearReadyCard(workouts: List<WorkoutEntity>, onOpen: (Int) -> Unit) {
    val today = LocalDate.now()
    val year = when (today.monthValue) { 12 -> today.year; 1 -> today.year - 1; else -> return }
    val any = remember(workouts, year) { YearReview.select(workouts, year).isNotEmpty() }
    if (!any) return
    Card(onClick = { onOpen(year) }, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0D47A1), contentColor = Color.White)) {
        Column(Modifier.padding(14.dp)) {
            Text(t("🎉 הסיכום של $year מוכן", "🎉 Your $year is ready"), fontWeight = FontWeight.Bold)
            Text(t("גיל הכושר שלך, כמה נשאר עד הירח ועוד", "Your fitness age, how far to the moon, and more"), style = MaterialTheme.typography.bodySmall)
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
private suspend fun share(context: Context, r: YearReview, fitness: FitnessAge.Result?, perspective: Perspective) {
    val file = withContext(Dispatchers.Default) { yearImage(context, r, fitness, perspective) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val text = if (r.year == null) t(
        "AI Walking מאז ההתחלה: ${String.format(Locale.US, "%.1f", r.km)} ק\"מ ב-${r.count} אימונים 🏃\n${ShareApp.PLAY_URL}",
        "AI Walking since I started: ${String.format(Locale.US, "%.1f", r.km)} km in ${r.count} workouts 🏃\n${ShareApp.PLAY_URL}"
    ) else t(
        "השנה שלי ב-AI Walking ${r.year}: ${String.format(Locale.US, "%.1f", r.km)} ק\"מ ב-${r.count} אימונים 🏃\n${ShareApp.PLAY_URL}",
        "My ${r.year} on AI Walking: ${String.format(Locale.US, "%.1f", r.km)} km in ${r.count} workouts 🏃\n${ShareApp.PLAY_URL}"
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

private fun yearImage(context: Context, r: YearReview, fitness: FitnessAge.Result?, perspective: Perspective): File {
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
    if (r.year == null) c.drawAppName(cx, 130f, p(56f, bold = true))
    else c.drawText(t("השנה שלי ב-AI Walking", "My year on AI Walking"), cx, 130f, p(56f, bold = true))
    c.drawText(r.year?.toString() ?: t("מאז ההתחלה", "Since I started"), cx, 210f, p(64f, soft, bold = true))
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
    var y = 1080f
    fun line(text: String, bold: Boolean = false) { c.drawText(text, cx, y, p(38f, bold = bold)); y += 52f }
    fitness?.let { line(t("🧬 גיל הכושר שלי: ${it.age}", "🧬 My fitness age: ${it.age}"), bold = true) }
    r.bestMonth?.let { line(t("החודש החזק: ${YearReview.MONTHS[it - 1]}", "Best month: ${YearReview.MONTHS[it - 1]}")) }
    r.fastestPace?.let { line(t("הקצב המהיר: ${Format.pace(it)} לק\"מ", "Fastest pace: ${Format.pace(it)} /km")) }
    line(perspective.lines().first())
    c.drawAppName(cx, 1300f, p(34f, soft))
    val file = File(context.cacheDir, "reports/year_${r.year ?: "all"}.png")
    file.parentFile?.mkdirs()
    FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
    return file
}
