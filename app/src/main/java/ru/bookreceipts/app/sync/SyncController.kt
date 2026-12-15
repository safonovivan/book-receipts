package ru.bookreceipts.app.sync

import android.content.Context
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import ru.bookreceipts.app.data.AutoBackup
import ru.bookreceipts.app.data.BackupManager
import ru.bookreceipts.app.data.ImageStore
import ru.bookreceipts.app.data.PhotoIndex
import ru.bookreceipts.app.data.RecipeDb
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed interface SyncUiState {
    data object Idle : SyncUiState
    data class HostWaiting(
        val address: String,
        val port: Int,
        val code: String,
        val token: String
    ) : SyncUiState
    data class HostConfirm(val deviceName: String, val pairCode: String) : SyncUiState
    data class GuestConfirm(val deviceName: String, val pairCode: String) : SyncUiState
    data class Busy(val message: String) : SyncUiState
    data class Done(val message: String) : SyncUiState
    data class Failed(val message: String) : SyncUiState
    data class Cancelled(val message: String) : SyncUiState
}

enum class SyncRole { NONE, HOST, GUEST }

class SyncController(
    private val context: Context,
    private val db: RecipeDb,
    private val images: ImageStore,
    private val scope: CoroutineScope,
    private val allowAnyInterface: Boolean
) {

    private val photos = PhotoIndex(db, images.directory)

    private val _state = MutableStateFlow<SyncUiState>(SyncUiState.Idle)
    val uiState: StateFlow<SyncUiState> = _state.asStateFlow()

    private var state: SyncUiState
        get() = _state.value
        set(value) {
            _state.value = value
        }

    @Volatile
    var role: SyncRole = SyncRole.NONE
        private set

    val isActive: Boolean
        get() = job?.isActive == true || server?.isRunning == true

    private var server: SyncServer? = null
    private var job: Job? = null
    private var guestSignal: CompletableDeferred<Boolean>? = null

    fun startHost() {
        stop()
        role = SyncRole.HOST
        state = SyncUiState.Busy("Готовим копию…")
        job = scope.launch {
            val backup = withContext(Dispatchers.IO) {
                AutoBackup.backupIfNeeded(context, db, images, AutoBackup.Reason.SYNC)
            }
            warnBackup(backup)
            if (role != SyncRole.HOST) return@launch

            val instance = SyncServer(db, photos, allowAnyInterface) { event ->
                scope.launch(Dispatchers.Main) { handleServerEvent(event) }
            }
            server = instance
            state = SyncUiState.Busy("Открываем сервер…")
            try {
                instance.start()
                SyncService.start(context)
            } catch (t: Throwable) {
                instance.stop()
                server = null
                state = SyncUiState.Failed("Не удалось начать сеанс: ${t.message ?: "нет Wi-Fi"}")
            }
        }
    }

    fun approveHost(allow: Boolean) {
        server?.approve(allow)
        state = if (allow) SyncUiState.Busy("Идёт обмен…") else SyncUiState.Idle
    }

    fun join(address: String, portText: String, secret: String) {
        stop()
        val host = address.trim()
        val port = portText.trim().toIntOrNull()
        val code = secret.trim()

        when {
            host.isBlank() -> {
                state = SyncUiState.Failed("Введите адрес второго телефона")
                return
            }
            port == null || port !in 1..65535 -> {
                state = SyncUiState.Failed("Введите порт, например 51234")
                return
            }
            code.isBlank() -> {
                state = SyncUiState.Failed("Введите код с экрана второго телефона")
                return
            }
        }

        role = SyncRole.GUEST
        job = scope.launch(Dispatchers.Main) {
            val client = SyncClient(host, port, code)
            try {
                state = SyncUiState.Busy("Подключаемся к $host:$port…")
                val nonce = SyncProtocol.randomHex(16)
                val hello = withContext(Dispatchers.IO) {
                    client.hello(
                        clientNonce = nonce,
                        deviceId = db.deviceId(),
                        deviceName = db.meta("device_name").orEmpty(),
                        schemaVersion = RecipeDb.SCHEMA_VERSION
                    )
                }

                if (hello.protocol != SyncProtocol.VERSION) {
                    state = SyncUiState.Failed("Другая версия протокола. Обновите приложение.")
                    return@launch
                }
                if (hello.schemaVersion != RecipeDb.SCHEMA_VERSION) {
                    state = SyncUiState.Failed("Обновите приложение на другом телефоне")
                    return@launch
                }

                val pairCode = SyncProtocol.pairCode(code, hello.libraryId, hello.serverNonce, nonce)
                val signal = CompletableDeferred<Boolean>()
                guestSignal = signal
                state = SyncUiState.GuestConfirm(hello.deviceName, pairCode)

                val matched = withTimeoutOrNull(120_000) { signal.await() } ?: false
                guestSignal = null
                if (!matched) {
                    state = SyncUiState.Failed("Подключение отменено")
                    return@launch
                }

                state = SyncUiState.Busy("Ждём подтверждения на втором телефоне…")
                withContext(Dispatchers.IO) { client.confirm(nonce) }

                state = SyncUiState.Busy("Готовим копию…")
                val backup = withContext(Dispatchers.IO) {
                    AutoBackup.backupIfNeeded(context, db, images, AutoBackup.Reason.SYNC)
                }
                warnBackup(backup)

                state = SyncUiState.Busy("Обмен…")
                Log.d("SyncController", "starting engine")
                val engine = SyncEngine(db, photos, client, hello) { message ->
                    withContext(Dispatchers.Main) { state = SyncUiState.Busy(message) }
                }
                val summary = engine.run()
                Log.d("SyncController", "engine done: $summary")
                withContext(Dispatchers.IO) { client.close() }

                state = SyncUiState.Done(describe(summary))
            } catch (e: SyncException) {
                Log.w("SyncController", "sync failed: ${e.code} ${e.message}")
                state = SyncUiState.Failed(describeError(e))
            } catch (e: ConnectException) {
                state = SyncUiState.Failed("Не удалось подключиться. Оба телефона должны быть в одной Wi-Fi сети")
            } catch (e: SocketTimeoutException) {
                state = SyncUiState.Failed("Второе устройство не отвечает")
            } catch (e: UnknownHostException) {
                state = SyncUiState.Failed("Неверный адрес")
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) {
                    Log.w("SyncController", "sync cancelled", t)
                    throw t
                }
                Log.e("SyncController", "sync error", t)
                state = SyncUiState.Failed("Ошибка: ${t.message ?: "неизвестно"}")
            }
        }
    }

    fun confirmGuest(matched: Boolean) {
        guestSignal?.complete(matched)
    }

    fun libraryName(): String = LibraryName.display(db.meta("library_name"))

    fun renameLibrary(name: String) {
        val normalized = LibraryName.normalize(name) ?: return
        db.putMeta("library_name", normalized)
    }

    fun deviceName(): String = db.meta("device_name").orEmpty().ifBlank { "Телефон" }

    fun lastSyncAt(): Long = db.meta("last_sync_at")?.toLongOrNull() ?: 0L

    fun renameDevice(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        db.putMeta("device_name", trimmed.take(40))
    }

    suspend fun exportBackup(uri: android.net.Uri): Result<Int> = withContext(Dispatchers.IO) {
        BackupManager.export(context, db, images, uri)
    }

    fun reset() {
        stop()
        state = SyncUiState.Idle
    }

    fun cancel(message: String = "Сеанс остановлен") {
        stop()
        state = SyncUiState.Cancelled(message)
    }

    fun stop() {
        Log.d("SyncController", "stop() job=${job != null} server=${server != null}")
        job?.cancel()
        job = null
        guestSignal?.complete(false)
        guestSignal = null
        server?.stop()
        server = null
        role = SyncRole.NONE
    }

    private fun handleServerEvent(event: SyncServer.Event) {
        when (event) {
            is SyncServer.Event.Waiting ->
                state = SyncUiState.HostWaiting(event.address, event.port, event.manualCode, event.token)
            is SyncServer.Event.PeerConnected ->
                state = SyncUiState.HostConfirm(event.deviceName, event.code)
            is SyncServer.Event.Active ->
                state = SyncUiState.Busy("Идёт обмен…")
            is SyncServer.Event.Progress ->
                if (state is SyncUiState.Busy) state = SyncUiState.Busy(event.message)
            is SyncServer.Event.Finished ->
                state = SyncUiState.Done(
                    if (event.shoppingSupported) {
                        "Принято рецептов: ${event.recipes}, пунктов: ${event.shopping}"
                    } else {
                        "Принято рецептов: ${event.recipes}"
                    }
                )
            is SyncServer.Event.Failed ->
                state = SyncUiState.Failed(event.message)
        }
    }

    private fun warnBackup(result: AutoBackup.Result) {
        if (result !is AutoBackup.Result.Failed) return
        Log.w("SyncController", "auto backup failed", result.error)
        Toast.makeText(
            context,
            "Автокопия не сделана: ${result.error.message ?: "ошибка"}",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun describe(summary: SyncEngine.Summary): String {        val parts = mutableListOf<String>()
        parts += "Получено: ${summary.pulled}"
        parts += "отправлено: ${summary.pushed}"
        if (summary.photosIn > 0) parts += "фото получено: ${summary.photosIn}"
        if (summary.photosOut > 0) parts += "фото отправлено: ${summary.photosOut}"
        if (summary.conflicts > 0) parts += "конфликтов: ${summary.conflicts}"
        if (summary.shoppingSupported) {
            parts += "закупка: получено ${summary.shoppingPulled}, отправлено ${summary.shoppingPushed}"
        }
        if (!summary.converged) parts += "по рецептам остались расхождения, повторите"
        if (summary.shoppingSupported && !summary.shoppingConverged) {
            parts += "по закупке остались расхождения, повторите"
        }
        return parts.joinToString(", ").replaceFirstChar { it.uppercase() }
    }

    private fun describeError(e: SyncException): String = when (e.code) {
        "unauthorized" -> "Код не подошёл. Проверьте цифры на втором телефоне"
        "not_confirmed" -> "Второе устройство не подтвердило подключение"
        "schema_mismatch" -> "Разные версии приложения. Обновите оба телефона"
        "photo_not_found" -> "На втором телефоне не хватает фото"
        "session_closed" -> "Сессия закрыта. Попробуйте ещё раз"
        "busy" -> "Второе устройство уже занято синхронизацией"
        else -> "Ошибка: ${e.message ?: e.code}"
    }
}
