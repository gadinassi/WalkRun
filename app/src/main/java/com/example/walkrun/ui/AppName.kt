package com.example.walkrun.ui

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle

/**
 * The name of the app: "AI" in orange, "Walking" in the color of the text around it. The app was called Walk&Run until
 * version 1.3. The ids, the repository and the backup keep the old name, so an installed copy is updated and not replaced.
 */
private const val AI = "AI"
private const val WALKING = " Walking"

/** Dark enough to read on a light background, and light enough on a dark one. The logo uses the same orange. */
private val AiOnLight = Color(0xFFE65100)
private val AiOnDark = Color(0xFFFFB74D)

@Composable
fun appName(): AnnotatedString {
    val ai = if (LocalDarkTheme.current) AiOnDark else AiOnLight
    return buildAnnotatedString {
        withStyle(SpanStyle(color = ai)) { append(AI) }
        append(WALKING)
    }
}

/** The name on a dark picture for sharing. [x] is its left edge, or its middle when [paint] is centered. */
fun Canvas.drawAppName(x: Float, y: Float, paint: Paint) {
    val left = Paint(paint).apply { textAlign = Paint.Align.LEFT }
    val start = if (paint.textAlign == Paint.Align.CENTER) x - left.measureText(AI + WALKING) / 2 else x
    drawText(AI, start, y, Paint(left).apply { color = 0xFFFFB74D.toInt() })
    drawText(WALKING, start + left.measureText(AI), y, left)
}
