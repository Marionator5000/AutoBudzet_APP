package pl.autobudzet.app.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.HashingSink
import okio.buffer
import okio.sink
import pl.autobudzet.core.VersionNumber
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant

data class Release(val code: Int, val notes: String, val apkUrl: String, val sha256: String)

sealed interface CheckResult {
    data class Newer(val release: Release) : CheckResult
    data object UpToDate : CheckResult

    /** Brak internetu, błąd GitHuba albo wydanie, którego nie da się zainstalować. */
    data object Failed : CheckResult
}

fun isUpdateCheckDue(last: Instant?, now: Instant): Boolean =
    last == null || last > now || Duration.between(last, now) >= Duration.ofHours(1)

/** Szuka nowszej wersji w wydaniach na GitHubie i pobiera jej plik. */
class ReleaseChecker(private val http: OkHttpClient, private val baseUrl: HttpUrl) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun check(current: Int): CheckResult = withContext(Dispatchers.IO) {
        val url = baseUrl.newBuilder().addPathSegments("repos/$REPO/releases/latest").build()
        val release = try {
            http.newCall(Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()).execute().use { response ->
                if (response.isSuccessful) json.decodeFromString<ReleaseDto>(response.body.string()).toRelease() else null
            }
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        }
        when {
            release == null -> CheckResult.Failed
            release.code > current -> CheckResult.Newer(release)
            else -> CheckResult.UpToDate
        }
    }

    /** Pobiera APK do [folder]. Null, gdy pobieranie się nie udało albo suma kontrolna się nie zgadza. */
    suspend fun download(release: Release, folder: File): File? = withContext(Dispatchers.IO) {
        val file = File(folder, "AutoBudzet.apk")
        val sha256 = try {
            http.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                HashingSink.sha256(file.sink()).use { hashing ->
                    hashing.buffer().use { it.writeAll(response.body.source()) }
                    hashing.hash.hex()
                }
            }
        } catch (_: IOException) {
            null
        }
        if (sha256 == release.sha256) file else null.also { file.delete() }
    }

    @Serializable
    private class ReleaseDto(@SerialName("tag_name") val tag: String, val body: String? = null, val assets: List<AssetDto> = emptyList()) {
        fun toRelease(): Release? {
            val code = VersionNumber.parse(tag) ?: return null
            val apk = assets.find { it.name.endsWith(".apk") } ?: return null
            val sha256 = apk.digest?.removePrefix("sha256:")?.takeIf { apk.digest.startsWith("sha256:") } ?: return null
            return Release(code, body.orEmpty().trim(), apk.url, sha256)
        }
    }

    @Serializable
    private class AssetDto(val name: String, @SerialName("browser_download_url") val url: String, val digest: String? = null)

    private companion object {
        const val REPO = "Marionator5000/AutoBudzet_APP"
    }
}
