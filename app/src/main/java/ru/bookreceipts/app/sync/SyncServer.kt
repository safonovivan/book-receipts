package ru.bookreceipts.app.sync

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import ru.bookreceipts.app.data.PhotoIndex
import ru.bookreceipts.app.data.RecipeDb
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SyncServer(
    private val db: RecipeDb,
    private val photos: PhotoIndex,
    private val bindAllInterfaces: Boolean,
    private val shareUids: Set<String>? = null,
    private val onEvent: (Event) -> Unit
) {

    private val shareMode: Boolean get() = shareUids != null
    private val servedRecipeUids = mutableSetOf<String>()

    sealed interface Event {
        data class Waiting(
            val address: String,
            val port: Int,
            val manualCode: String,
            val token: String
        ) : Event
        data class PeerConnected(val deviceName: String, val code: String) : Event
        data class Active(val deviceName: String) : Event
        data class Progress(val message: String) : Event
        data class Finished(
            val recipes: Int,
            val shopping: Int,
            val shoppingSupported: Boolean
        ) : Event
        data class Failed(val message: String) : Event
    }

    private class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: ByteArray
    )

    private class Response(
        val status: Int,
        val contentType: String?,
        val body: ByteArray,
        val closeSession: Boolean = false
    )

    private var socket: ServerSocket? = null
    private var thread: Thread? = null

    val isRunning: Boolean
        get() = running

    @Volatile private var running = false
    @Volatile private var token = ""
    @Volatile private var manualCode = ""
    @Volatile private var serverNonce = ""
    @Volatile private var sessionKey = ""
    @Volatile private var clientNonce = ""
    @Volatile private var tokenUsed = false
    @Volatile private var confirmed = false
    @Volatile private var approved: Boolean? = null
    @Volatile private var authFailures = 0
    @Volatile private var guestDeviceId: String? = null
    @Volatile private var guestDeviceName = ""
    @Volatile private var matchedSecret = ""
    @Volatile private var startedAt = 0L
    @Volatile private var received = 0
    @Volatile private var receivedShopping = 0
    @Volatile private var guestMaxUpdatedAt = 0L
    @Volatile private var guestShoppingMaxUpdatedAt = 0L
    @Volatile private var guestSupportsShopping = false

    private var libraryId = ""
    private var deviceId = ""
    private var deviceName = ""
    private val approvalLatch = CountDownLatch(1)

    fun start() {
        val wifi = wifiAddress()
        val bindAddress = if (bindAllInterfaces || wifi == null) "0.0.0.0" else wifi

        libraryId = db.meta("library_id").orEmpty()
        deviceId = db.deviceId()
        deviceName = db.meta("device_name").orEmpty().ifBlank { "Телефон" }

        token = SyncProtocol.randomHex(16)
        manualCode = (100000 + (Math.random() * 900000).toInt()).toString()
        serverNonce = SyncProtocol.randomHex(16)
        tokenUsed = false
        confirmed = false
        approved = null
        authFailures = 0
        received = 0
        receivedShopping = 0
        guestMaxUpdatedAt = 0L
        guestShoppingMaxUpdatedAt = 0L
        guestSupportsShopping = false
        servedRecipeUids.clear()
        startedAt = System.currentTimeMillis()

        val server = ServerSocket(0, 8, InetAddress.getByName(bindAddress))
        server.soTimeout = 1000
        socket = server
        running = true

        onEvent(Event.Waiting(wifi ?: "0.0.0.0", server.localPort, manualCode, token))

        thread = Thread({ serve() }, "sync-server").apply {
            isDaemon = true
            start()
        }
    }

    fun approve(value: Boolean) {
        approved = value
        approvalLatch.countDown()
    }

    fun stop() {
        if (!running) return
        running = false
        runCatching { socket?.close() }
        socket = null
    }

    private fun serve() {
        while (running) {
            val server = socket ?: break
            val client = try {
                server.accept()
            } catch (timeout: SocketTimeoutException) {
                if (!tokenUsed && System.currentTimeMillis() - startedAt > SyncProtocol.TOKEN_TTL_MS) {
                    onEvent(Event.Failed("Время ожидания истекло"))
                    stop()
                }
                continue
            } catch (t: Throwable) {
                break
            }

            try {
                client.soTimeout = 30_000
                client.tcpNoDelay = true
                handle(client.getInputStream(), client.getOutputStream())
            } catch (t: Throwable) {
                Log.w("SyncServer", "request failed", t)
            } finally {
                closeGracefully(client)
            }

            if (System.currentTimeMillis() - startedAt > SyncProtocol.SESSION_CAP_MS) {
                onEvent(Event.Failed("Сессия превысила лимит времени"))
                stop()
            }
        }
    }

    private fun closeGracefully(client: java.net.Socket) {
        runCatching { client.shutdownOutput() }
        runCatching {
            client.soTimeout = 2000
            val input = client.getInputStream()
            while (input.read() != -1) {
                // ждём, пока клиент закроет свою сторону
            }
        }
        runCatching { client.close() }
    }

    private fun handle(input: java.io.InputStream, output: java.io.OutputStream) {
        val request = try {
            readRequest(input) ?: return
        } catch (e: SyncException) {
            writeResponse(output, errorResponse(e))
            return
        }

        val response = try {
            authenticate(request)
            route(request)
        } catch (e: SyncException) {
            errorResponse(e)
        } catch (t: Throwable) {
            Log.e("SyncServer", "route failed", t)
            errorResponse(SyncException("internal", 500, "Внутренняя ошибка"))
        }

        Log.d("SyncServer", "${request.method} ${request.path} -> ${response.status}, ${response.body.size} bytes")
        writeResponse(output, response)
        Log.d("SyncServer", "${request.path} sent ${response.body.size} bytes")

        if (response.closeSession) {
            runCatching { socket?.close() }
            running = false
        }
    }

    private fun authenticate(request: Request) {
        val provided = request.headers["authorization"]
            ?.let { if (it.startsWith("Bearer ", true)) it.substring(7).trim() else it.trim() }
            .orEmpty()

        val isHello = request.path == "${SyncProtocol.PREFIX}/hello"
        val ok = if (isHello) {
            (provided == token || provided == manualCode) && !tokenUsed
        } else {
            provided.isNotEmpty() && provided == sessionKey
        }

        if (!ok) {
            authFailures++
            if (authFailures >= SyncProtocol.MAX_AUTH_FAILURES) {
                onEvent(Event.Failed("Слишком много неудачных попыток"))
                stop()
            }
            throw SyncException("unauthorized", 401, "Неверный токен")
        }
        matchedSecret = provided
    }

    private fun route(request: Request): Response {
        val path = request.path
        return when {
            request.method == "GET" && path == "${SyncProtocol.PREFIX}/hello" -> hello(request.query)
            request.method == "POST" && path == "${SyncProtocol.PREFIX}/confirm" -> confirm(request.body)
            request.method == "GET" && path == "${SyncProtocol.PREFIX}/state" -> state(request.query)
            request.method == "GET" && path.startsWith("${SyncProtocol.PREFIX}/recipe/") ->
                recipe(path.removePrefix("${SyncProtocol.PREFIX}/recipe/"))
            request.method == "PUT" && path == "${SyncProtocol.PREFIX}/recipes" -> putRecipes(request.body)
            request.method == "GET" && path == "${SyncProtocol.PREFIX}/shopping/state" ->
                shoppingState(request.query)
            request.method == "GET" && path.startsWith("${SyncProtocol.PREFIX}/shopping/item/") ->
                shoppingItem(path.removePrefix("${SyncProtocol.PREFIX}/shopping/item/"))
            request.method == "PUT" && path == "${SyncProtocol.PREFIX}/shopping" ->
                putShopping(request.body)
            request.method == "GET" && path.startsWith("${SyncProtocol.PREFIX}/photo/") ->
                getPhoto(path.removePrefix("${SyncProtocol.PREFIX}/photo/"))
            request.method == "PUT" && path.startsWith("${SyncProtocol.PREFIX}/photo/") ->
                putPhoto(path.removePrefix("${SyncProtocol.PREFIX}/photo/"), request.body)
            request.method == "POST" && path == "${SyncProtocol.PREFIX}/close" -> closeSession()
            else -> throw SyncException("not_found", 404, "Нет такого эндпоинта")
        }
    }

    private fun closeSession(): Response {
        if (shareMode) {
            onEvent(Event.Finished(servedRecipeUids.size, 0, false))
            return Response(204, null, ByteArray(0), closeSession = true)
        }
        val now = System.currentTimeMillis()
        guestDeviceId?.let { guest ->
            val previous = PeerState.get(db, guest)
            PeerState.set(
                db = db,
                peerId = guest,
                lastSyncLocal = now,
                syncedUptoPeer = maxOf(previous.syncedUptoPeer, guestMaxUpdatedAt)
            )
            val previousShopping = PeerState.getShopping(db, guest)
            PeerState.setShopping(
                db = db,
                peerId = guest,
                lastSyncLocal = now,
                syncedUptoPeer = maxOf(
                    previousShopping.syncedUptoPeer,
                    guestShoppingMaxUpdatedAt
                )
            )
            db.putMeta("last_sync_at", now.toString())
        }
        onEvent(Event.Finished(received, receivedShopping, guestSupportsShopping))
        return Response(204, null, ByteArray(0), closeSession = true)
    }

    private fun hello(query: Map<String, String>): Response {
        val nonce = query["nonce"].orEmpty()
        if (nonce.length != 32) throw SyncException("bad_request", 400, "Нужен nonce")
        val schema = query["schema"]?.toIntOrNull() ?: 0
        if (schema != RecipeDb.SCHEMA_VERSION) {
            tokenUsed = true
            throw SyncException(
                "schema_mismatch",
                409,
                "Версия базы у приложений разная: у нас ${RecipeDb.SCHEMA_VERSION}, у гостя $schema"
            )
        }

        tokenUsed = true
        sessionKey = SyncProtocol.randomHex(16)
        clientNonce = nonce
        guestDeviceId = query["device"].orEmpty().ifBlank { null }
        guestDeviceName = query["name"].orEmpty().ifBlank { "Устройство" }
        guestSupportsShopping = !shareMode && query["features"].orEmpty()
            .split(',')
            .map { it.trim() }
            .any { it == SyncProtocol.FEATURE_SHOPPING }
        confirmed = false
        approved = null

        val code = SyncProtocol.pairCode(matchedSecret, libraryId, serverNonce, nonce)
        onEvent(Event.PeerConnected(guestDeviceName, code))

        val features = if (shareMode) {
            JSONArray().put(SyncProtocol.FEATURE_SHARE)
        } else {
            JSONArray().put(SyncProtocol.FEATURE_SHOPPING)
        }
        return jsonResponse(JSONObject().apply {
            put("protocol", SyncProtocol.VERSION)
            put("schemaVersion", RecipeDb.SCHEMA_VERSION)
            put("libraryId", libraryId)
            put("libraryName", db.meta("library_name").orEmpty())
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            put("serverNonce", serverNonce)
            put("sessionKey", sessionKey)
            put("photoCount", photos.count())
            put("features", features)
        })
    }

    private fun confirm(body: ByteArray): Response {
        val json = JSONObject(String(body, Charsets.UTF_8))
        if (json.optString("nonce") != clientNonce) {
            throw SyncException("not_confirmed", 403, "Не тот nonce")
        }
        confirmed = true
        val finished = approvalLatch.await(SyncProtocol.CONFIRM_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        val decision = approved
        if (!finished || decision == null) {
            throw SyncException("not_confirmed", 403, "Хост не подтвердил подключение")
        }
        if (decision != true) {
            throw SyncException("not_confirmed", 403, "Хост отклонил подключение")
        }
        onEvent(Event.Active(guestDeviceName))
        return Response(204, null, ByteArray(0))
    }

    private fun requireActive() {
        if (!confirmed || approved != true) {
            throw SyncException("not_confirmed", 403, "Сессия не подтверждена")
        }
    }

    private fun state(query: Map<String, String>): Response {
        requireActive()
        val limit = (query["limit"]?.toIntOrNull() ?: SyncProtocol.MAX_PAGE)
            .coerceIn(1, SyncProtocol.MAX_PAGE)
        val cursor = query["cursor"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val all = db.syncEntries(photos)
            .filter { !shareMode || (it.uid in shareUids.orEmpty() && it.deletedAt == null) }
            .sortedBy { it.uid }
        val page = all.drop(cursor).take(limit)
        val next = if (cursor + page.size < all.size) (cursor + page.size).toString() else null
        return jsonResponse(SyncProtocol.manifestJson(page, next))
    }

    private fun recipe(uid: String): Response {
        requireActive()
        if (shareMode && uid !in shareUids.orEmpty()) {
            throw SyncException("recipe_not_found", 404, "Нет такого рецепта")
        }
        val local = db.byUid(uid) ?: throw SyncException("recipe_not_found", 404, "Нет такого рецепта")
        if (shareMode && local.deletedAt != null) {
            throw SyncException("recipe_not_found", 404, "Нет такого рецепта")
        }
        if (shareMode && servedRecipeUids.add(uid)) {
            onEvent(Event.Progress("Отправлено рецептов: ${servedRecipeUids.size}"))
        }
        val sha = photos.sha256(local.coverPath)
        return jsonResponse(SyncProtocol.recipeJson(local, sha))
    }

    private fun rejectShareWrite() {
        if (shareMode) {
            throw SyncException("forbidden", 403, "В режиме «Поделиться» это недоступно")
        }
    }

    private fun putRecipes(body: ByteArray): Response {
        requireActive()
        rejectShareWrite()
        val json = JSONObject(String(body, Charsets.UTF_8))
        val array = json.optJSONArray("recipes")
            ?: throw SyncException("bad_request", 400, "Нужен массив recipes")
        if (array.length() > SyncProtocol.MAX_BATCH) {
            throw SyncException("too_large", 413, "Слишком много рецептов в пачке")
        }

        val results = JSONArray()
        val database = db.writableDatabase
        database.beginTransaction()
        try {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val coverHash = SyncProtocol.coverSha(item)
                val recipe = SyncProtocol.recipeFromJson(item, coverHash?.let { photos.nameBySha(it) })
                val declared = item.optString("hash")
                if (declared.isNotEmpty() && declared != ContentHash.of(recipe, coverHash)) {
                    throw SyncException("hash_mismatch", 400, "Хэш не совпал с содержимым")
                }
                val outcome = SyncApplier.apply(
                    db = db,
                    photos = photos,
                    incoming = recipe,
                    incomingCoverSha = coverHash,
                    peerDeviceId = guestDeviceId.orEmpty()
                )
                received++
                if (recipe.updatedAt > guestMaxUpdatedAt) guestMaxUpdatedAt = recipe.updatedAt
                results.put(JSONObject().apply {
                    put("uid", recipe.uid)
                    put("outcome", outcome.result)
                    put("conflictCopyUid", outcome.conflictUid ?: JSONObject.NULL)
                })
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }

        onEvent(Event.Progress("Принято рецептов: $received"))
        return jsonResponse(JSONObject().put("results", results))
    }

    private fun shoppingState(query: Map<String, String>): Response {
        requireActive()
        rejectShareWrite()
        val limit = (query["limit"]?.toIntOrNull() ?: SyncProtocol.MAX_PAGE)
            .coerceIn(1, SyncProtocol.MAX_PAGE)
        val cursor = query["cursor"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val all = db.shoppingSyncEntries().sortedBy { it.uid }
        val page = all.drop(cursor).take(limit)
        val next = if (cursor + page.size < all.size) (cursor + page.size).toString() else null
        return jsonResponse(SyncProtocol.shoppingManifestJson(page, next, all.size))
    }

    private fun shoppingItem(uid: String): Response {
        requireActive()
        val item = db.shoppingByUid(uid)
            ?: throw SyncException("shopping_not_found", 404, "Нет такого пункта закупки")
        return jsonResponse(SyncProtocol.shoppingItemJson(item))
    }

    private fun putShopping(body: ByteArray): Response {
        requireActive()
        rejectShareWrite()
        val json = JSONObject(String(body, Charsets.UTF_8))
        val array = json.optJSONArray("items")
            ?: throw SyncException("bad_request", 400, "Нужен массив items")
        if (array.length() > SyncProtocol.MAX_SHOPPING_BATCH) {
            throw SyncException("too_large", 413, "Слишком много пунктов в пачке")
        }

        val results = JSONArray()
        var processed = 0
        var batchMaxUpdatedAt = 0L
        val database = db.writableDatabase
        database.beginTransaction()
        try {
            for (index in 0 until array.length()) {
                val itemJson = array.getJSONObject(index)
                val item = SyncProtocol.shoppingItemFromJson(itemJson)
                if (item.uid.isBlank()) {
                    throw SyncException("bad_request", 400, "Пункт без uid")
                }
                val declared = itemJson.optString("hash")
                if (declared.isNotEmpty() && declared != ContentHash.of(item)) {
                    throw SyncException("hash_mismatch", 400, "Хэш не совпал с содержимым")
                }
                val outcome = ShoppingApplier.apply(db = db, incoming = item)
                processed++
                if (item.updatedAt > batchMaxUpdatedAt) batchMaxUpdatedAt = item.updatedAt
                results.put(JSONObject().apply {
                    put("uid", item.uid)
                    put("outcome", outcome.result)
                })
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }

        receivedShopping += processed
        if (batchMaxUpdatedAt > guestShoppingMaxUpdatedAt) {
            guestShoppingMaxUpdatedAt = batchMaxUpdatedAt
        }
        onEvent(Event.Progress("Принято пунктов: $receivedShopping"))
        return jsonResponse(JSONObject().put("results", results))
    }

    private fun getPhoto(sha: String): Response {
        requireActive()
        if (shareMode) {
            val allowed = shareUids.orEmpty().asSequence()
                .mapNotNull { db.byUid(it) }
                .filter { it.deletedAt == null }
                .mapNotNull { photos.sha256(it.coverPath) }
                .toSet()
            if (sha !in allowed) throw SyncException("photo_not_found", 404, "Нет такого фото")
        }
        val file = photos.fileBySha(sha) ?: throw SyncException("photo_not_found", 404, "Нет такого фото")
        if (file.length() > SyncProtocol.MAX_PHOTO_BYTES) {
            throw SyncException("too_large", 413, "Фото слишком большое")
        }
        return Response(200, "application/octet-stream", file.readBytes())
    }

    private fun putPhoto(sha: String, body: ByteArray): Response {
        requireActive()
        rejectShareWrite()
        if (body.isEmpty()) throw SyncException("bad_request", 400, "Пустое фото")
        val stored = photos.store(sha, body)
            ?: throw SyncException("hash_mismatch", 400, "Хэш не совпал с содержимым")
        onEvent(Event.Progress("Принято фото: ${photos.count()}"))
        return Response(204, null, ByteArray(0))
    }

    private fun jsonResponse(json: JSONObject): Response =
        Response(200, "application/json; charset=utf-8", json.toString().toByteArray(Charsets.UTF_8))

    private fun errorResponse(error: SyncException): Response =
        Response(
            error.httpStatus,
            "application/json; charset=utf-8",
            SyncProtocol.errorJson(error.code, error.message.orEmpty()).toString().toByteArray(Charsets.UTF_8)
        )

    private fun readRequest(input: java.io.InputStream): Request? {
        val requestLine = readLine(input) ?: return null
        if (requestLine.isBlank()) return null

        val parts = requestLine.split(' ')
        if (parts.size < 3) throw SyncException("bad_request", 400, "Плохая строка запроса")

        val method = parts[0].uppercase()
        val target = parts[1]

        val headers = mutableMapOf<String, String>()
        var headerBytes = 0
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            headerBytes += line.length
            if (headers.size >= SyncProtocol.MAX_HEADERS || headerBytes > SyncProtocol.MAX_HEADER_BYTES) {
                throw SyncException("bad_request", 400, "Слишком много заголовков")
            }
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            headers[line.substring(0, colon).trim().lowercase()] =
                line.substring(colon + 1).trim()
        }

        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length < 0 || length > SyncProtocol.MAX_JSON_BYTES) {
            throw SyncException("too_large", 413, "Тело слишком большое")
        }
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = input.read(body, read, length - read)
            if (count <= 0) break
            read += count
        }

        return Request(
            method = method,
            path = target.substringBefore('?'),
            query = parseQuery(target.substringAfter('?', "")),
            headers = headers,
            body = body
        )
    }

    private fun readLine(input: java.io.InputStream): String? {
        val builder = StringBuilder()
        while (true) {
            val byte = input.read()
            if (byte == -1) return if (builder.isEmpty()) null else builder.toString()
            if (byte == '\n'.code) break
            if (byte != '\r'.code) builder.append(byte.toChar())
            if (builder.length > SyncProtocol.MAX_HEADER_BYTES) {
                throw SyncException("bad_request", 400, "Слишком длинная строка")
            }
        }
        return builder.toString()
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        raw.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val key = pair.substringBefore('=')
            val value = pair.substringAfter('=', "")
            result[key] = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
        }
        return result
    }

    private fun writeResponse(output: java.io.OutputStream, response: Response) {
        val header = StringBuilder()
        header.append("HTTP/1.1 ").append(response.status).append(' ')
            .append(statusText(response.status)).append("\r\n")
        header.append("Connection: close\r\n")
        if (response.contentType != null) {
            header.append("Content-Type: ").append(response.contentType).append("\r\n")
        }
        header.append("Content-Length: ").append(response.body.size).append("\r\n")
        header.append("\r\n")
        output.write(header.toString().toByteArray(Charsets.US_ASCII))
        if (response.body.isNotEmpty()) output.write(response.body)
        output.flush()
    }

    private fun statusText(status: Int): String = when (status) {
        200 -> "OK"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        409 -> "Conflict"
        413 -> "Payload Too Large"
        429 -> "Too Many Requests"
        500 -> "Internal Server Error"
        503 -> "Service Unavailable"
        else -> "Error"
    }

    private fun wifiAddress(): String? {
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList() ?: return null
        val fallback = mutableListOf<String>()
        for (nif in interfaces) {
            if (!nif.isUp || nif.isLoopback) continue
            for (address in nif.inetAddresses) {
                if (address !is Inet4Address || address.isLoopbackAddress) continue
                val host = address.hostAddress ?: continue
                if (nif.name.startsWith("wlan")) return host
                fallback += host
            }
        }
        return fallback.firstOrNull()
    }
}