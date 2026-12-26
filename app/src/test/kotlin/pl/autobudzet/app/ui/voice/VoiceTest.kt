package pl.autobudzet.app.ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTest {
    private var done = ""
    private val voice = Voice({ versions -> versions.maxBy { it.count(Char::isDigit) } }, "", { emptyList() }, { done = it }).apply { started() }

    @Test fun `zdania dokładają się, a niepewny początek jest zastępowany`() {
        assertFalse(voice.hear(Heard.Part("przebieg")))
        assertFalse(voice.hear(Heard.Part("przebieg 84")))
        assertEquals("przebieg 84", voice.text)
        assertTrue("po zdaniu słucha dalej", voice.hear(Heard.Sentence(listOf("przebieg", "przebieg 84320"))))
        voice.hear(Heard.Part("czterdzieści"))
        assertEquals("przebieg 84320 czterdzieści", voice.text)
        voice.hear(Heard.Sentence(listOf("40 litrów")))
        assertEquals("przebieg 84320 40 litrów", voice.text)
    }

    @Test fun `cisza zatrzymuje, ale nie gubi tego, co było widać`() {
        voice.hear(Heard.Part("40 litrów"))
        assertFalse(voice.hear(Heard.Silence))
        assertEquals(false to "40 litrów", voice.listening to voice.text)
        assertFalse("spóźnione zdanie nie włącza mikrofonu i niczego nie powtarza", voice.hear(Heard.Sentence(listOf("40 litrów"))))
        assertEquals("40 litrów", voice.text)
        voice.started()
        voice.hear(Heard.Sentence(listOf("za 200 zł")))
        assertEquals("40 litrów za 200 zł", voice.text)
    }

    @Test fun `„Słucham” pokazuje się dopiero, gdy mikrofon już słyszy`() {
        assertFalse(voice.ready)
        voice.hear(Heard.Ready)
        assertTrue(voice.ready)
        voice.hear(Heard.Sentence(listOf("40 litrów")))
        assertEquals("po zdaniu mikrofon włącza się od nowa", true to false, voice.listening to voice.ready)
    }

    @Test fun `problem widać, dopóki ktoś nie spróbuje jeszcze raz`() {
        voice.hear(Heard.Problem("Nie ma internetu"))
        assertEquals("Nie ma internetu" to false, voice.problem to voice.listening)
        voice.started()
        assertEquals(null to true, voice.problem to voice.listening)
    }
}
