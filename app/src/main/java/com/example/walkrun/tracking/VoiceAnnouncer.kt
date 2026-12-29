package com.example.walkrun.tracking

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.walkrun.util.HebrewSpeech
import com.example.walkrun.util.Lang
import java.util.Locale
import java.util.UUID

/** How fast the announcements are read, relative to the speed set on the phone. */
enum class VoiceSpeed(val factor: Float) { SLOW(0.85f), NORMAL(1f), FAST(1.15f) }

/** [name]: a voice of the phone's speech engine. Null = the one the phone uses for the language. */
data class VoiceChoice(val name: String? = null, val speed: VoiceSpeed = VoiceSpeed.NORMAL)

/**
 * Text-to-speech in the app language. If no Hebrew voice is installed, the device default language is used.
 * Hebrew sentences go through [HebrewSpeech] first, so numbers are read as words.
 * While it speaks, music from other apps is turned down (audio focus "may duck"), and turned up again
 * when the last queued sentence ends.
 */
class VoiceAnnouncer(context: Context, private val onReady: () -> Unit = {}) : TextToSpeech.OnInitListener {
    private val app = context.applicationContext
    // Before the engine: without any speech engine on the phone, onInit is called inside its constructor.
    private val main = Handler(Looper.getMainLooper())
    private val tts = TextToSpeech(app, this)
    private val audio = app.getSystemService(AudioManager::class.java)
    private var ready = false
    private val pending = mutableListOf<String>()

    /** Turn the music down while speaking. Set from the settings at the start of each workout. */
    var duckMusic = true

    /** The voice and the speed from the settings. */
    var choice = VoiceChoice()
        set(value) {
            field = value
            if (ready) applyChoice()
        }

    /** False = the phone has no voice for the app language (known when the engine is ready). */
    var hasLanguage = false
        private set

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { }
        .build()
    private var hasFocus = false
    /** Sentences queued and not finished yet. Main thread only. */
    private var speaking = 0
    private val release = Runnable { if (speaking == 0) abandonFocus() }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            main.post(onReady)
            return
        }
        applyChoice()
        tts.setAudioAttributes(attributes)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finished()
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finished()
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finished()
        })
        ready = true
        pending.forEach { speak(it) }
        pending.clear()
        main.post(onReady)
    }

    private fun applyChoice() {
        val result = tts.setLanguage(Lang.locale)
        hasLanguage = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
        if (!hasLanguage) tts.language = Locale.getDefault()
        // A voice that was removed from the phone: the default voice of the language stays.
        if (choice.name != null) voices().firstOrNull { it.name == choice.name }?.let { tts.voice = it }
        // setSpeechRate replaces the phone's own speed, so the choice is relative to it.
        val phoneRate = Settings.Secure.getInt(app.contentResolver, Settings.Secure.TTS_DEFAULT_RATE, 100) / 100f
        tts.setSpeechRate(phoneRate * choice.speed.factor)
    }

    /**
     * The voices of the app language that are installed on the phone. Voices that need internet are left out:
     * there is not always a connection during a workout.
     */
    fun voices(): List<Voice> = runCatching {
        tts.voices.orEmpty().filter {
            it.locale.language == Lang.locale.language &&
                (it.locale.country.isEmpty() || it.locale.country == Lang.locale.country) &&
                !it.isNetworkConnectionRequired &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }.sortedBy { it.name }
    }.getOrDefault(emptyList())

    /** Stops what is being said, and says [text] now. */
    fun preview(text: String) {
        if (ready) tts.stop() else pending.clear()
        speak(text)
    }

    fun speak(text: String) {
        if (!ready) {
            pending.add(text)
            return
        }
        main.removeCallbacks(release)
        if (duckMusic && !hasFocus) {
            hasFocus = audio.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        speaking++
        tts.speak(if (Lang.isHebrew) HebrewSpeech.prepare(text) else text, TextToSpeech.QUEUE_ADD, null, UUID.randomUUID().toString())
    }

    /** Called on a TTS thread. A short delay keeps the music down between two close sentences. */
    private fun finished() {
        main.post {
            speaking = (speaking - 1).coerceAtLeast(0)
            if (speaking == 0) main.postDelayed(release, 400)
        }
    }

    private fun abandonFocus() {
        if (hasFocus) audio.abandonAudioFocusRequest(focusRequest)
        hasFocus = false
    }

    fun shutdown() {
        main.removeCallbacks(release)
        abandonFocus()
        tts.stop()
        tts.shutdown()
    }
}
