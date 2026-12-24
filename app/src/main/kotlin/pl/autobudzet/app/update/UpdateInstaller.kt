package pl.autobudzet.app.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Instaluje nową wersję tej samej aplikacji. Podpis sprawdza Android: pliku innego autora nie przyjmie. */
class UpdateInstaller(private val context: Context) : ApkInstaller {
    override fun isAllowed(): Boolean = context.packageManager.canRequestPackageInstalls()

    override suspend fun install(apk: File): String? {
        val status = CompletableDeferred<String?>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION ->
                        try {
                            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                                ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        } catch (e: RuntimeException) {
                            status.complete("Telefon nie pokazał pytania o instalację (${e.javaClass.simpleName}).")
                        }
                    PackageInstaller.STATUS_SUCCESS -> status.complete(null)
                    else -> status.complete(reason(code, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)))
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        return try {
            withContext(Dispatchers.IO) { commit(apk) }
            status.await()
        } catch (e: IOException) {
            "Nie udało się przygotować instalacji: ${e.message}"
        } catch (e: SecurityException) {
            "Telefon nie pozwolił na instalację: ${e.message}"
        } catch (e: IllegalStateException) {
            "Nie udało się przygotować instalacji: ${e.message}"
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    private fun commit(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            // Android 12 i nowszy: aplikacja może zaktualizować samą siebie bez drugiego pytania
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        installer.openSession(installer.createSession(params)).use { session ->
            session.openWrite("AutoBudzet.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val result = PendingIntent.getBroadcast(
                context, 0, Intent(ACTION).setPackage(context.packageName), PendingIntent.FLAG_UPDATE_CURRENT or mutable,
            )
            session.commit(result.intentSender)
        }
    }

    private fun reason(code: Int, message: String?): String = when (code) {
        PackageInstaller.STATUS_FAILURE_ABORTED -> "Instalacja została przerwana."
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Za mało miejsca w telefonie."
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Telefon zablokował instalację."
        else -> "Telefon odrzucił aktualizację${message?.let { ": $it" }.orEmpty()}"
    }

    private companion object {
        const val ACTION = "pl.autobudzet.app.WYNIK_INSTALACJI"
    }
}
