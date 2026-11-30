package com.example.walkrun.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Progress along the followed route, as a thick bar along the edge of the screen.
 * It starts at the top center (green start mark) and goes clockwise to the finish flag just left of it.
 * A marker shows where you are, with the percent done.
 * Green when ahead of (or level with) the earlier workout, orange when behind, blue when done.
 */
@Composable
fun RouteProgressFrame(progress: Float, behind: Boolean, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(600), label = "routeProgress")
    val color = when {
        progress >= 1f -> Color(0xFF1E88E5)
        behind -> Color(0xFFFB8C00)
        else -> StartGreen
    }
    val text = rememberTextMeasurer()
    Canvas(modifier.fillMaxSize()) {
        val stroke = 14.dp.toPx()
        val half = stroke / 2
        // Phone screens have round corners; follow them so the bar stays visible there.
        val r = 40.dp.toPx()
        val l = half
        val t = half
        val rt = size.width - half
        val b = size.height - half
        val path = Path().apply {
            moveTo(size.width / 2, t)
            lineTo(rt - r, t)
            arcTo(Rect(rt - 2 * r, t, rt, t + 2 * r), -90f, 90f, false)
            lineTo(rt, b - r)
            arcTo(Rect(rt - 2 * r, b - 2 * r, rt, b), 0f, 90f, false)
            lineTo(l + r, b)
            arcTo(Rect(l, b - 2 * r, l + 2 * r, b), 90f, 90f, false)
            lineTo(l, t + r)
            arcTo(Rect(l, t, l + 2 * r, t + 2 * r), 180f, 90f, false)
            lineTo(size.width / 2, t)
        }
        val measure = PathMeasure().apply { setPath(path, false) }
        // A gap at the top center keeps the start and the finish marks apart.
        val gap = 80.dp.toPx()
        val from = gap / 2
        val to = measure.length - gap / 2
        fun at(f: Float) = from + (to - from) * f

        // The whole way, faintly, so it is clear how much is left.
        val all = Path()
        measure.getSegment(from, to, all, true)
        drawPath(all, color.copy(alpha = 0.2f), style = Stroke(stroke, cap = StrokeCap.Round))
        if (shown > 0f) {
            val done = Path()
            measure.getSegment(from, at(shown), done, true)
            drawPath(done, color, style = Stroke(stroke, cap = StrokeCap.Round))
        }

        val markR = 15.dp.toPx()
        // Marks are kept fully on the screen (the bar itself runs along the very edge).
        val inset = markR + 4.dp.toPx()
        fun inside(o: Offset) = Offset(o.x.coerceIn(inset, size.width - inset), o.y.coerceIn(inset, size.height - inset))
        // Start: a green circle with a ▶.
        val start = inside(measure.getPosition(from))
        drawCircle(Color.White, markR + 2.dp.toPx(), start)
        drawCircle(StartGreen, markR, start)
        drawPlay(start, markR * 0.5f)
        // Finish: a checkered flag.
        val end = inside(measure.getPosition(to))
        drawCircle(Color.White, markR + 2.dp.toPx(), end)
        drawCircle(Color(0xFF263238), markR + 2.dp.toPx(), end, style = Stroke(2.dp.toPx()))
        drawFlag(end, markR * 0.6f)

        // You are here: a white dot ringed in the bar color, and the percent in a label next to it.
        val here = inside(measure.getPosition(at(shown)))
        drawCircle(Color.White, 12.dp.toPx(), here)
        drawCircle(color, 12.dp.toPx(), here, style = Stroke(4.dp.toPx()))
        drawCircle(color, 4.dp.toPx(), here)
        val label = text.measure(
            "${(shown * 100).roundToInt()}%",
            TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        )
        // The label goes inside the screen, toward its center.
        val cx = size.width / 2
        val cy = size.height / 2
        val dx = cx - here.x
        val dy = cy - here.y
        val len = hypot(dx, dy).coerceAtLeast(1f)
        val dist = 34.dp.toPx() + label.size.width / 2f
        val center = Offset(here.x + dx / len * dist, here.y + dy / len * dist)
        val padH = 8.dp.toPx()
        val padV = 3.dp.toPx()
        val w = label.size.width + 2 * padH
        val h = label.size.height + 2 * padV
        drawRoundRect(
            color, Offset(center.x - w / 2, center.y - h / 2), Size(w, h), CornerRadius(h / 2)
        )
        drawText(label, topLeft = Offset(center.x - label.size.width / 2f, center.y - label.size.height / 2f))
    }
}

private fun DrawScope.drawPlay(c: Offset, s: Float) {
    val p = Path().apply {
        moveTo(c.x - s * 0.55f, c.y - s)
        lineTo(c.x - s * 0.55f, c.y + s)
        lineTo(c.x + s * 0.95f, c.y)
        close()
    }
    drawPath(p, Color.White)
}

/** A small checkered flag on a pole. */
private fun DrawScope.drawFlag(c: Offset, s: Float) {
    val pole = 0.16f * s
    drawRect(Color(0xFF263238), Offset(c.x - s, c.y - s), Size(pole * 1.4f, 2 * s))
    val left = c.x - s + pole * 1.4f
    val top = c.y - s
    val cell = (2 * s - pole * 1.4f) / 4
    for (row in 0 until 3) for (col in 0 until 4) {
        drawRect(
            if ((row + col) % 2 == 0) Color(0xFF263238) else Color(0xFFDDE3E8),
            Offset(left + col * cell, top + row * cell), Size(cell, cell)
        )
    }
}
