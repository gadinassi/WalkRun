package com.example.walkrun.ui

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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

private val MusicGray = Color(0xFF455A64)

@Composable
fun MusicControls(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Left to right on purpose: ⏮ ⏯ ⏭ reads the same way in every language.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        Row(
            modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("🎵", style = MaterialTheme.typography.titleMedium)
            RoundIconButton(Glyph.PREV, MusicGray, 44.dp, "שיר קודם") { Music.key(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
            RoundIconButton(Glyph.PLAY_PAUSE, MusicGray, 44.dp, "הפעלה או עצירה של המוזיקה") {
                Music.key(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            }
            RoundIconButton(Glyph.NEXT, MusicGray, 44.dp, "שיר הבא") { Music.key(context, KeyEvent.KEYCODE_MEDIA_NEXT) }
        }
    }
}
