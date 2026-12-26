package pl.autobudzet.app.ui.voice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Jeden wiersz tego, co zostało zrozumiane; puste [value], gdy jeszcze o tym nie było mowy. */
data class VoiceRow(val label: String, val value: String?, val unit: String = "", val note: String? = null)

/**
 * Jedno mówienie, od otwarcia do „Gotowe”. Niczego nie zapisuje: formularz dostaje dopiero cały [text].
 * [best] wybiera z kilku wersji całej wypowiedzi tę, z której najwięcej wynika.
 */
class Voice(private val best: (List<String>) -> String, val hint: String, val rows: (String) -> List<VoiceRow>, val onDone: (String) -> Unit) {
    private var said by mutableStateOf("")
    private var part by mutableStateOf("")
    val text: String get() = "$said $part".trim()

    var level by mutableFloatStateOf(0f)
        private set
    var listening by mutableStateOf(false)
        private set
    /** Czy mikrofon już słyszy: od włączenia i po każdym zdaniu mija chwila. */
    var ready by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    fun started() {
        listening = true
        ready = false
        problem = null
    }

    fun paused() {
        // Czego telefon nie zdążył potwierdzić, zostaje tak, jak było widać
        said = text
        part = ""
        listening = false
        ready = false
        level = 0f
    }

    /** Czy słuchać dalej: po całym zdaniu tak, a po ciszy i błędzie dopiero, gdy ktoś dotknie mikrofonu. */
    fun hear(heard: Heard): Boolean {
        // Spóźnione zdanie jest już w tekście, a po zejściu z ekranu nie wolno słuchać dalej
        if (!listening) return false
        when (heard) {
            Heard.Ready -> ready = true
            is Heard.Part -> { ready = true; part = heard.text }
            is Heard.Level -> level = heard.value
            is Heard.Sentence -> {
                val before = said
                said = best(heard.versions.map { "$before $it".trim() })
                part = ""
                ready = false
                level = 0f
                return true
            }
            Heard.Silence -> paused()
            is Heard.Problem -> { paused(); problem = heard.text }
        }
        return false
    }
}
