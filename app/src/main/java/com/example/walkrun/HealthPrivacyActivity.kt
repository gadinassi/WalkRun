package com.example.walkrun

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
                            Modifier.safeDrawingPadding().padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(t("Walk&Run ו-Health Connect", "Walk&Run and Health Connect"), style = MaterialTheme.typography.headlineSmall)
                            Text(
                                t(
                                "Walk&Run כותבת ל-Health Connect רק את האימונים שהיא מקליטה: " +
                                    "סוג האימון (הליכה או ריצה), זמן, מרחק, צעדים וקלוריות. " +
                                    "אם תאשר, היא גם קוראת את הדופק שנמדד בשעון (למשל Garmin) בזמן האימון, " +
                                    "ומציגה אותו בסיכום האימון, ואת המשקל האחרון ממשקל חכם או מאפליקציית בריאות, לחישוב הקלוריות. " +
                                    "האפליקציה לא קוראת נתוני בריאות אחרים ולא שולחת אותם לשום מקום. " +
                                    "למזג האוויר נשלח לשירות MET Norway רק מיקום מעוגל (כקילומטר), בלי נתוני בריאות. " +
                                    "בכניסה לאפליקציה מוצגת פרסומת של Google AdMob. Google לא מקבלת שום נתון בריאות או אימון.",
                                "Walk&Run writes to Health Connect only the workouts it records: " +
                                    "workout type (walk or run), time, distance, steps and calories. " +
                                    "If you allow it, it also reads the heart rate measured by your watch (for example Garmin) during the workout " +
                                    "and shows it in the workout summary, and your latest weight from a smart scale or health app, to calculate calories. " +
                                    "The app does not read any other health data and does not send it anywhere. " +
                                    "For the weather, only a rounded location (about 1 km) is sent to MET Norway, with no health data. " +
                                    "A Google AdMob ad is shown when the app opens. Google receives no health or workout data."
                                )
                            )
                            Text(t("אפשר לבטל את ההרשאה בכל רגע בהגדרות Health Connect.", "You can revoke the permission at any time in the Health Connect settings."))
                            Button(onClick = { finish() }) { Text(t("סגירה", "Close")) }
                        }
                    }
                }
            }
        }
    }
}
