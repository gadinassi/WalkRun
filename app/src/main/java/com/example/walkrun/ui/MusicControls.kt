package com.example.walkrun.ui

import com.example.walkrun.util.t
import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Controls the music app that is playing (Spotify, YouTube Music...), like the buttons of headphones.
 * Media key events go to the active media session; no permission is needed.
 */
object Music {
    fun key(context: Context, code: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }
}

/** Colors of the app icon: light sky container, track blue. */
private val MusicBlue = Color(0xFF2C6AA0)

/**
 * ⏮ ⏯ ⏭ in a rounded bar, in the colors of the app icon. Left to right on purpose:
 * this order reads the same way in every language.
 */
@Composable
fun MusicControls(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dark = LocalDarkTheme.current
    val container = if (dark) Color(0xFF1C3550) else Color(0xFFE3F1FA)
    val glyph = if (dark) Color(0xFF9CC7EA) else MusicBlue
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        androidx.compose.material3.Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
            color = container,
            modifier = modifier
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.foundation.Canvas(Modifier.size(22.dp)) { drawNotes(glyph) }
                MusicButton(Glyph.PREV, glyph, Color.Transparent, 44.dp, t("שיר קודם", "Previous song")) { Music.key(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
                MusicButton(Glyph.PLAY_PAUSE, Color.White, glyph, 52.dp, t("הפעלה או עצירה של המוזיקה", "Play or pause the music")) {
                    Music.key(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                }
                MusicButton(Glyph.NEXT, glyph, Color.Transparent, 44.dp, t("שיר הבא", "Next song")) { Music.key(context, KeyEvent.KEYCODE_MEDIA_NEXT) }
            }
        }
    }
}

@Composable
private fun MusicButton(glyph: Glyph, fg: Color, bg: Color, size: androidx.compose.ui.unit.Dp, description: String, onClick: () -> Unit) {
    androidx.compose.material3.Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.CircleShape,
        color = bg,
        modifier = Modifier.size(size).semantics {
            contentDescription = description
            role = Role.Button
        }
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize().padding(size * 0.3f)) { drawGlyph(glyph, fg) }
    }
}

/** Two eighth notes (♫), drawn so it matches the glyphs. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNotes(c: Color) {
    val w = size.width
    val h = size.height
    val stem = w * 0.1f
    drawRect(c, androidx.compose.ui.geometry.Offset(w * 0.32f, h * 0.12f), androidx.compose.ui.geometry.Size(stem, h * 0.62f))
    drawRect(c, androidx.compose.ui.geometry.Offset(w * 0.84f, h * 0.04f), androidx.compose.ui.geometry.Size(stem, h * 0.62f))
    val beam = androidx.compose.ui.graphics.Path().apply {
        moveTo(w * 0.32f, h * 0.12f); lineTo(w * 0.94f, h * 0.04f); lineTo(w * 0.94f, h * 0.2f); lineTo(w * 0.32f, h * 0.28f); close()
    }
    drawPath(beam, c)
    drawOval(c, androidx.compose.ui.geometry.Offset(w * 0.06f, h * 0.62f), androidx.compose.ui.geometry.Size(w * 0.36f, h * 0.26f))
    drawOval(c, androidx.compose.ui.geometry.Offset(w * 0.58f, h * 0.54f), androidx.compose.ui.geometry.Size(w * 0.36f, h * 0.26f))
}
