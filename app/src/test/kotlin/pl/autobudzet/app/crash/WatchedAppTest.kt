package pl.autobudzet.app.crash

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.autobudzet.app.AutoBudzetApp

/** Prawdziwe podpięcie w aplikacji, które w testach ekranów jest wyłączone. */
class WatchedApp : AutoBudzetApp() {
    var scheduled = 0
    lateinit var before: Thread.UncaughtExceptionHandler

    override fun watchCrashes() {
        before = Thread.getDefaultUncaughtExceptionHandler() ?: Thread.UncaughtExceptionHandler { _, _ -> }
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> passed++ }
        super.watchCrashes()
    }

    override fun scheduleWork() {
        scheduled++
    }

    var passed = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(application = WatchedApp::class)
class WatchedAppTest {
    private val app = ApplicationProvider.getApplicationContext<WatchedApp>()

    @After fun restore() = Thread.setDefaultUncaughtExceptionHandler(app.before)

    private fun fail(message: String) {
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException(message))
        Thread.sleep(5)
    }

    @Test fun `aplikacja zapisuje każdy błąd, a po dwóch na starcie nie umawia prac`() {
        assertEquals("zwykły start", 1, app.scheduled)
        fail("Pierwszy")
        fail("Drugi")
        assertEquals("system też je dostał", 2, app.passed)
        assertTrue(app.crashes.reportNow().let { "Pierwszy" in it && "Drugi" in it })
        app.onCreate()
        assertEquals("pętla", 1, app.scheduled)
        app.crashes.tryAgain()
        app.onCreate()
        assertEquals("po zgodzie", 2, app.scheduled)
    }
}
