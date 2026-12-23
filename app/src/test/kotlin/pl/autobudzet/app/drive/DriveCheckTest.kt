package pl.autobudzet.app.drive

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.Instant

class DriveCheckTest {
    private val drive = FakeDrive()
    private lateinit var api: DriveApi

    @Before fun start() {
        drive.server.start()
        api = DriveApi(OkHttpClient(), drive.server.url("/"))
    }

    @After fun stop() = drive.server.close()

    private fun check(auth: AuthResult) = runBlocking { checkDrive({ auth }, api) }

    @Test fun `działa, gdy Dysk odpowiada na zapytanie, a nie tylko daje token`() {
        drive.addFile("próba", "DZIENNA", Instant.EPOCH)
        assertEquals("OK, plików na Dysku: 1", check(AuthResult.Token("token")))
    }

    @Test fun `mówi, że trzeba się zalogować`() =
        assertEquals("BŁĄD: trzeba połączyć się ponownie", check(AuthResult.NeedsConsent(null)))

    @Test fun `podaje powód odmowy Google`() =
        assertEquals("BŁĄD: kod 10", check(AuthResult.Failed("kod 10")))

    @Test fun `podaje błąd Dysku`() =
        assertEquals("BŁĄD: Dysk odpowiedział błędem 401", check(AuthResult.Token("inny-token")))
}
