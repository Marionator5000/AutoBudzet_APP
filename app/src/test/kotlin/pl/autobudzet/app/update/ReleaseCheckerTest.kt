package pl.autobudzet.app.update

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant

class ReleaseCheckerTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var checker: ReleaseChecker

    @Before fun start() {
        server.start()
        checker = ReleaseChecker(OkHttpClient(), server.url("/"))
    }

    @After fun stop() = server.close()

    private fun respond(tag: String, asset: String = "AutoBudzet-0.010.apk", digest: String? = "\"sha256:abc\"") = server.enqueue(
        MockResponse(
            body = """{"tag_name":"$tag","body":"- nowość","assets":[
                {"name":"$asset","browser_download_url":"${server.url("/plik.apk")}","digest":$digest,"size":3}]}""",
        ),
    )

    private fun check(code: Int) = runBlocking { checker.check(code) }

    @Test fun `znajduje nowszą wersję`() {
        respond("v0.010")
        assertEquals(CheckResult.Newer(Release(10, "- nowość", server.url("/plik.apk").toString(), "abc")), check(9))
        assertEquals("/repos/Marionator5000/AutoBudzet_APP/releases/latest", server.takeRequest().url.encodedPath)
    }

    @Test fun `ta sama i starsza to nie nowość`() {
        respond("v0.010")
        assertEquals(CheckResult.UpToDate, check(10))
        respond("v0.010")
        assertEquals(CheckResult.UpToDate, check(11))
    }

    @Test fun `wydanie bez pliku APK lub sumy kontrolnej nie nadaje się do instalacji`() {
        respond("v0.010", asset = "opis.txt")
        assertEquals(CheckResult.Failed, check(9))
        respond("v0.010", digest = null)
        assertEquals(CheckResult.Failed, check(9))
        respond("wersja-dziwna")
        assertEquals(CheckResult.Failed, check(9))
    }

    @Test fun `błąd GitHuba, brak internetu i śmieci to nieudane sprawdzenie, a nie awaria`() {
        server.enqueue(MockResponse(code = 403))
        assertEquals(CheckResult.Failed, check(9))
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.ShutdownConnection).build())
        assertEquals(CheckResult.Failed, check(9))
        server.enqueue(MockResponse(body = "<html>"))
        assertEquals(CheckResult.Failed, check(9))
    }

    @Test fun `pobiera plik o zgodnej sumie`() = runBlocking {
        server.enqueue(MockResponse(body = "apk"))
        val file = checker.download(release("apk".encodeUtf8().sha256().hex()), folder.root)
        assertEquals("apk", file!!.readText())
    }

    @Test fun `plik o innej sumie jest odrzucany i kasowany`() = runBlocking {
        server.enqueue(MockResponse(body = "podmieniony"))
        assertNull(checker.download(release("apk".encodeUtf8().sha256().hex()), folder.root))
        assertEquals(emptyList<String>(), folder.root.list()!!.toList())
    }

    @Test fun `przerwane pobieranie nie zostawia pliku`() = runBlocking {
        server.enqueue(MockResponse.Builder().body("apk".repeat(5000)).onResponseBody(SocketEffect.ShutdownConnection).build())
        assertNull(checker.download(release("abc"), folder.root))
        assertEquals(emptyList<String>(), folder.root.list()!!.toList())
    }

    @Test fun `sprawdza najwyżej raz na godzinę`() {
        val now = Instant.parse("2026-12-23T08:00:00Z")
        assertTrue(isUpdateCheckDue(null, now))
        assertFalse(isUpdateCheckDue(now.minusSeconds(59 * 60), now))
        assertTrue(isUpdateCheckDue(now.minusSeconds(3600), now))
        // zegar cofnięty: ostatnie sprawdzenie „w przyszłości” nie może zablokować aktualizacji na zawsze
        assertTrue(isUpdateCheckDue(now.plusSeconds(3600), now))
    }

    private fun release(sha256: String) = Release(10, "", server.url("/plik.apk").toString(), sha256)
}
