package com.example.walkrun.ui

import android.content.Context
import android.content.Intent
import com.example.walkrun.util.t

/** "Tell a friend": a short text with the Google Play link, through the system share sheet. */
object ShareApp {
    /** The Play listing. The id is the release id, also when this is a debug build. */
    const val PLAY_URL = "https://play.google.com/store/apps/details?id=com.gadinassi.walkrun"

    fun text(): String = t(
        "אני עוקב אחרי ההליכות והריצות שלי עם AI Walking: מסלול, קצב, דופק, אינטרוולים ושיאים אישיים. " +
            "שווה לנסות 🏃\n$PLAY_URL",
        "I track my walks and runs with AI Walking: route, pace, heart rate, intervals and personal records. " +
            "Worth a try 🏃\n$PLAY_URL"
    )

    fun share(context: Context) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, t("AI Walking – אפליקציה להליכה וריצה", "AI Walking – a walking and running app"))
            putExtra(Intent.EXTRA_TEXT, text())
        }
        context.startActivity(com.example.walkrun.report.AiCoach.chooser(context, send, t("שיתוף AI Walking", "Share AI Walking")))
    }
}
