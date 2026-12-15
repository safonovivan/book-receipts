package ru.bookreceipts.app.update

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Checking(val manual: Boolean) : UpdateState
    data class UpToDate(val checkedAt: Long) : UpdateState
    data class Available(val release: UpdateRelease, val manual: Boolean) : UpdateState
    data class Downloading(
        val release: UpdateRelease,
        val bytes: Long,
        val total: Long
    ) : UpdateState

    data class Ready(val release: UpdateRelease, val file: File) : UpdateState
    data class Failed(val message: String, val manual: Boolean) : UpdateState
}

class UpdateManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var job: Job? = null

    private fun currentVersionName(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    }.getOrDefault("0.0.0")

    private fun userAgent(): String = "BookReceipts/${currentVersionName()}"

    fun autoCheckIfDue() {
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        if (System.currentTimeMillis() - last < DAY_MS) return
        check(manual = false)
    }

    fun check(manual: Boolean) {
        val current = _state.value
        if (current is UpdateState.Checking || current is UpdateState.Downloading) return
        job?.cancel()
        job = scope.launch {
            _state.value = UpdateState.Checking(manual)
            val version = currentVersionName()
            val result = withContext(Dispatchers.IO) {
                UpdateChecker.check(version, userAgent())
            }
            prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            _state.value = when (result) {
                is UpdateCheck.Available -> UpdateState.Available(result.release, manual)
                UpdateCheck.UpToDate -> UpdateState.UpToDate(System.currentTimeMillis())
                is UpdateCheck.Failure -> UpdateState.Failed(result.message, manual)
            }
        }
    }

    fun download(release: UpdateRelease) {
        val current = _state.value
        if (current is UpdateState.Checking || current is UpdateState.Downloading) return
        job?.cancel()
        job = scope.launch {
            _state.value = UpdateState.Downloading(release, 0L, release.apkSize)
            val dir = File(context.cacheDir, "updates")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    dir.listFiles()?.forEach { file ->
                        if (file.isFile) file.delete()
                    }
                    val file = UpdateDownloader.download(release, dir, userAgent()) { bytes, total ->
                        scope.launch {
                            if (_state.value is UpdateState.Downloading) {
                                _state.value = UpdateState.Downloading(release, bytes, total)
                            }
                        }
                    }
                    val error = ApkVerifier.verify(context, file)
                    if (error != null) {
                        file.delete()
                        throw UpdateException(error)
                    }
                    file
                }
            }
            _state.value = result.fold(
                onSuccess = { UpdateState.Ready(release, it) },
                onFailure = {
                    UpdateState.Failed(
                        it.message ?: "Не удалось скачать обновление",
                        manual = true
                    )
                }
            )
        }
    }

    companion object {
        private const val KEY_LAST_CHECK = "update_last_check_at"
        private const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
