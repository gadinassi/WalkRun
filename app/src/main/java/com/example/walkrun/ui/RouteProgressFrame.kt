package com.example.walkrun.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Progress along the followed route, drawn as a bar along the whole edge of the screen.
 * It starts at the top center and goes clockwise; a full frame = the route is done.
 * Green when ahead of (or level with) the earlier workout, orange when behind.
 */
@Composable
fun RouteProgressFrame(progress: Float, behind: Boolean, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(600), label = "routeProgress")
    val color = when {
        progress >= 1f -> Color(0xFF1E88E5)
        behind -> Color(0xFFFB8C00)
        else -> StartGreen
    }
    Canvas(modifier.fillMaxSize()) {
        val stroke = 8.dp.toPx()
        val half = stroke / 2
        // Phone screens have round corners; follow them so the bar stays visible there.
        val r = 36.dp.toPx()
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
        // The whole frame faintly, so it is clear how much is left.
        drawPath(path, color.copy(alpha = 0.18f), style = Stroke(stroke))
        if (shown > 0f) {
            val measure = PathMeasure().apply { setPath(path, false) }
            val done = Path()
            measure.getSegment(0f, measure.length * shown, done, true)
            drawPath(done, color, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}
