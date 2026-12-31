package com.example.walkrun

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.walkrun.ui.WalkRunTheme
import com.example.walkrun.util.t

/**
 * Required by Health Connect: explains what the app does with health data.
 * Opened from the Health Connect permission screen.
 */
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WalkRunTheme {
                CompositionLocalProvider(LocalLayoutDirection provides if (com.example.walkrun.util.Lang.isHebrew) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(
                            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(t("AI Walking ו-Health Connect", "AI Walking and Health Connect"), style = MaterialTheme.typography.headlineSmall)
                            Text(
                                t(
                                "AI Walking כותבת ל-Health Connect רק את האימונים שהיא מקליטה: " +
                                    "סוג האימון (הליכה או ריצה), זמן, מרחק, צעדים וקלוריות. " +
                                    "אם תאשר, היא גם קוראת את הדופק שנמדד בשעון (למשל Garmin) בזמן האימון, " +
                                    "ומציגה אותו בסיכום האימון, את השקילות מהשנה האחרונה ממשקל חכם או מאפליקציית בריאות, למעקב המשקל, ל-BMI, לקלוריות ולגיל הכושר, " +
                                    "ואת מספר הצעדים של היום. האפליקציה לא קוראת נתוני בריאות אחרים.\n\n" +
                                    "נתוני הבריאות נשארים בטלפון. הם יוצאים ממנו רק אם אתה בוחר בכך: גיבוי ל-Google Drive שלך, " +
                                    "או דוח, קובץ או בקשה ל-AI שאתה שולח בעצמך. " +
                                    "אם חיברת מפתח של Gemini, הבקשה נשלחת ישירות ל-Google כשאתה לוחץ על שליחה. במפתח חינמי Google עשויה להשתמש בה לשיפור מוצריה, " +
                                    "ולכן משקל, גיל ודופק לא נשלחים אלא אם סימנת אותם.\n\n" +
                                    "מיקום: לשירות מזג האוויר MET Norway נשלח רק מיקום מעוגל (כקילומטר), באימון ולתחזית של התוכנית מה-AI. " +
                                    "בתכנון מסלול לפי רחובות, וכשסוטים ממסלול כזה בזמן אימון, המיקום המדויק והיעד נשלחים לשרת המסלולים " +
                                    "של OpenStreetMap בגרמניה (FOSSGIS), בלי שם ובלי נתוני בריאות.\n\n" +
                                    "בכניסה לאפליקציה מוצגת פרסומת של Google AdMob. מערכת הפרסום לא מקבלת מהאפליקציה שום נתון בריאות או אימון.",
                                "AI Walking writes to Health Connect only the workouts it records: " +
                                    "workout type (walk or run), time, distance, steps and calories. " +
                                    "If you allow it, it also reads the heart rate measured by your watch (for example Garmin) during the workout " +
                                    "and shows it in the workout summary, the weighings of the last year from a smart scale or health app, for the weight log, the BMI, the calories and the fitness age, " +
                                    "and today's step count. The app does not read any other health data.\n\n" +
                                    "Health data stays on the phone. It leaves the phone only if you choose to: a backup to your own Google Drive, " +
                                    "or a report, a file or an AI request that you send yourself. " +
                                    "If you connected a Gemini key, the request goes directly to Google when you tap Send. With a free key Google may use it to improve its products, " +
                                    "so weight, age and heart rate are not sent unless you tick them.\n\n" +
                                    "Location: the MET Norway weather service receives only a rounded location (about 1 km), in a workout and for the forecast of the AI plan. " +
                                    "When you plan a route along streets, and when you leave such a route during a workout, the precise location and the destination are sent " +
                                    "to the OpenStreetMap routing server in Germany (FOSSGIS), with no name and no health data.\n\n" +
                                    "A Google AdMob ad is shown when the app opens. The ad system receives no health or workout data from the app."
                                )
                            )
                            Text(t("אפשר לבטל את ההרשאה בכל רגע בהגדרות Health Connect.", "You can revoke the permission at any time in the Health Connect settings."))
                            OutlinedButton(onClick = {
                                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://gadinassi.github.io/privacy.html"))) }
                            }) { Text(t("מדיניות הפרטיות המלאה", "Full privacy policy")) }
                            Button(onClick = { finish() }) { Text(t("סגירה", "Close")) }
                        }
                    }
                }
            }
        }
    }
}
