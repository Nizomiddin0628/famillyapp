package uz.famillyapp.child

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * The phone's own voice and ears for Soʻz yodlash: Android's text-to-speech says a word, and its
 * speech recognition hears the child say one. Both are free and built in; a phone may lack a
 * language (often Uzbek), and then the screen asks the word another way (see Words.way).
 *
 * Make it in onCreate and call [close] in onDestroy. Everything runs on the main thread.
 */
class Voice(private val context: Context, private val onReady: () -> Unit) {

    private var speaker: TextToSpeech? = null
    private var ready = false
    private var ears: SpeechRecognizer? = null

    init {
        speaker = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            onReady()
        }
    }

    private fun locale(lang: String): Locale = Locale.forLanguageTag(Words.voiceTag(lang))

    /** Whether the phone can say words of this language. */
    fun canSay(lang: String): Boolean {
        val tts = speaker ?: return false
        if (!ready) return false
        return try {
            tts.isLanguageAvailable(locale(lang)) >= TextToSpeech.LANG_AVAILABLE
        } catch (e: Exception) {
            false
        }
    }

    /** Says [text] slowly enough for a child. Returns false when the phone cannot say it. */
    fun say(text: String, lang: String): Boolean {
        val tts = speaker ?: return false
        if (!canSay(lang)) return false
        return try {
            tts.language = locale(lang)
            tts.setSpeechRate(0.85f)
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "word") == TextToSpeech.SUCCESS
        } catch (e: Exception) {
            false
        }
    }

    /** Whether the phone can hear speech at all (a recognition app is there). */
    fun canHear(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * Listens once. [onHeard] gets the phone's guesses (best first); [onMissed] is called when it
     * heard nothing it could read, or could not listen. Needs the microphone permission.
     */
    fun listen(lang: String, onStart: () -> Unit, onHeard: (List<String>) -> Unit, onMissed: () -> Unit) {
        stopListening()
        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(context)
        } catch (e: Exception) {
            onMissed()
            return
        }
        ears = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = onStart()
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) {
                stopListening()
                onMissed()
            }

            override fun onResults(results: Bundle?) {
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                stopListening()
                if (heard.isEmpty()) onMissed() else onHeard(heard)
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Words.voiceTag(lang))
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        try {
            recognizer.startListening(intent)
        } catch (e: Exception) {
            stopListening()
            onMissed()
        }
    }

    fun stopListening() {
        ears?.let {
            try {
                it.cancel()
                it.destroy()
            } catch (e: Exception) {
                // already gone
            }
        }
        ears = null
    }

    fun close() {
        stopListening()
        speaker?.stop()
        speaker?.shutdown()
        speaker = null
        ready = false
    }
}
