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
import ru.bookreceipts.app.data.ImageStore
import ru.bookreceipts.app.data.PhotoIndex
import ru.bookreceipts.app.data.RecipeDb
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed interface ShareUiState {
    data object Idle : ShareUiState
    data class HostWaiting(
        val address: String,
        val port: Int,
        val code: String,
        val token: String
    ) : ShareUiState
    data class HostConfirm(val deviceName: String, val pairCode: String) : ShareUiState
    data class GuestConfirm(val deviceName: String, val pairCode: String) : ShareUiState
    data class Busy(val message: String) : ShareUiState
    data class Done(val message: String) : ShareUiState
    data class Failed(val message: String) : ShareUiState
    data class Cancelled(val message: String) : ShareUiState
}

enum class ShareRole { NONE, HOST, GUEST }

class ShareController(
    private val context: Context,
    private val db: RecipeDb,
    private val images: ImageStore,
    private val scope: CoroutineScope,
    private val allowAnyInterface: Boolean
) {

    private val photos = PhotoIndex(db, images.directory)

    private val _state = MutableStateFlow<ShareUiState>(ShareUiState.Idle)
    val uiState: StateFlow<ShareUiState> = _state.asStateFlow()

    private var state: ShareUiState
        get() = _state.value
        set(value) {
            _state.value = value
        }

    @Volatile
    var role: ShareRole = ShareRole.NONE
        private set

    val isActive: Boolean
        get() = job?.isActive == true || server?.isRunning == true

    private var server: SyncServer? = null
    private var job: Job? = null
    private var guestSignal: CompletableDeferred<Boolean>? = null

    fun startHost(uids: List<String>) {
        stop()
        val selected = uids.filter { it.isNotBlank() }.distinct().toSet()
        if (selected.isEmpty()) {
            state = ShareUiState.Failed("Не выбрано ни одного рецепта")
            return
        }
        role = ShareRole.HOST
        state = ShareUiState.Busy("Готовим QR-код…")
        job = scope.launch {
            val instance = SyncServer(
                db = db,
                photos = photos,
                bindAllInterfaces = allowAnyInterface,
                onEvent = { event ->
                    scope.launch(Dispatchers.Main) { handleServerEvent(event) }
                },
                shareUids = selected
            )
            server = instance
            state = ShareUiState.Busy("Открываем сервер…")
            try {
                instance.start()
            } catch (t: Throwable) {
                instance.stop()
                server = null
                state = ShareUiState.Failed("Не удалось начать сеанс: ${t.message ?: "нет Wi-Fi"}")
            }
        }
    }

    fun approveHost(allow: Boolean) {
        server?.approve(allow)
        state = if (allow) {
            ShareUiState.Busy("Передаём рецепты…")
        } else {
            ShareUiState.Cancelled("Подключение отклонено")
        }
    }

    fun join(invite: ShareInvite) {
        stop()
        role = ShareRole.GUEST
        job = scope.launch(Dispatchers.Main) {
            val client = SyncClient(invite.host, invite.port, invite.token)
            try {
                state = ShareUiState.Busy("Подключаемся к ${invite.host}:${invite.port}…")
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
                    state = ShareUiState.Failed("Другая версия протокола. Обновите приложение.")
                    return@launch
                }
                if (hello.schemaVersion != RecipeDb.SCHEMA_VERSION) {
                    state = ShareUiState.Failed("Обновите приложение на другом телефоне")
                    return@launch
                }
                if (SyncProtocol.FEATURE_SHARE !in hello.features) {
                    state = ShareUiState.Failed(
                        "Это не QR для «Поделиться». Обновите приложение на обоих телефонах."
                    )
                    return@launch
                }

                val pairCode = SyncProtocol.pairCode(invite.token, hello.libraryId, hello.serverNonce, nonce)
                val signal = CompletableDeferred<Boolean>()
                guestSignal = signal
                state = ShareUiState.GuestConfirm(hello.deviceName, pairCode)

                val matched = withTimeoutOrNull(120_000) { signal.await() } ?: false
                guestSignal = null
                if (!matched) {
                    state = ShareUiState.Failed("Подключение отменено")
                    return@launch
                }

                state = ShareUiState.Busy("Ждём подтверждения на телефоне отправителя…")
                withContext(Dispatchers.IO) { client.confirm(nonce) }

                state = ShareUiState.Busy("Готовим копию…")
                val backup = withContext(Dispatchers.IO) {
                    AutoBackup.backupIfNeeded(context, db, images, AutoBackup.Reason.SYNC)
                }
                warnBackup(backup)

                state = ShareUiState.Busy("Получаем рецепты…")
                val summary = ShareReceiver.receive(db, photos, client) { message ->
                    scope.launch(Dispatchers.Main) {
                        if (role == ShareRole.GUEST && state is ShareUiState.Busy) {
                            state = ShareUiState.Busy(message)
                        }
                    }
                }
                withContext(Dispatchers.IO) { client.close() }
                state = ShareUiState.Done(summary.describe())
            } catch (e: SyncException) {
                Log.w("ShareController", "share failed: ${e.code} ${e.message}")
                state = ShareUiState.Failed(describeError(e))
            } catch (e: ConnectException) {
                state = ShareUiState.Failed(
                    "Не удалось подключиться. Оба телефона должны быть в одной Wi-Fi сети"
                )
            } catch (e: SocketTimeoutException) {
                state = ShareUiState.Failed("Второе устройство не отвечает")
            } catch (e: UnknownHostException) {
                state = ShareUiState.Failed("Неверный адрес")
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) {
                    Log.w("ShareController", "share cancelled", t)
                    throw t
                }
                Log.e("ShareController", "share error", t)
                state = ShareUiState.Failed("Ошибка: ${t.message ?: "неизвестно"}")
            }
        }
    }

    fun confirmGuest(matched: Boolean) {
        guestSignal?.complete(matched)
    }

    fun reset() {
        stop()
        state = ShareUiState.Idle
    }

    fun cancel(message: String = "Сеанс остановлен") {
        stop()
        state = ShareUiState.Cancelled(message)
    }

    fun stop() {
        job?.cancel()
        job = null
        guestSignal?.complete(false)
        guestSignal = null
        server?.stop()
        server = null
        role = ShareRole.NONE
    }

    private fun handleServerEvent(event: SyncServer.Event) {
        when (event) {
            is SyncServer.Event.Waiting ->
                state = ShareUiState.HostWaiting(event.address, event.port, event.manualCode, event.token)
            is SyncServer.Event.PeerConnected ->
                state = ShareUiState.HostConfirm(event.deviceName, event.code)
            is SyncServer.Event.Active ->
                state = ShareUiState.Busy("Передаём рецепты…")
            is SyncServer.Event.Progress ->
                if (state is ShareUiState.Busy) state = ShareUiState.Busy(event.message)
            is SyncServer.Event.Finished -> {
                server?.stop()
                server = null
                state = ShareUiState.Done("Передано рецептов: ${event.recipes}")
            }
            is SyncServer.Event.Failed -> {
                server?.stop()
                server = null
                state = ShareUiState.Failed(event.message)
            }
        }
    }

    private fun warnBackup(result: AutoBackup.Result) {
        if (result !is AutoBackup.Result.Failed) return
        Log.w("ShareController", "auto backup failed", result.error)
        Toast.makeText(
            context,
            "Автокопия не сделана: ${result.error.message ?: "ошибка"}",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun describeError(e: SyncException): String = when (e.code) {
        "unauthorized" -> "Код не подошёл. Попробуйте ещё раз"
        "not_confirmed" -> "Отправитель не подтвердил подключение"
        "schema_mismatch" -> "Разные версии приложения. Обновите оба телефона"
        "photo_not_found" -> "На телефоне отправителя не хватает фото"
        "session_closed" -> "Сессия закрыта. Попробуйте ещё раз"
        "busy" -> "Отправитель уже занят другим сеансом"
        "forbidden" -> "В режиме «Поделиться» это недоступно"
        else -> "Ошибка: ${e.message ?: e.code}"
    }
}
