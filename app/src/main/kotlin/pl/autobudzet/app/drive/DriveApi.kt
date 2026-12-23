package pl.autobudzet.app.drive

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import pl.autobudzet.core.BackupKind
import java.io.IOException
import java.time.Instant

data class DriveFile(val id: String, val name: String, val kind: BackupKind, val createdAt: Instant, val md5: String, val entryCount: Int?)

/** [reason] to powód podany przez Google, np. storageQuotaExceeded. [code] to kod odpowiedzi Dysku albo null, gdy nie było odpowiedzi albo nie dało się jej odczytać. */
class DriveException(val code: Int?, cause: Throwable? = null, val reason: String? = null) :
    IOException(if (code == null) "Brak połączenia z Dyskiem" else "Dysk odpowiedział błędem $code", cause)

/** Dysk Google v3. Zakres drive.file: widzi tylko pliki utworzone przez tę aplikację. */
class DriveApi(private val http: OkHttpClient, private val baseUrl: HttpUrl) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun upload(token: String, name: String, kind: BackupKind, entryCount: Int, bytes: ByteArray): DriveFile {
        val folder = folderId(token)
        val metadata = buildJsonObject {
            put("name", name)
            putJsonArray("parents") { add(folder) }
            putJsonObject("appProperties") { put("kind", kind.name); put("entries", entryCount.toString()) }
        }
        val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
            .addPart(metadata.toString().toRequestBody(jsonType))
            .addPart(bytes.toRequestBody(jsonType))
            .build()
        val url = url("upload/drive/v3/files") {
            addQueryParameter("uploadType", "multipart")
            addQueryParameter("fields", FILE_FIELDS)
        }
        return read<FileDto>(token, Request.Builder().url(url).post(body)).toFile()
    }

    suspend fun list(token: String): List<DriveFile> {
        val files = mutableListOf<FileDto>()
        var page: String? = null
        do {
            val url = url("drive/v3/files") {
                addQueryParameter("q", "mimeType != '$FOLDER_TYPE' and trashed = false")
                addQueryParameter("pageSize", "100")
                addQueryParameter("fields", "nextPageToken,files($FILE_FIELDS)")
                page?.let { addQueryParameter("pageToken", it) }
            }
            val result = read<FileListDto>(token, Request.Builder().url(url))
            files += result.files
            page = result.nextPageToken
        } while (page != null)
        return files.map { it.toFile() }.sortedByDescending { it.createdAt }
    }

    suspend fun download(token: String, id: String): ByteArray =
        call(token, Request.Builder().url(url("drive/v3/files/$id") { addQueryParameter("alt", "media") }))

    /** Do kosza na Dysku, skąd przez 30 dni można plik przywrócić. */
    suspend fun trash(token: String, id: String) {
        val body = buildJsonObject { put("trashed", true) }.toString().toRequestBody(jsonType)
        call(token, Request.Builder().url(url("drive/v3/files/$id")).patch(body))
    }

    private suspend fun folderId(token: String): String {
        val search = url("drive/v3/files") {
            addQueryParameter("q", "mimeType = '$FOLDER_TYPE' and name = '$FOLDER' and trashed = false")
            addQueryParameter("fields", "files(id)")
        }
        read<FolderListDto>(token, Request.Builder().url(search))
            .files.firstOrNull()?.let { return it.id }
        val folder = buildJsonObject { put("name", FOLDER); put("mimeType", FOLDER_TYPE) }
        val create = Request.Builder().url(url("drive/v3/files") { addQueryParameter("fields", "id") })
            .post(folder.toString().toRequestBody(jsonType))
        return read<FolderDto>(token, create).id
    }

    private suspend inline fun <reified T> read(token: String, request: Request.Builder): T = try {
        json.decodeFromString<T>(call(token, request).decodeToString())
    } catch (e: SerializationException) {
        throw DriveException(null, e)
    }

    private suspend fun call(token: String, request: Request.Builder): ByteArray = withContext(Dispatchers.IO) {
        try {
            http.newCall(request.header("Authorization", "Bearer $token").build()).execute().use { response ->
                if (!response.isSuccessful) throw DriveException(response.code, reason = reason(response.body.string()))
                response.body.bytes()
            }
        } catch (e: DriveException) {
            throw e
        } catch (e: IOException) {
            throw DriveException(null, e)
        }
    }

    private fun reason(body: String): String? = try {
        json.decodeFromString<ErrorDto>(body).error.errors.firstOrNull()?.reason
    } catch (_: SerializationException) {
        null
    }

    private fun url(path: String, build: HttpUrl.Builder.() -> Unit = {}): HttpUrl =
        baseUrl.newBuilder().addPathSegments(path).apply(build).build()

    @Serializable
    private class ErrorDto(val error: Details) {
        @Serializable
        class Details(val errors: List<Item> = emptyList())

        @Serializable
        class Item(val reason: String? = null)
    }

    @Serializable
    private class FolderDto(val id: String)

    @Serializable
    private class FolderListDto(val files: List<FolderDto> = emptyList())

    @Serializable
    private class FileListDto(val files: List<FileDto> = emptyList(), val nextPageToken: String? = null)

    @Serializable
    private class FileDto(
        val id: String,
        val name: String,
        val createdTime: String,
        val md5Checksum: String = "",
        val appProperties: Map<String, String> = emptyMap(),
    ) {
        fun toFile() = DriveFile(
            id, name,
            BackupKind.entries.find { it.name == appProperties["kind"] } ?: BackupKind.DZIENNA,
            Instant.parse(createdTime), md5Checksum, appProperties["entries"]?.toIntOrNull(),
        )
    }

    companion object {
        const val FOLDER = "AutoBudżet_APP"
        private const val FOLDER_TYPE = "application/vnd.google-apps.folder"
        private const val FILE_FIELDS = "id,name,createdTime,md5Checksum,appProperties"
    }
}
