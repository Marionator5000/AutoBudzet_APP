package pl.autobudzet.app.drive

/** Próba połączenia dla wersji 0.001: pyta Dysk o pliki i opisuje wynik jednym zdaniem. */
suspend fun checkDrive(token: suspend () -> AuthResult, api: DriveApi): String = when (val auth = token()) {
    is AuthResult.Token -> try {
        "OK, plików na Dysku: ${api.list(auth.value).size}"
    } catch (e: DriveException) {
        "BŁĄD: ${e.message}"
    }
    is AuthResult.NeedsConsent -> "BŁĄD: trzeba połączyć się ponownie"
    is AuthResult.Failed -> "BŁĄD: ${auth.reason}"
}
