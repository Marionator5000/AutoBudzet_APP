package pl.autobudzet.app.ui.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Co dochodzi z mikrofonu. */
sealed interface Heard {
    /** Mikrofon jest już włączony; co padło wcześniej, przepada. */
    data object Ready : Heard

    /** Jeszcze niepewny początek zdania; następny go zastępuje. */
    data class Part(val text: String) : Heard

    /** Całe zdanie w kilku wersjach, od najpewniejszej. */
    data class Sentence(val versions: List<String>) : Heard

    /** Głośność od 0 do 1. */
    data class Level(val value: Float) : Heard
    data object Silence : Heard
    data class Problem(val text: String) : Heard
}

/** Włączony mikrofon. Po zdaniu, ciszy albo błędzie przestaje słuchać, dopóki ktoś znowu nie wywoła [listen]. */
interface Microphone {
    fun listen()
    fun stop()
    fun close()
}

/** Rozpoznawanie mowy. W testach zastępują je gotowe zdania. */
interface Speech {
    /** Null, gdy w telefonie nie ma rozpoznawania mowy. */
    fun open(context: Context, onHeard: (Heard) -> Unit): Microphone?
}

/** Usługa z telefonu, zwykle Google, ta sama co przy mikrofonie na klawiaturze. Aplikacja dostaje sam tekst i nie zapisuje nagrania. */
object PhoneSpeech : Speech {
    override fun open(context: Context, onHeard: (Heard) -> Unit): Microphone? {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return null
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        val main = Handler(Looper.getMainLooper())
        val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pl-PL")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            // Przy dystrybutorze odczytuje się liczby po kolei, z przerwami; nie każdy telefon tego słucha
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_MS)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_MS)
        var tries = 0
        var active = false
        // Zaraz po zdaniu usługa bywa jeszcze zajęta poprzednim słuchaniem, więc dostaje chwilę; po zejściu z ekranu mikrofon już się nie włącza
        fun again(): Boolean = (tries < 3).also { if (it && active) { tries++; main.postDelayed({ recognizer.startListening(request) }, 300) } }
        recognizer.setRecognitionListener(Listener(::again) { heard -> if (heard !is Heard.Level && heard !is Heard.Problem) tries = 0; onHeard(heard) })
        return object : Microphone {
            override fun listen() {
                active = true
                recognizer.startListening(request)
            }
            override fun stop() {
                active = false
                main.removeCallbacksAndMessages(null)
                recognizer.cancel()
            }
            override fun close() {
                active = false
                main.removeCallbacksAndMessages(null)
                recognizer.destroy()
            }
        }
    }

    private const val PAUSE_MS = 2500L

    private class Listener(private val again: () -> Boolean, private val onHeard: (Heard) -> Unit) : RecognitionListener {
        override fun onPartialResults(results: Bundle?) { texts(results).firstOrNull()?.let { onHeard(Heard.Part(it)) } }

        override fun onResults(results: Bundle?) = onHeard(texts(results).let { if (it.isEmpty()) Heard.Silence else Heard.Sentence(it) })

        private fun texts(results: Bundle?) = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }

        /** Zwykła mowa daje od około 0 do 10 decybeli. */
        override fun onRmsChanged(decibels: Float) = onHeard(Heard.Level((decibels / 10).coerceIn(0f, 1f)))

        override fun onError(error: Int) {
            if ((error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT) && again()) return
            onHeard(problem(error))
        }

        private fun problem(error: Int): Heard =
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Heard.Silence
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> Heard.Problem("Nie ma połączenia, a rozpoznawanie mowy potrzebuje internetu.")
                ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE -> Heard.Problem("Telefon nie ma teraz polskiego rozpoznawania mowy. Włącz internet i spróbuj jeszcze raz.")
                else -> Heard.Problem("Nie udało się włączyć rozpoznawania mowy. Spróbuj jeszcze raz.")
            }

        override fun onReadyForSpeech(params: Bundle?) = onHeard(Heard.Ready)
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    // Stałe z Androida 12, a aplikacja działa od 8
    private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
    private const val ERROR_LANGUAGE_UNAVAILABLE = 13
}
