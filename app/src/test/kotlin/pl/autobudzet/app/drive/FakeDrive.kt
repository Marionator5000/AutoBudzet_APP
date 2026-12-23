package pl.autobudzet.app.drive

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import java.security.MessageDigest
import java.time.Instant

/** Dysk Google w pamięci: tyle API, ile używa aplikacja. */
class FakeDrive : Dispatcher() {
    class Stored(
        val id: String, var name: String, val parent: String?, val kind: String?, var bytes: ByteArray, val createdAt: Instant,
        val entries: String? = null, val car: String? = null, val description: String? = null,
    )

    val server = MockWebServer().also { it.dispatcher = this }
    val folders = mutableListOf<Stored>()
    val files = mutableListOf<Stored>()
    val trashed = mutableListOf<Stored>()
    var now: Instant = Instant.parse("2026-12-23T08:00:00Z")
    var pageSize = 100
    var failWith: Int? = null
    var failReason: String? = null
    var dropConnectionOnUpload = false
    var corruptUploads = false
    var garbage = false
    var onUpload: () -> Unit = {}
    private var nextId = 1

    fun addFile(name: String, kind: String, createdAt: Instant, bytes: ByteArray = byteArrayOf(), entries: Int? = null, car: String? = null, carName: String? = null): Stored =
        Stored("plik${nextId++}", name, null, kind, bytes, createdAt, entries?.toString(), car, carName).also { files += it }

    override fun dispatch(request: RecordedRequest): MockResponse {
        if (request.headers["Authorization"] != "Bearer token") return MockResponse(code = 401)
        failWith?.let { code ->
            val body = failReason?.let { """{"error":{"code":$code,"errors":[{"reason":"$it"}]}}""" }.orEmpty()
            return MockResponse(code = code, body = body)
        }
        if (garbage) return MockResponse(body = "<html>Zaloguj się do sieci</html>")
        val path = request.url.encodedPath
        val id = path.substringAfterLast('/')
        return when {
            path == "/upload/drive/v3/files" && request.method == "POST" -> upload(request)
            path == "/drive/v3/files" && request.method == "POST" -> createFolder(request)
            path == "/drive/v3/files" -> list(request)
            request.method == "PATCH" && folders.any { it.id == id } -> {
                folders.single { it.id == id }.name = json(request.body!!.utf8())["name"]!!.jsonPrimitive.content
                MockResponse(body = """{"id":"$id"}""")
            }
            request.method == "PATCH" -> {
                val file = files.find { it.id == id } ?: return MockResponse(code = 404)
                check(json(request.body!!.utf8())["trashed"]!!.jsonPrimitive.content == "true")
                files -= file
                trashed += file
                MockResponse(body = describe(file))
            }
            request.url.queryParameter("alt") == "media" ->
                files.find { it.id == id }?.let { MockResponse(body = String(it.bytes)) } ?: MockResponse(code = 404)
            else -> MockResponse(code = 400)
        }
    }

    private fun createFolder(request: RecordedRequest): MockResponse {
        val details = json(request.body!!.utf8())
        val folder = Stored(
            "folder${nextId++}", details["name"]!!.jsonPrimitive.content, details["parents"]?.jsonArray?.single()?.jsonPrimitive?.content, null, byteArrayOf(), now,
            car = details["appProperties"]?.jsonObject?.get("car")?.jsonPrimitive?.content,
        ).also { folders += it }
        return MockResponse(body = """{"id":"${folder.id}"}""")
    }

    private fun upload(request: RecordedRequest): MockResponse {
        if (dropConnectionOnUpload) return MockResponse.Builder().onResponseStart(SocketEffect.ShutdownConnection).build()
        val boundary = request.headers["Content-Type"]!!.substringAfter("boundary=").trim('"')
        val parts = request.body!!.utf8().split("--$boundary").map { it.substringAfter("\r\n\r\n").removeSuffix("\r\n") }
        val meta = json(parts[1])
        var bytes = parts[2].toByteArray()
        if (corruptUploads) bytes = bytes.copyOf(bytes.size / 2)
        onUpload()
        val file = Stored(
            "plik${nextId++}", meta["name"]!!.jsonPrimitive.content,
            meta["parents"]!!.jsonArray.single().jsonPrimitive.content,
            meta["appProperties"]!!.jsonObject["kind"]!!.jsonPrimitive.content, bytes, now,
            meta["appProperties"]!!.jsonObject["entries"]?.jsonPrimitive?.content,
            meta["appProperties"]!!.jsonObject["car"]?.jsonPrimitive?.content, meta["description"]?.jsonPrimitive?.content,
        )
        files += file
        return MockResponse(body = describe(file))
    }

    private fun list(request: RecordedRequest): MockResponse {
        val query = request.url.queryParameter("q").orEmpty()
        if ("mimeType = 'application/vnd.google-apps.folder'" in query) {
            val found = if ("appProperties has" in query) {
                val car = query.substringAfter("value='").substringBefore("'")
                folders.filter { it.car == car }
            } else {
                val name = query.substringAfter("name = '").substringBefore("'")
                folders.filter { it.name == name }
            }
            return MockResponse(body = """{"files":[${found.joinToString { """{"id":"${it.id}","name":"${it.name}"${properties("car" to it.car)}}""" }}]}""")
        }
        val start = request.url.queryParameter("pageToken")?.toInt() ?: 0
        val page = files.drop(start).take(pageSize)
        val next = (start + pageSize).takeIf { it < files.size }?.let { """"nextPageToken":"$it",""" }.orEmpty()
        return MockResponse(body = """{$next"files":[${page.joinToString(transform = ::describe)}]}""")
    }

    private fun describe(f: Stored) =
        """{"id":"${f.id}","name":"${f.name}","createdTime":"${f.createdAt}","md5Checksum":"${md5(f.bytes)}"""" +
            f.description?.let { ""","description":"$it"""" }.orEmpty() + properties("kind" to f.kind, "entries" to f.entries, "car" to f.car) + "}"

    private fun properties(vararg values: Pair<String, String?>) = values.filter { it.second != null }
        .joinToString(prefix = ""","appProperties":{""", postfix = "}") { (key, value) -> """"$key":"$value"""" }

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    companion object {
        fun md5(bytes: ByteArray): String =
            MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
