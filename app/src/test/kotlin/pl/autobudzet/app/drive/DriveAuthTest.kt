package pl.autobudzet.app.drive

import android.app.Application
import com.google.android.gms.auth.api.identity.AuthorizationClient
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Usługi Google potrafią oddać każdy błąd, nie tylko opisany w ich dokumentacji. Żaden nie może wyłączyć aplikacji. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class DriveAuthTest {
    private fun auth(answer: Task<*>) = DriveAuth(
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AuthorizationClient::class.java)) { _, _, _ -> answer } as AuthorizationClient,
    )

    private val failures = listOf(
        ApiException(Status(17)), SecurityException("GoogleCertificatesRslt: not allowed"), IllegalStateException("Not connected"), NullPointerException(),
        UnsupportedOperationException("Missing Feature"),
    )

    @Test fun `błąd przy pytaniu o dostęp to odpowiedź, a nie awaria`() = runBlocking {
        assertEquals(
            listOf("kodem 17", "SecurityException", "IllegalStateException", "NullPointerException", "UnsupportedOperationException"),
            failures.map { (auth(Tasks.forException<Any>(it)).token() as AuthResult.Failed).reason.removePrefix("Google odpowiedział ").removePrefix("błędem ") },
        )
    }

    @Test fun `błąd przy usuwaniu starego dostępu niczego nie przerywa`() = runBlocking {
        failures.forEach { auth(Tasks.forException<Any>(it)).forget("stary") }
    }

    @Test fun `pytanie porzucone przez usługi Google też dostaje odpowiedź`() = runBlocking {
        assertEquals(AuthResult.Failed("Google przerwał połączenie"), auth(Tasks.forCanceled<Any>()).token())
        auth(Tasks.forCanceled<Any>()).forget("stary")
    }
}
