package com.example.walkrun.report

import com.example.walkrun.util.t
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.walkrun.data.TrackPointEntity
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.ui.drawAppName
import com.example.walkrun.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.roundToInt

/** A square image of one workout (route line and the main numbers), shared to WhatsApp with a short text. */
object ShareCard {
    private const val S = 1080
    private const val WHATSAPP = "com.whatsapp"
    private const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    private val BG = Color.rgb(0x0D, 0x47, 0xA1)
    private val ROUTE = Color.rgb(0xFF, 0xB3, 0x00)
    private val WHITE = Color.WHITE
    private val SOFT = Color.argb(200, 255, 255, 255)

    /** The message text under the image. */
    fun text(w: WorkoutEntity): String = buildList {
        add("${if (WorkoutType.from(w.type) == WorkoutType.RUN) "🏃" else "🚶"} ${w.title ?: WorkoutType.from(w.type).label} · ${Format.date(w.startTime)}")
        add(t("📏 ${Format.km(w.distanceM)} ק\"מ · ⏱️ ${Format.duration(w.durationMs)} · קצב ${Format.pace(Format.avgPace(w.durationMs, w.distanceM))}", "📏 ${Format.km(w.distanceM)} km · ⏱️ ${Format.duration(w.durationMs)} · pace ${Format.pace(Format.avgPace(w.durationMs, w.distanceM))}"))
        val extra = listOfNotNull(
            w.avgHr?.let { "❤️ $it" },
            t("🔥 ${w.calories.roundToInt()} קק\"ל", "🔥 ${w.calories.roundToInt()} kcal"),
            w.elevationGainM.roundToInt().takeIf { it > 0 }?.let { t("⛰️ $it מ'", "⛰️ $it m") }
        )
        add(extra.joinToString(" · "))
        Weather.line(w)?.let { add(it) }
        if (w.records.isNotEmpty()) add(t("🏆 שיא אישי: ", "🏆 Personal record: ") + w.records.joinToString(", ") { it.label })
        add("— AI Walking")
    }.joinToString("\n")

    suspend fun image(context: Context, w: WorkoutEntity, points: List<TrackPointEntity>): File = withContext(Dispatchers.Default) {
        val bmp = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(BG)
        val right = S - 60f
        fun p(size: Float, color: Int = WHITE, bold: Boolean = false, align: Paint.Align = Paint.Align.RIGHT) =
            Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; isFakeBoldText = bold; textAlign = align }

        c.drawText(w.title ?: WorkoutType.from(w.type).label, right, 110f, p(60f, bold = true))
        c.drawText(Format.date(w.startTime), right, 170f, p(36f, SOFT))
        Weather.line(w)?.let { c.drawText(it, right, 220f, p(34f, SOFT)) }

        drawRoute(c, points, RectF(90f, 260f, S - 90f, 760f))

        // Three big numbers.
        val cols = listOf(
            Format.km(w.distanceM) to t("ק\"מ", "km"),
            Format.duration(w.durationMs) to t("זמן", "time"),
            Format.pace(Format.avgPace(w.durationMs, w.distanceM)) to t("קצב לק\"מ", "pace /km")
        )
        cols.forEachIndexed { i, (v, label) ->
            val x = S - (S / 3f) * i - S / 6f
            c.drawText(v, x, 880f, p(78f, bold = true, align = Paint.Align.CENTER))
            c.drawText(label, x, 930f, p(34f, SOFT, align = Paint.Align.CENTER))
        }
        val bottom = listOfNotNull(
            w.avgHr?.let { t("דופק $it", "HR $it") },
            t("${w.calories.roundToInt()} קלוריות", "${w.calories.roundToInt()} kcal"),
            w.elevationGainM.roundToInt().takeIf { it > 0 }?.let { t("טיפוס $it מ'", "climb $it m") }
        ).joinToString("   ·   ")
        c.drawText(bottom, S / 2f, 1010f, p(36f, SOFT, align = Paint.Align.CENTER))
        c.drawAppName(60f, 1050f, p(30f, SOFT, align = Paint.Align.LEFT))

        val file = File(context.cacheDir, "reports/share_${w.id}.png")
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        file
    }

    /** The route line, kept in proportion and centered in [box]. Each pause starts a new line. */
    private fun drawRoute(c: Canvas, points: List<TrackPointEntity>, box: RectF) {
        if (points.size < 2) return
        val lat0 = points.map { it.lat }.average()
        val k = cos(Math.toRadians(lat0))
        val xs = points.map { it.lon * k }
        val ys = points.map { it.lat }
        val w = (xs.max() - xs.min()).coerceAtLeast(1e-6)
        val h = (ys.max() - ys.min()).coerceAtLeast(1e-6)
        val scale = minOf(box.width() / w, box.height() / h)
        val ox = box.left + (box.width() - w * scale).toFloat() / 2
        val oy = box.top + (box.height() - h * scale).toFloat() / 2
        fun x(i: Int) = (ox + (xs[i] - xs.min()) * scale).toFloat()
        fun y(i: Int) = (oy + (ys.max() - ys[i]) * scale).toFloat()
        val path = Path()
        var seg: Int? = null
        points.forEachIndexed { i, pt ->
            if (pt.segment != seg) { path.moveTo(x(i), y(i)); seg = pt.segment } else path.lineTo(x(i), y(i))
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ROUTE; style = Paint.Style.STROKE; strokeWidth = 12f
            strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
        })
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        dot.color = Color.rgb(0x43, 0xA0, 0x47); c.drawCircle(x(0), y(0), 18f, dot)
        dot.color = Color.rgb(0xE5, 0x39, 0x35); c.drawCircle(x(points.lastIndex), y(points.lastIndex), 18f, dot)
    }

    /** Opens WhatsApp with the image and text; the user picks the chat. Without WhatsApp, the share menu. */
    suspend fun toWhatsApp(context: Context, w: WorkoutEntity, points: List<TrackPointEntity>) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", image(context, w, points))
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, text(w))
            clipData = ClipData.newUri(context.contentResolver, "workout", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val pm = context.packageManager
        val app = listOf(WHATSAPP, WHATSAPP_BUSINESS).firstOrNull { Intent(send).setPackage(it).resolveActivity(pm) != null }
        if (app != null) context.startActivity(Intent(send).setPackage(app))
        else {
            Toast.makeText(context, t("WhatsApp לא מותקן. בחר אפליקציה אחרת.", "WhatsApp isn't installed. Choose another app."), Toast.LENGTH_SHORT).show()
            context.startActivity(Intent.createChooser(send, t("שיתוף האימון", "Share workout")))
        }
    }
}
