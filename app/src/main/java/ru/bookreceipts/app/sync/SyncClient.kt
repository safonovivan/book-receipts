package ru.bookreceipts.app.sync

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import ru.bookreceipts.app.data.Recipe
import ru.bookreceipts.app.data.ShoppingItem
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder

class SyncClient(
    private val host: String,
    private val port: Int,
    private val auth: String
) {

    data class Hello(
        val protocol: Int,
        val schemaVersion: Int,
        val libraryId: String,
        val libraryName: String,
        val deviceId: String,
        val deviceName: String,
        val serverNonce: String,
        val sessionKey: String,
        val features: Set<String>
    )

    data class PutResult(
        val uid: String,
        val outcome: String,
        val conflictUid: String?
    )

    data class ShoppingPutResult(
        val uid: String,
        val outcome: String
    )

    private var sessionKey = ""

    fun hello(
        clientNonce: String,
        deviceId: String,
        deviceName: String,
        schemaVersion: Int
    ): Hello {
        val query = buildString {
            append("nonce=").append(clientNonce)
            append("&device=").append(urlEncode(deviceId))
            append("&name=").append(urlEncode(deviceName))
            append("&schema=").append(schemaVersion)
            append("&features=").append(urlEncode(SyncProtocol.FEATURE_SHOPPING))
        }
        val bytes = call("GET", "${SyncProtocol.PREFIX}/hello?$query", null, null)
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        sessionKey = json.optString("sessionKey")
        val features = mutableSetOf<String>()
        val featuresJson = json.optJSONArray("features")
        if (featuresJson != null) {
            for (index in 0 until featuresJson.length()) {
                val feature = featuresJson.optString(index).trim()
                if (feature.isNotEmpty()) features += feature
            }
        }
        return Hello(
            protocol = json.optInt("protocol"),
            schemaVersion = json.optInt("schemaVersion"),
            libraryId = json.optString("libraryId"),
            libraryName = json.optString("libraryName"),
            deviceId = json.optString("deviceId"),
            deviceName = json.optString("deviceName"),
            serverNonce = json.optString("serverNonce"),
            sessionKey = sessionKey,
            features = features
        )
    }

    fun confirm(clientNonce: String) {
        val body = JSONObject().put("nonce", clientNonce).toString().toByteArray(Charsets.UTF_8)
        call("POST", "${SyncProtocol.PREFIX}/confirm", body, "application/json", readTimeoutMs = 150_000)
    }

    fun state(cursor: Int?): Pair<List<SyncEntry>, String?> {
        val path = if (cursor == null) {
            "${SyncProtocol.PREFIX}/state"
        } else {
            "${SyncProtocol.PREFIX}/state?cursor=$cursor"
        }
        val bytes = call("GET", path, null, null)
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        val next = if (json.isNull("nextCursor")) null else json.optString("nextCursor").ifBlank { null }
        return SyncProtocol.entriesFromManifest(json) to next
    }

    fun manifest(): Map<String, SyncEntry> {
        val result = mutableMapOf<String, SyncEntry>()
        var cursor: String? = null
        do {
            val (entries, next) = state(cursor?.toIntOrNull())
            entries.forEach { result[it.uid] = it }
            cursor = next
        } while (cursor != null)
        return result
    }

    fun recipe(uid: String): Pair<Recipe, String?> {
        val bytes = call("GET", "${SyncProtocol.PREFIX}/recipe/$uid", null, null)
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        val coverSha = SyncProtocol.coverSha(json)
        return SyncProtocol.recipeFromJson(json, null) to coverSha
    }

    fun putRecipes(items: List<Pair<Recipe, String?>>): List<PutResult> {
        val array = JSONArray()
        items.forEach { (recipe, coverSha) ->
            array.put(SyncProtocol.recipeJson(recipe, coverSha))
        }
        val body = JSONObject().put("recipes", array).toString().toByteArray(Charsets.UTF_8)
        val bytes = call("PUT", "${SyncProtocol.PREFIX}/recipes", body, "application/json")
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        val results = json.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val item = results.optJSONObject(index) ?: return@mapNotNull null
            PutResult(
                uid = item.optString("uid"),
                outcome = item.optString("outcome"),
                conflictUid = if (item.isNull("conflictCopyUid")) null
                else item.optString("conflictCopyUid").ifBlank { null }
            )
        }
    }

    fun shoppingState(cursor: Int?): Pair<List<ShoppingEntry>, String?> {
        val path = if (cursor == null) {
            "${SyncProtocol.PREFIX}/shopping/state"
        } else {
            "${SyncProtocol.PREFIX}/shopping/state?cursor=$cursor"
        }
        val bytes = call("GET", path, null, null)
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        val next = if (json.isNull("nextCursor")) null else json.optString("nextCursor").ifBlank { null }
        return SyncProtocol.shoppingEntriesFromManifest(json) to next
    }

    fun shoppingManifest(): Map<String, ShoppingEntry> {
        val result = mutableMapOf<String, ShoppingEntry>()
        var cursor: String? = null
        do {
            val (entries, next) = shoppingState(cursor?.toIntOrNull())
            entries.forEach { result[it.uid] = it }
            cursor = next
        } while (cursor != null)
        return result
    }

    fun shoppingItem(uid: String): ShoppingItem {
        val bytes = call("GET", "${SyncProtocol.PREFIX}/shopping/item/$uid", null, null)
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        return SyncProtocol.shoppingItemFromJson(json)
    }

    fun putShoppingItems(items: List<ShoppingItem>): List<ShoppingPutResult> {
        val array = JSONArray()
        items.forEach { array.put(SyncProtocol.shoppingItemJson(it)) }
        val body = JSONObject().put("items", array).toString().toByteArray(Charsets.UTF_8)
        val bytes = call("PUT", "${SyncProtocol.PREFIX}/shopping", body, "application/json")
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        val results = json.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val item = results.optJSONObject(index) ?: return@mapNotNull null
            ShoppingPutResult(
                uid = item.optString("uid"),
                outcome = item.optString("outcome")
            )
        }
    }

    fun photo(sha: String): ByteArray? {
        var last: Throwable? = null
        repeat(3) { attempt ->
            try {
                val bytes = call(
                    "GET",
                    "${SyncProtocol.PREFIX}/photo/$sha",
                    null,
                    null,
                    readTimeoutMs = 60_000
                )
                if (bytes.size > 0 && ContentHash.sha256Hex(bytes) == sha.lowercase()) {
                    return bytes
                }
                last = SyncException("internal", 0, "Фото пришло повреждённым")
                Log.w("SyncClient", "photo $sha attempt ${attempt + 1} damaged: ${bytes.size} bytes")
            } catch (e: SyncException) {
                if (e.code == "photo_not_found") return null
                last = e
                Log.w("SyncClient", "photo $sha attempt ${attempt + 1} failed: ${e.message}")
            }
        }
        throw (last ?: SyncException("internal", 0, "Не удалось получить фото"))
    }

    fun putPhoto(sha: String, bytes: ByteArray) {
        call(
            "PUT",
            "${SyncProtocol.PREFIX}/photo/$sha",
            bytes,
            "application/octet-stream",
            readTimeoutMs = 60_000
        )
    }

    fun close() {
        runCatching { call("POST", "${SyncProtocol.PREFIX}/close", null, null) }
    }

    private fun call(
        method: String,
        path: String,
        body: ByteArray?,
        contentType: String?,
        readTimeoutMs: Int = 30_000
    ): ByteArray {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), 5_000)
            socket.soTimeout = readTimeoutMs
            socket.tcpNoDelay = true

            val header = buildString {
                append(method).append(' ').append(path).append(" HTTP/1.1\r\n")
                append("Host: ").append(host).append(':').append(port).append("\r\n")
                append("Authorization: Bearer ").append(sessionKey.ifBlank { auth }).append("\r\n")
                append("Connection: close\r\n")
                if (body != null) {
                    append("Content-Type: ").append(contentType ?: "application/octet-stream").append("\r\n")
                    append("Content-Length: ").append(body.size).append("\r\n")
                }
                append("\r\n")
            }

            val output = socket.getOutputStream()
            output.write(header.toByteArray(Charsets.US_ASCII))
            if (body != null) output.write(body)
            output.flush()

            val input = socket.getInputStream()
            val statusLine = readLine(input) ?: throw SyncException("internal", 0, "Сервер закрыл соединение")
            val status = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                ?: throw SyncException("internal", 0, "Плохой ответ: $statusLine")

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            val length = headers["content-length"]?.toIntOrNull() ?: -1
            val payload = if (length >= 0) {
                readExactly(input, length, "$method $path")
            } else {
                input.readBytes()
            }

            Log.d("SyncClient", "$method $path -> $status, ${payload.size} bytes")
            if (status >= 400) throw parseError(status, payload)
            return payload
        } catch (t: Throwable) {
            if (t !is SyncException) Log.e("SyncClient", "$method $path failed", t)
            throw t
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun readExactly(input: InputStream, length: Int, label: String): ByteArray {
        val buffer = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = input.read(buffer, read, length - read)
            if (count <= 0) {
                throw SyncException(
                    "internal",
                    0,
                    "Обрыв: $label ожидалось $length байт, пришло $read"
                )
            }
            read += count
        }
        return buffer
    }

    private fun readLine(input: InputStream): String? {
        val builder = StringBuilder()
        while (true) {
            val byte = input.read()
            if (byte == -1) return if (builder.isEmpty()) null else builder.toString()
            if (byte == '\n'.code) break
            if (byte != '\r'.code) builder.append(byte.toChar())
            if (builder.length > SyncProtocol.MAX_HEADER_BYTES) {
                throw SyncException("bad_request", 400, "Слишком длинная строка ответа")
            }
        }
        return builder.toString()
    }

    private fun parseError(status: Int, payload: ByteArray): SyncException {
        val fallback = "Ошибка связи ($status)"
        return try {
            val json = JSONObject(String(payload, Charsets.UTF_8))
            val error = json.optJSONObject("error")
            val code = error?.optString("code").orEmpty().ifBlank { "internal" }
            val message = error?.optString("message").orEmpty().ifBlank { fallback }
            SyncException(code, status, message)
        } catch (t: Throwable) {
            SyncException("internal", status, fallback)
        }
    }

    private fun urlEncode(value: String): String = runCatching {
        URLEncoder.encode(value, "UTF-8")
    }.getOrDefault(value)
}