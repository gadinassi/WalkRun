package com.example.walkrun.ui

import android.content.Context
import android.content.Intent

/** "Tell a friend": a short text with the Google Play link, through the system share sheet. */
object ShareApp {
    /** The Play listing. The id is the release id, also when this is a debug build. */
    const val PLAY_URL = "https://play.google.com/store/apps/details?id=com.gadinassi.walkrun"

    fun text(): String =
        "אני עוקב אחרי ההליכות והריצות שלי עם WalkRun: מסלול, קצב, דופק, אינטרוולים ושיאים אישיים. " +
            "שווה לנסות 🏃\n$PLAY_URL"

    fun share(context: Context) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "WalkRun – אפליקציה להליכה וריצה")
            putExtra(Intent.EXTRA_TEXT, text())
        }
        context.startActivity(Intent.createChooser(send, "שיתוף WalkRun").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
