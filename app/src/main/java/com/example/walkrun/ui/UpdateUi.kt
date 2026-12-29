package com.example.walkrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.BuildConfig
import com.example.walkrun.WalkRunApp
import com.example.walkrun.update.AppUpdate
import com.example.walkrun.update.NewVersion
import com.example.walkrun.util.t
import kotlinx.coroutines.launch

private fun title(v: NewVersion): String =
    v.name?.let { t("גרסה חדשה זמינה: $it", "New version available: $it") } ?: t("גרסה חדשה זמינה", "New version available")

/** What happens after the tap. An APK is downloaded by the browser, and Android asks before installing it. */
private fun howTo(v: NewVersion): String =
    if (v.url.endsWith(".apk")) t(
        "מותקנת ${BuildConfig.VERSION_NAME}. הקובץ יורד בדפדפן, ופתיחתו מתקינה את העדכון. האימונים וההגדרות נשמרים.",
        "Installed: ${BuildConfig.VERSION_NAME}. The file downloads in the browser; open it to install. Your workouts and settings are kept."
    ) else t(
        "מותקנת ${BuildConfig.VERSION_NAME}. האימונים וההגדרות נשמרים.",
        "Installed: ${BuildConfig.VERSION_NAME}. Your workouts and settings are kept."
    )

/** Home screen: shown only when a newer version was found. */
@Composable
fun UpdateCard(app: WalkRunApp) {
    val found by app.settings.newVersion.collectAsStateWithLifecycle(initialValue = null)
    val v = found ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("⬇️ ${title(v)}", fontWeight = FontWeight.Bold)
            Text(howTo(v), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { AppUpdate.open(context, v) }) { Text(t("עדכון", "Update")) }
                TextButton(onClick = { scope.launch { app.settings.hideNewVersion(v.id) } }) { Text(t("לא עכשיו", "Not now")) }
            }
        }
    }
}

/** Settings → About: check for a newer version now. */
@Composable
fun UpdateCheckButton(app: WalkRunApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<AppUpdate.Result?>(null) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (val r = result) {
            is AppUpdate.Result.Available -> {
                Text(title(r.version), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Text(howTo(r.version), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Button(onClick = { AppUpdate.open(context, r.version) }, modifier = Modifier.fillMaxWidth()) { Text(t("עדכון", "Update")) }
            }
            AppUpdate.Result.UpToDate -> Text(
                t("✓ הגרסה המותקנת היא העדכנית ביותר.", "✓ You have the latest version."),
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            AppUpdate.Result.Failed -> Text(
                t("הבדיקה לא הצליחה. בדוק את החיבור לאינטרנט ונסה שוב.", "The check failed. Check your internet connection and try again."),
                color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            null -> Unit
        }
        if (result !is AppUpdate.Result.Available) {
            OutlinedButton(
                enabled = !checking,
                onClick = {
                    checking = true
                    result = null
                    scope.launch {
                        result = AppUpdate.check(app)
                        checking = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (checking) t("בודק...", "Checking...") else t("בדיקת גרסה חדשה", "Check for a new version")) }
        }
    }
}
