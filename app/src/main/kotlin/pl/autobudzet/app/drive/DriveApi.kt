package pl.autobudzet.app.drive

import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import pl.autobudzet.core.BackupKind
import pl.autobudzet.core.Car

/** [car] to stały numer auta, a [carName] jego nazwa z chwili kopii; oba są puste w kopiach sprzed obsługi kilku aut. */
data class DriveFile(
    val id: String, val name: String, val kind: BackupKind, val createdAt: Instant, val md5: String, val entryCount: Int?,
    val car: String? = null, val carName: String? = null,
)

/** [reason] to powód podany przez Google, np. storageQuotaExceeded. [code] to kod odpowiedzi Dysku albo null, gdy nie było odpowiedzi albo nie dało się jej odczytać. */
class DriveException(val code: Int?, cause: Throwable? = null, val reason: String? = null) :
    IOException(if (code == null) "Brak połączenia z Dyskiem" else "Dysk odpowiedział błędem $code", cause)

/** Dysk Google v3. Zakres drive.file: widzi tylko pliki utworzone przez tę aplikację. */
class DriveApi(private val http: OkHttpClient, private val baseUrl: HttpUrl) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /** [folder] to wynik [carFolder]; [car] jest puste tylko przy próbie połączenia. */
    suspend fun upload(token: String, folder: String, car: Car?, name: String, kind: BackupKind, entryCount: Int, bytes: ByteArray): DriveFile {
        val metadata = buildJsonObject {
            put("name", name)
            car?.let { put("description", it.name) }
            putJsonArray("parents") { add(folder) }
            putJsonObject("appProperties") { put("kind", kind.name); put("entries", entryCount.toString()); car?.let { put(CAR, it.uid) } }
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
        change(token, id, buildJsonObject { put("trashed", true) })
    }

    private suspend fun change(token: String, id: String, changes: JsonObject) =
        call(token, Request.Builder().url(url("drive/v3/files/$id")).patch(changes.toString().toRequestBody(jsonType)))

    /** Folder aplikacji; zakłada go, gdy go nie ma. */
    suspend fun rootFolder(token: String): String =
        // Auto też może się tak nazywać, a jego folder nie jest folderem głównym
        folders(token, "name = '$FOLDER'").find { CAR !in it.appProperties }?.id ?: createFolder(token, buildJsonObject { put("name", FOLDER) })

    /** Folder jednego auta w folderze [root]. Poznaje go po numerze, a nazwę poprawia, gdy auto nazywa się już inaczej. */
    suspend fun carFolder(token: String, root: String, car: Car): String {
        val known = folders(token, "appProperties has { key='$CAR' and value='${car.uid}' }").firstOrNull()
            ?: return createFolder(
                token,
                buildJsonObject {
                    put("name", car.name)
                    putJsonArray("parents") { add(root) }
                    putJsonObject("appProperties") { put(CAR, car.uid) }
                },
            )
        if (known.name != car.name) change(token, known.id, buildJsonObject { put("name", car.name) })
        return known.id
    }

    private suspend fun folders(token: String, condition: String): List<FolderDto> {
        val url = url("drive/v3/files") {
            addQueryParameter("q", "mimeType = '$FOLDER_TYPE' and $condition and trashed = false")
            addQueryParameter("fields", "files(id,name,appProperties)")
        }
        return read<FolderListDto>(token, Request.Builder().url(url)).files
    }

    private suspend fun createFolder(token: String, details: JsonObject): String {
        val folder = JsonObject(details + ("mimeType" to JsonPrimitive(FOLDER_TYPE)))
        val create = Request.Builder().url(url("drive/v3/files") { addQueryParameter("fields", "id") }).post(folder.toString().toRequestBody(jsonType))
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
    private class FolderDto(val id: String, val name: String = "", val appProperties: Map<String, String> = emptyMap())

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
        val description: String? = null,
    ) {
        fun toFile() = DriveFile(
            id, name,
            BackupKind.entries.find { it.name == appProperties["kind"] } ?: BackupKind.DZIENNA,
            Instant.parse(createdTime), md5Checksum, appProperties["entries"]?.toIntOrNull(),
            appProperties[CAR], description,
        )
    }

    companion object {
        const val FOLDER = "AutoBudżet_APP"
        private const val FOLDER_TYPE = "application/vnd.google-apps.folder"
        private const val FILE_FIELDS = "id,name,description,createdTime,md5Checksum,appProperties"
        private const val CAR = "car"
    }
}

fun googleDrive(http: OkHttpClient) = DriveApi(http, "https://www.googleapis.com/".toHttpUrl())
