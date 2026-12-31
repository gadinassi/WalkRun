package com.example.walkrun.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.walkrun.data.GeminiKey
import com.example.walkrun.report.Gemini
import com.example.walkrun.report.GeminiCoach
import com.example.walkrun.util.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The terms of the Gemini API. */
internal const val GEMINI_MIN_AGE = 18

/** The recommendation inside the app: one tap when there is a key, and a short setup when there is none. [onUpdate]: null = no plan to go on with. */
@Composable
internal fun GeminiCard(connected: Boolean, adult: Boolean, state: GeminiCoach.State, onUpdate: (() -> Unit)?, onAsk: () -> Unit, onSetup: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val dark = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0D47A1))
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0D47A1), contentColor = Color.White)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("✨ המלצה מ-Gemini, בתוך האפליקציה", "✨ Advice from Gemini, inside the app"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            when {
                state == GeminiCoach.State.Asking -> {
                    Text(t("Gemini קורא את הנתונים ומכין תוכנית. זה יכול לקחת עד שתי דקות.", "Gemini is reading your data and making a plan. This can take up to two minutes."))
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Color.White, trackColor = Color(0xFF5C86C5))
                    TextButton(onClick = onCancel, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(t("ביטול", "Cancel")) }
                }
                !adult -> Text(t("לפי התנאים של Google, החיבור הזה זמין מגיל 18.", "By the terms of Google, this connection is for ages 18 and up."))
                connected -> {
                    Text(t("הערכה ותוכנית לשבוע, בלי העתקה והדבקה. לפני השליחה רואים בדיוק מה נשלח, והתוכנית מתעדכנת רק אחרי אישור.",
                        "An assessment and a plan for the week, with nothing to copy or paste. You see exactly what is sent first, and the plan changes only after you approve."))
                    if (onUpdate != null) {
                        Button(onClick = onUpdate, modifier = Modifier.fillMaxWidth().height(48.dp), colors = dark) { Text(t("עדכון התוכנית לפי מה שהיה", "Update the plan by what I did"), fontWeight = FontWeight.Bold) }
                        TextButton(onClick = onAsk, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(t("תוכנית חדשה מההתחלה", "A new plan from the start")) }
                    } else Button(onClick = onAsk, modifier = Modifier.fillMaxWidth().height(48.dp), colors = dark) { Text(t("קבלת המלצה", "Get advice"), fontWeight = FontWeight.Bold) }
                    TextButton(onClick = onSetup, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(t("המפתח שלי", "My key")) }
                }
                else -> {
                    Text(t("הערכה ותוכנית לשבוע, בלי לצאת מהאפליקציה ובלי העתקה והדבקה. החיבור נעשה פעם אחת, עם מפתח אישי של Gemini.",
                        "An assessment and a plan for the week, without leaving the app and with nothing to copy or paste. You connect once, with your own Gemini key."))
                    Button(onClick = onSetup, modifier = Modifier.fillMaxWidth().height(48.dp), colors = dark) { Text(t("הזנת מפתח וחיבור", "Enter a key and connect"), fontWeight = FontWeight.Bold) }
                    // Only until there is a key.
                    TextButton(onClick = { openPage(context, Gemini.KEY_PAGE) }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                        Text(t("אין לך מפתח? קבלת מפתח מ-Google ↗", "No key yet? Get one from Google ↗"), fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
                    }
                }
            }
        }
    }
}

private fun openPage(context: Context, page: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page))) }
}

/** What Google does with what is sent, by the kind of the key. */
internal fun geminiUse(paid: Boolean): String =
    if (paid) t("ציינת שלמפתח יש חיוב. לפי התנאים, Google לא משתמשת אז במה שנשלח כדי לשפר את המוצרים שלה, וכל בקשה כרוכה בתשלום לפי המחירון שלה.",
        "You said the key has billing. By the terms, Google then does not use what is sent to improve its products, and each request costs money by its price list.")
    else t("בשימוש חינמי, Google משתמשת במה שנשלח כדי לשפר את המוצרים שלה, ואנשים עשויים לקרוא אותו. היא מבקשת לא לשלוח מידע אישי או רגיש, ולכן הפרטים האישיים, הדופק וההערה לא נשלחים אלא אם תסמן אותם.",
        "In free use, Google uses what is sent to improve its products, and people may read it. It asks not to send personal or sensitive information, so your personal details, heart rate and note are not sent unless you tick them.")

/** Enter, check, replace or delete the key. Nothing is saved before the key was checked and the terms were confirmed. */
@Composable
internal fun GeminiKeyDialog(saved: GeminiKey.Saved?, onChange: (GeminiKey.Saved?) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Not kept when the screen is made again: the key is not written anywhere before it is encrypted.
    var key by remember { mutableStateOf("") }
    var paid by remember { mutableStateOf(saved?.paid ?: false) }
    var agreed by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun open(page: String) = openPage(context, page)

    AlertDialog(
        onDismissRequest = { if (!checking) onClose() },
        title = { Text(t("חיבור ל-Gemini", "Connect to Gemini")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (saved != null) Text(t("✓ מפתח שמור בטלפון הזה. אפשר להחליף אותו או למחוק.", "✓ A key is saved on this phone. You can replace or delete it."), fontWeight = FontWeight.Bold)
                Text(t("1. ב-Google AI Studio נכנסים עם חשבון Google, יוצרים מפתח (Create API key) ומעתיקים אותו. יש מסלול חינמי.",
                    "1. In Google AI Studio, sign in with a Google account, make a key (Create API key) and copy it. There is a free plan."))
                OutlinedButton(onClick = { open(Gemini.KEY_PAGE) }, modifier = Modifier.fillMaxWidth()) { Text(t("קבלת מפתח מ-Google ↗", "Get a key from Google ↗")) }
                Text(t("2. מדביקים את המפתח כאן. הוא נשמר מוצפן בטלפון הזה בלבד, ולא נכלל בגיבוי.", "2. Paste the key here. It is kept encrypted, only on this phone, and is not in the backup."))
                OutlinedTextField(
                    key, { key = it.filterNot { c -> c.isWhitespace() }.take(200); problem = null }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !checking,
                    label = { Text(t("מפתח Gemini", "Gemini key")) }, isError = problem != null, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                )
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Tick(paid, t("בפרויקט של המפתח מופעל חיוב (אם לא ידוע לך, השאר ריק)", "The project of the key has billing (if you do not know, leave empty)")) { paid = it }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(t("מה חשוב לדעת", "Good to know"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        Text(geminiUse(paid), style = MaterialTheme.typography.bodySmall)
                        Text(t("באיחוד האירופי, בשווייץ ובבריטניה מותר להשתמש כאן רק במפתח של פרויקט עם חיוב.", "In the EEA, Switzerland and the UK, only a key of a project with billing may be used here."), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { open(Gemini.TERMS_PAGE) }) { Text(t("התנאים של Google", "The terms of Google")) }
                    }
                }
                Tick(agreed, t("אני בן 18 ומעלה, וקראתי את מה שחשוב לדעת", "I am 18 or older, and I read what is good to know")) { agreed = it }
                if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = agreed && key.isNotEmpty() && !checking, onClick = {
                checking = true
                problem = null
                scope.launch {
                    val found = Gemini.check(key)
                    val new = GeminiKey.Saved(key, paid)
                    val stored = found == null && withContext(Dispatchers.IO) { GeminiKey.save(context, new) }
                    checking = false
                    when {
                        stored -> { onChange(new); onClose() }
                        found != null -> problem = found.text
                        else -> problem = t("הטלפון לא הצליח להצפין את המפתח, ולכן הוא לא נשמר.", "The phone could not encrypt the key, so it was not saved.")
                    }
                }
            }) { Text(t("בדיקה ושמירה", "Check and save")) }
        },
        dismissButton = {
            Row {
                if (saved != null) TextButton(enabled = !checking, onClick = { GeminiKey.clear(context); onChange(null); onClose() }) { Text(t("מחיקת המפתח", "Delete the key"), color = MaterialTheme.colorScheme.error) }
                TextButton(enabled = !checking, onClick = onClose) { Text(t("ביטול", "Cancel")) }
            }
        }
    )
}

/** A checkbox with its text; a tap on the text works too. */
@Composable
internal fun Tick(on: Boolean, text: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = on, onCheckedChange = null, enabled = enabled)
        Text(text, Modifier.padding(start = 10.dp))
    }
}
