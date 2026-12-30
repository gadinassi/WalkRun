package com.example.walkrun.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.walkrun.BuildConfig
import com.example.walkrun.HealthPrivacyActivity
import com.example.walkrun.WalkRunApp
import com.example.walkrun.ads.StartAd
import com.example.walkrun.util.Format
import com.example.walkrun.util.t

/** Settings → About: the app, its version, data sources and privacy. */
@Composable
fun AboutSection() {
    val context = LocalContext.current
    val icon = remember {
        runCatching { context.packageManager.getApplicationIcon(context.packageName).toBitmap(192, 192).asImageBitmap() }.getOrNull()
    }
    // Install / update dates of this copy of the app.
    val pkg = remember {
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            else @Suppress("DEPRECATION") context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(88.dp).clip(RoundedCornerShape(20.dp))) }
        Text(appName(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(t("לשעבר Walk&Run", "Formerly Walk&Run"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        Text(
            t("גרסה ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") +
                if (BuildConfig.DEBUG) t(" · גרסת פיתוח", " · Debug build") else "",
            style = MaterialTheme.typography.titleMedium
        )
        pkg?.let {
            Text(
                t("עודכן ${Format.date(it.lastUpdateTime)}", "Updated ${Format.date(it.lastUpdateTime)}"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
        Text(
            t("מעקב אחר הליכה וריצה: מסלול, קצב, דופק, אינטרוולים, יעדים ושיאים. הנתונים נשמרים במכשיר שלך.", "Track your walks and runs: route, pace, heart rate, intervals, goals and records. Your data stays on your device."),
            textAlign = TextAlign.Center
        )
    }

    UpdateCheckButton(context.applicationContext as WalkRunApp)

    Text(
        t("© 2026 גדי נשיא (Gadi Nassi). כל הזכויות שמורות.", "© 2026 Gadi Nassi. All rights reserved."),
        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
    )

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(t("מקורות", "Sources"), fontWeight = FontWeight.Bold)
            Text(t("מפות: © תורמי OpenStreetMap", "Maps: © OpenStreetMap contributors"), style = MaterialTheme.typography.bodySmall)
            Text(t("מסלולים לפי רחובות: שרת OSRM של FOSSGIS, איגוד OpenStreetMap בגרמניה", "Routes along streets: the OSRM server of FOSSGIS, the OpenStreetMap association in Germany"), style = MaterialTheme.typography.bodySmall)
            Text(t("מזג אוויר: MET Norway – המכון המטאורולוגי הנורבגי (CC BY 4.0)", "Weather: MET Norway – Norwegian Meteorological Institute (CC BY 4.0)"), style = MaterialTheme.typography.bodySmall)
            Text(t("נתוני בריאות: Health Connect, באישורך בלבד", "Health data: Health Connect, only with your permission"), style = MaterialTheme.typography.bodySmall)
            Text(t("פרסומות: Google AdMob, פעם אחת בכניסה לאפליקציה, החל מ-${StartAd.FREE_DAYS} יום אחרי ההתקנה", "Ads: Google AdMob, once when the app opens, starting ${StartAd.FREE_DAYS} days after installation"), style = MaterialTheme.typography.bodySmall)
        }
    }

    androidx.compose.material3.Button(onClick = { ShareApp.share(context) }, modifier = Modifier.fillMaxWidth()) {
        Text(t("שיתוף האפליקציה עם חברים", "Share the app with friends"))
    }

    OutlinedButton(
        onClick = { context.startActivity(Intent(context, HealthPrivacyActivity::class.java)) },
        modifier = Modifier.fillMaxWidth()
    ) { Text(t("פרטיות ונתוני בריאות", "Privacy and health data")) }

    // Only where a consent form was shown (EU, UK...): change the ad consent.
    if (StartAd.privacyOptionsRequired(context)) {
        OutlinedButton(
            onClick = { (context as? Activity)?.let { StartAd.showPrivacyOptions(it) } },
            modifier = Modifier.fillMaxWidth()
        ) { Text(t("הגדרות פרטיות לפרסומות", "Ad privacy settings")) }
    }
}
