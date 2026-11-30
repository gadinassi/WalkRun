package com.example.walkrun.util

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * The app language: Hebrew or English. By default it follows the phone (Hebrew phones get Hebrew,
 * all others English); Settings can force one. Kept in plain shared preferences so it is known
 * synchronously at start-up, before any text is shown or spoken.
 *
 * [choice] is Compose state: changing it redraws every screen that called [t].
 */
object Lang {
    const val AUTO = "auto"
    const val HE = "he"
    const val EN = "en"
    private const val PREFS = "lang"
    private const val KEY = "app_language"

    var choice by mutableStateOf(AUTO)
        private set

    fun init(context: Context) {
        choice = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, AUTO) ?: AUTO
    }

    fun set(context: Context, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, value).apply()
        choice = value
    }

    /** For tests and previews. */
    fun force(value: String) { choice = value }

    val isHebrew: Boolean
        get() = when (choice) {
            HE -> true
            EN -> false
            else -> Locale.getDefault().language in setOf("he", "iw")
        }

    /** The locale for speech and dates. */
    val locale: Locale get() = if (isHebrew) Locale.forLanguageTag("he-IL") else Locale.US
}

/** The text in the app language. Call it where the text is used (not in a constant), so a switch takes effect. */
fun t(he: String, en: String): String = if (Lang.isHebrew) he else en
