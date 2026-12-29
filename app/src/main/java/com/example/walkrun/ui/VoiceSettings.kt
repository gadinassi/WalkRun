package com.example.walkrun.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.tts.Voice
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.tracking.VoiceAnnouncer
import com.example.walkrun.tracking.VoiceChoice
import com.example.walkrun.tracking.VoiceSpeed
import com.example.walkrun.util.Lang
import com.example.walkrun.util.t
import kotlinx.coroutines.launch

/** The voice of the announcements and its speed. Each choice is saved at once and says an example. */
@Composable
fun VoiceSettings(app: WalkRunApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val choice by app.settings.voice.collectAsStateWithLifecycle(initialValue = VoiceChoice())
    var announcer by remember { mutableStateOf<VoiceAnnouncer?>(null) }
    /** Null = the speech engine is still starting. */
    var voices by remember { mutableStateOf<List<Voice>?>(null) }
    var hasLanguage by remember { mutableStateOf(true) }

    // The app language is a key: another language has other voices.
    DisposableEffect(Lang.choice) {
        lateinit var created: VoiceAnnouncer
        // Called later on the main thread, never inside the constructor.
        created = VoiceAnnouncer(context) {
            hasLanguage = created.hasLanguage
            voices = created.voices()
        }
        announcer = created
        onDispose {
            announcer = null
            created.shutdown()
        }
    }

    fun sayExample(c: VoiceChoice) {
        val v = announcer ?: return
        v.choice = c
        v.preview(
            t(
                "עד עכשיו 5.2 קילומטר. זמן 31 דקות ו-10 שניות. עוד 50 מטר פונים ימינה.",
                "Distance 5.2 kilometers. Time 31 minutes 10 seconds. In 50 meters, turn right."
            )
        )
    }
    fun select(c: VoiceChoice) {
        scope.launch { app.settings.setVoice(c) }
        sayExample(c)
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(t("קול ההקראה", "Voice"), style = MaterialTheme.typography.titleSmall)
        if (!hasLanguage) Text(
            t(
                "בטלפון לא מותקן קול בעברית, ולכן ההודעות לא יישמעו נכון. אפשר להתקין אותו בהגדרות הקול של הטלפון.",
                "The phone has no English voice installed, so the announcements will not sound right. Install one in the phone's voice settings."
            ),
            color = MaterialTheme.colorScheme.error
        )
        val list = voices.orEmpty()
        // With one voice there is nothing to choose.
        if (list.size > 1) {
            VoiceRow(t("ברירת המחדל של הטלפון", "The phone's default"), choice.name == null) { select(choice.copy(name = null)) }
            list.forEachIndexed { i, v ->
                VoiceRow(t("קול ${i + 1}", "Voice ${i + 1}"), choice.name == v.name) { select(choice.copy(name = v.name)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t("מהירות", "Speed"))
            VoiceSpeed.entries.forEach { s ->
                FilterChip(
                    selected = choice.speed == s,
                    onClick = { select(choice.copy(speed = s)) },
                    label = {
                        Text(
                            when (s) {
                                VoiceSpeed.SLOW -> t("איטית", "Slow")
                                VoiceSpeed.NORMAL -> t("רגילה", "Normal")
                                VoiceSpeed.FAST -> t("מהירה", "Fast")
                            }
                        )
                    }
                )
            }
        }
        OutlinedButton(enabled = voices != null, onClick = { sayExample(choice) }, modifier = Modifier.fillMaxWidth()) {
            Text(t("▶ השמעת דוגמה", "▶ Play an example"))
        }
        TextButton(onClick = {
            try {
                context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(
                    context,
                    t("אפשר למצוא את זה בהגדרות הטלפון, בחיפוש \"המרת טקסט לדיבור\".", "Search the phone settings for \"text-to-speech\"."),
                    Toast.LENGTH_LONG
                ).show()
            }
        }) { Text(t("קולות נוספים בהגדרות הטלפון", "More voices in the phone settings")) }
        Text(t("הקול והמהירות נשמרים מיד.", "The voice and the speed are saved at once."), style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
    }
}

@Composable
private fun VoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label)
    }
}
