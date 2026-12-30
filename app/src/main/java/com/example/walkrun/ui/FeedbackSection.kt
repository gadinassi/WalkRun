package com.example.walkrun.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.walkrun.BuildConfig
import com.example.walkrun.util.t

enum class FeedbackKind {
    IDEA, BUG, OTHER;

    val label: String
        get() = when (this) {
            IDEA -> t("💡 הצעה לשיפור", "💡 Suggestion")
            BUG -> t("🐞 תקלה", "🐞 Bug")
            OTHER -> t("💬 הערה", "💬 Comment")
        }

    val subject: String
        get() = when (this) {
            IDEA -> t("הצעה לשיפור", "Suggestion")
            BUG -> t("דיווח על תקלה", "Bug report")
            OTHER -> t("הערה", "Comment")
        }
}

object Feedback {
    /** Version, Android and phone model: helps to understand a bug. No personal or health data. */
    fun deviceInfo(): String =
        "AI Walking ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"

    fun body(text: String, withInfo: Boolean): String =
        text.trim() + if (withInfo) "\n\n—\n${deviceInfo()}" else ""

    /** Opens the email app with everything filled in. The user sends it. Returns false when there is no email app. */
    fun send(context: Context, kind: FeedbackKind, text: String, withInfo: Boolean): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(BuildConfig.FEEDBACK_EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, "AI Walking – ${kind.subject}")
            putExtra(Intent.EXTRA_TEXT, body(text, withInfo))
        }
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}

/** Settings → suggestions and comments: a short form that opens the email app, ready to send. */
@Composable
fun FeedbackSection() {
    val context = LocalContext.current
    var kind by rememberSaveable { mutableStateOf(FeedbackKind.IDEA) }
    var text by rememberSaveable { mutableStateOf("") }
    var withInfo by rememberSaveable { mutableStateOf(true) }
    val configured = BuildConfig.FEEDBACK_EMAIL.isNotBlank()

    Text(t("מה היית רוצה לשפר, מה לא עבד, או מה אהבת? כל הערה נקראת.", "What would you improve, what didn't work, or what did you like? Every comment is read."))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FeedbackKind.entries.forEach { k ->
            FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) })
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = {
            Text(
                when (kind) {
                    FeedbackKind.IDEA -> t("מה להוסיף או לשנות?", "What should we add or change?")
                    FeedbackKind.BUG -> t("מה קרה, ומה ציפית שיקרה?", "What happened, and what did you expect?")
                    FeedbackKind.OTHER -> t("ההערה שלך", "Your comment")
                }
            )
        },
        minLines = 5,
        modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp)
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = withInfo, onCheckedChange = { withInfo = it })
        Text(t("לצרף גרסה ודגם טלפון (עוזר לתקן תקלות)", "Attach app version and phone model (helps fix bugs)"))
    }
    if (withInfo) {
        Text(
            Feedback.deviceInfo(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline
        )
    }
    Button(
        enabled = configured && text.isNotBlank(),
        onClick = {
            // The text stays: if the email is cancelled, nothing is lost.
            if (!Feedback.send(context, kind, text, withInfo)) Toast.makeText(context, t("לא נמצאה אפליקציית דואר בטלפון.", "No email app found on this phone."), Toast.LENGTH_LONG).show()
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text(t("המשך לשליחה במייל", "Continue to email")) }
    Text(
        if (configured) t("ייפתח מייל מוכן. השליחה עצמה נעשית ממך, ואפשר לערוך לפני כן.", "A ready email will open. You send it yourself, and can edit it first.")
        else t("כתובת המשוב עוד לא הוגדרה בגרסה הזו.", "The feedback address is not set in this version."),
        style = MaterialTheme.typography.bodySmall,
        color = if (configured) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.error
    )
}
