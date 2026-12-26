package pl.autobudzet.app.ui.voice

import android.content.Context

/** Rozpoznawanie mowy, które słyszy to, co poda test. */
class FakeSpeech(var available: Boolean = true) : Speech {
    private var report: ((Heard) -> Unit)? = null

    /** Czy mikrofon czeka teraz na zdanie. */
    var on = false
        private set
    var opened = 0
        private set

    override fun open(context: Context, onHeard: (Heard) -> Unit): Microphone? {
        if (!available) return null
        opened++
        report = onHeard
        return object : Microphone {
            override fun listen() { on = true; report!!(Heard.Ready) }
            override fun stop() { on = false }
            override fun close() { on = false; report = null }
        }
    }

    /** Całe zdanie; po nim mikrofon milknie, dopóki ktoś go znowu nie włączy. */
    fun say(vararg versions: String) = hear(Heard.Sentence(versions.toList()))
    fun part(text: String) = report!!(Heard.Part(text))
    fun silence() = hear(Heard.Silence)
    fun problem(text: String) = hear(Heard.Problem(text))
    fun level(value: Float) = report!!(Heard.Level(value))

    private fun hear(heard: Heard) {
        check(on) { "nikt nie słucha" }
        on = false
        report!!(heard)
    }
}
