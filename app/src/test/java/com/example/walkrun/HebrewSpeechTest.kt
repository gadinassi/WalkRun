package com.example.walkrun

import com.example.walkrun.util.HebrewSpeech
import org.junit.Assert.assertEquals
import org.junit.Test

class HebrewSpeechTest {
    private fun says(expected: String, text: String) = assertEquals(expected, HebrewSpeech.prepare(text))

    @Test
    fun numbersGetTheGenderOfWhatTheyCount() {
        says("חמש דקות", "5 דקות")
        says("חמישה סבבים", "5 סבבים")
        says("חמישים מטר", "50 מטר")
        says("שלוש עשרה שניות", "13 שניות")
        says("שלושה עשר קילומטר", "13 קילומטר")
    }

    @Test
    fun oneAndTwo() {
        says("דקה אחת", "1 דקות")
        says("שתי דקות", "2 דקות")
        says("קילומטר אחד", "1 קילומטר")
        says("שני קילומטר", "2.0 קילומטר")
        says("שעה אחת ושתי דקות", "1 שעות ו-2 דקות")
    }

    @Test
    fun aPrefixIsJoinedToTheWord() {
        says("קילומטר שלוש בשמונה דקות ועשרים שניות.", "קילומטר 3 ב-8 דקות ו-20 שניות.")
        says("האימון קצר מחמש מאות מטר ולא נשמר.", "האימון קצר מ-500 מטר ולא נשמר.")
        says("בשנייה אחת", "ב-1 שניות")
    }

    @Test
    fun kilometers() {
        says("חמש נקודה שתיים קילומטר", "5.2 קילומטר")
        says("חמישה וחצי קילומטר", "5.5 קילומטר")
        says("קילומטר וחצי", "1.5 קילומטר")
        says("חצי קילומטר", "0.5 קילומטר")
        says("שבע מאות מטר", "0.7 קילומטר")
        says("עשרה קילומטר", "10.0 קילומטר")
        says("שלוש נקודה תשע מתוך חמש נקודה תשע קילומטר.", "3.90 מתוך 5.90 קילומטר.")
    }

    @Test
    fun largeNumbers() {
        says("דופק מאה ארבעים ושתיים, אזור שלוש", "דופק 142, אזור 3")
        says("מאה ועשרים מטר", "120 מטר")
        says("מאה ושתים עשרה שניות", "112 שניות")
        says("אלף מאתיים וחמישים מטר", "1250 מטר")
        says("12000 צעדים", "12000 צעדים")
    }

    @Test
    fun signsBecomeMoreAndLess() {
        says("זמן המסלול: שלושים וחמש שניות פחות.", "זמן המסלול: -35 שניות.")
        says("קלוריות: שתים עשרה יותר.", "קלוריות: +12.")
        says("מרחק: ארבע מאות ועשרים מטר יותר.", "מרחק: +0.42 קילומטר.")
        says("קלוריות: בלי שינוי.", "קלוריות: -0.")
    }

    @Test
    fun namesAndTimesStay() {
        says("28/12 12:30 ABC-12 v1.2.3 A5", "28/12 12:30 ABC-12 v1.2.3 A5")
        says("האימון התחיל.", "האימון התחיל.")
    }

    @Test
    fun remainingVerbInSingular() {
        says("נשאר קילומטר אחד.", "נשארו 1.0 קילומטר.")
        says("נשאר חצי קילומטר.", "נשארו 0.5 קילומטר.")
        says("נשארו מאתיים מטר.", "נשארו 200 מטר.")
    }

    @Test
    fun shortNames() {
        says("חמישה קילומטר", "5 ק\"מ")
        says("עשרים מטר", "20 מ'")
    }
}
