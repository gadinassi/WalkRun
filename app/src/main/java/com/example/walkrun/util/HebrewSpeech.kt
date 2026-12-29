package com.example.walkrun.util

/**
 * Makes a Hebrew sentence sound right when it is read aloud. Pure Kotlin: covered by unit tests.
 *
 * Speech engines read digits in Hebrew badly: the wrong gender ("חמש מטר"), "1 דקות", "ו-30" with a pause or a
 * "minus", "+35". Here the numbers become words, with the gender of what they count.
 * Only the spoken text goes through this. The text on the screen keeps its digits.
 */
object HebrewSpeech {
    /** A counted word. [one]: the singular. */
    private class Unit(val feminine: Boolean, val one: String)

    private val UNITS = mapOf(
        "שעות" to Unit(true, "שעה"),
        "דקות" to Unit(true, "דקה"),
        "שניות" to Unit(true, "שנייה"),
        "מעלות" to Unit(true, "מעלה"),
        "קלוריות" to Unit(true, "קלוריה"),
        "פעימות" to Unit(true, "פעימה"),
        "קילומטר" to Unit(false, "קילומטר"),
        "מטר" to Unit(false, "מטר"),
        "סבבים" to Unit(false, "סבב"),
        "צעדים" to Unit(false, "צעד"),
        "ימים" to Unit(false, "יום"),
        "שבועות" to Unit(false, "שבוע"),
        "אימונים" to Unit(false, "אימון")
    )

    private val FEMININE = listOf(
        "אפס", "אחת", "שתיים", "שלוש", "ארבע", "חמש", "שש", "שבע", "שמונה", "תשע", "עשר",
        "אחת עשרה", "שתים עשרה", "שלוש עשרה", "ארבע עשרה", "חמש עשרה", "שש עשרה", "שבע עשרה", "שמונה עשרה", "תשע עשרה"
    )
    private val MASCULINE = listOf(
        "אפס", "אחד", "שניים", "שלושה", "ארבעה", "חמישה", "שישה", "שבעה", "שמונה", "תשעה", "עשרה",
        "אחד עשר", "שנים עשר", "שלושה עשר", "ארבעה עשר", "חמישה עשר", "שישה עשר", "שבעה עשר", "שמונה עשר", "תשעה עשר"
    )
    private val TENS = listOf("", "", "עשרים", "שלושים", "ארבעים", "חמישים", "שישים", "שבעים", "שמונים", "תשעים")
    private val HUNDREDS = listOf("", "מאה", "מאתיים", "שלוש מאות", "ארבע מאות", "חמש מאות", "שש מאות", "שבע מאות", "שמונה מאות", "תשע מאות")
    private val THOUSANDS = listOf("", "אלף", "אלפיים", "שלושת אלפים", "ארבעת אלפים", "חמשת אלפים", "ששת אלפים", "שבעת אלפים", "שמונת אלפים", "תשעת אלפים")
    /** Larger numbers stay digits (they are not said during a workout). */
    private const val MAX = 9_999

    /**
     * prefix ("ב-", "ו-"), sign, number, unit. A number inside another token (12:30, 28/12, ABC-12) is not matched.
     */
    private val NUMBER = Regex(
        "(?<![\\p{L}\\d.,:/+\\-])([ושהבלמכ]{1,2}-)?([+\\-])?(\\d+(?:\\.\\d+)?)(?![\\d\\p{L}]|[.,:/\\-]\\d)" +
            "(?: (${UNITS.keys.joinToString("|")})(?!\\p{L}))?"
    )

    fun prepare(text: String): String {
        val plain = text.replace("ק\"מ", "קילומטר").replace(Regex("(?<=\\d) מ'"), " מטר")
        return NUMBER.replace(plain) { m ->
            val prefix = m.groupValues[1].removeSuffix("-")
            val sign = m.groupValues[2]
            val spoken = spoken(m.groupValues[3], m.groupValues[4]) ?: return@replace m.value
            val value = m.groupValues[3].toDouble()
            prefix + when {
                sign.isEmpty() -> spoken
                value == 0.0 -> "בלי שינוי"
                else -> "$spoken ${if (sign == "+") "יותר" else "פחות"}"
            }
        }.replace(Regex("נשארו (?=קילומטר |חצי )"), "נשאר ")
    }

    /** Null = not converted. */
    private fun spoken(number: String, unitWord: String): String? {
        val value = number.toDouble()
        // One decimal is enough by ear.
        val tenths = Math.round(value * 10)
        if (unitWord == "קילומטר" && value > 0 && value < 0.95 && tenths != 5L) {
            return spoken((Math.round(value * 100) * 10).coerceAtLeast(10).toString(), "מטר")
        }
        val whole = (if ('.' in number) tenths / 10 else value.toLong()).toInt()
        val decimal = if ('.' in number) (tenths % 10).toInt() else 0
        if (value > MAX) return null
        val unit = UNITS[unitWord]
        if (decimal == 0) return if (unit == null) words(whole, feminine = true) else counted(whole, unitWord, unit)
        if (unit != null && decimal == 5) return when (whole) {
            0 -> "חצי ${unit.one}"
            1 -> "${unit.one} וחצי"
            else -> "${words(whole, unit.feminine)} וחצי $unitWord"
        }
        return "${words(whole, true)} נקודה ${words(decimal, true)}" + (if (unit == null) "" else " $unitWord")
    }

    private fun counted(n: Int, word: String, unit: Unit): String = when (n) {
        1 -> "${unit.one} ${if (unit.feminine) "אחת" else "אחד"}"
        2 -> "${if (unit.feminine) "שתי" else "שני"} $word"
        else -> "${words(n, unit.feminine)} $word"
    }

    /** 0..9999 in words. The last part gets "and": "מאה ארבעים ושתיים". */
    fun words(n: Int, feminine: Boolean): String {
        val small = if (feminine) FEMININE else MASCULINE
        if (n < 20) return small[n]
        val parts = mutableListOf<String>()
        if (n >= 1000) parts += THOUSANDS[n / 1000]
        if (n % 1000 >= 100) parts += HUNDREDS[n % 1000 / 100]
        val rest = n % 100
        if (rest in 1..19) parts += small[rest]
        else if (rest >= 20) {
            parts += TENS[rest / 10]
            if (rest % 10 > 0) parts += small[rest % 10]
        }
        return if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(" ") + " ו" + parts.last()
    }
}
