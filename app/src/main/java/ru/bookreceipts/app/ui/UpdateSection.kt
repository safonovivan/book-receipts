package ru.bookreceipts.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import ru.bookreceipts.app.update.UpdateManager
import ru.bookreceipts.app.update.UpdateRelease
import ru.bookreceipts.app.update.UpdateState
import java.io.File
import java.util.Locale

@Composable
fun UpdateSection(
    manager: UpdateManager,
    versionName: String
) {
    val state by manager.state.collectAsState()
    val context = LocalContext.current
    var showPermissionDialog by remember { mutableStateOf(false) }
    var installError by remember { mutableStateOf<String?>(null) }
    var installRequested by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val current = manager.state.value
        if (current is UpdateState.Ready && canRequestPackageInstalls(context)) {
            installError = launchInstaller(context, current.file)
        }
    }

    fun tryInstall(ready: UpdateState.Ready) {
        if (canRequestPackageInstalls(context)) {
            installError = launchInstaller(context, ready.file)
        } else {
            showPermissionDialog = true
        }
    }

    LaunchedEffect(state) {
        val current = state
        if (installRequested && current is UpdateState.Ready) {
            installRequested = false
            tryInstall(current)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Обновления", style = MaterialTheme.typography.titleLarge)
        Text(
            "Проверка новых версий на GitHub. Текущая версия: $versionName.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
        Spacer(Modifier.height(12.dp))

        when (val current = state) {
            UpdateState.Idle -> Unit

            is UpdateState.Checking -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        "Проверяем обновления…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 10.dp)
                    )
                }
            }

            is UpdateState.UpToDate -> {
                Text(
                    "Установлена последняя версия.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            is UpdateState.Available -> {
                Text(
                    "Доступна версия ${current.release.version}",
                    style = MaterialTheme.typography.titleMedium
                )
                if (current.release.name.isNotBlank()) {
                    Text(
                        current.release.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        installError = null
                        installRequested = true
                        manager.download(current.release)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface
                    )
                ) {
                    Text("Скачать и установить", fontWeight = FontWeight.Bold)
                }
                if (current.release.htmlUrl.startsWith("https://")) {
                    TextButton(
                        onClick = { openReleasePage(context, current.release.htmlUrl) },
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Text("Открыть релиз на GitHub", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            is UpdateState.Downloading -> {
                val total = current.total
                if (total > 0) {
                    val fraction = (current.bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                val sizeText = if (total > 0) {
                    "${formatMegabytes(current.bytes)} из ${formatMegabytes(total)} МБ"
                } else {
                    formatMegabytes(current.bytes) + " МБ"
                }
                Text(
                    "Скачиваем обновление… $sizeText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            is UpdateState.Ready -> {
                Text(
                    "Версия ${current.release.version} скачана и проверена.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        installError = null
                        tryInstall(current)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("Установить", fontWeight = FontWeight.Bold)
                }
            }

            is UpdateState.Failed -> {
                Text(
                    current.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        if (state !is UpdateState.Checking && state !is UpdateState.Downloading) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    installError = null
                    installRequested = false
                    manager.check(manual = true)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Проверить обновления", color = MaterialTheme.colorScheme.onSurface)
            }
        }

        installError?.let { error ->
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }

    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            title = { Text("Разрешить установку") },
            text = {
                Text(
                    "Android требует разрешить установку обновлений из этого приложения. " +
                        "Откройте настройки и включите «Разрешить из этого источника»."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPermissionDialog = false
                        val intent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { permissionLauncher.launch(intent) }
                            .onFailure { installError = "Не удалось открыть настройки разрешения" }
                    }
                ) {
                    Text("Открыть настройки", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionDialog = false }) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
internal fun AutoUpdateDialog(
    manager: UpdateManager,
    release: UpdateRelease,
    state: UpdateState,
    onStartDownload: (UpdateRelease) -> Unit,
    onDismiss: () -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    var showPermissionDialog by remember(release.version) { mutableStateOf(false) }
    var installError by remember(release.version) { mutableStateOf<String?>(null) }
    var installerLaunched by remember(release.version) { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val current = manager.state.value
        if (current is UpdateState.Ready && canRequestPackageInstalls(context)) {
            val error = launchInstaller(context, current.file)
            if (error == null) {
                installerLaunched = true
                onFinished()
            } else {
                installError = error
            }
        }
    }

    fun tryInstall(ready: UpdateState.Ready) {
        if (installerLaunched) return
        if (canRequestPackageInstalls(context)) {
            val error = launchInstaller(context, ready.file)
            if (error == null) {
                installerLaunched = true
                onFinished()
            } else {
                installError = error
            }
        } else {
            showPermissionDialog = true
        }
    }

    LaunchedEffect(state) {
        val current = state
        if (current is UpdateState.Ready && current.release.version == release.version) {
            tryInstall(current)
        }
    }

    when (state) {
        is UpdateState.Available -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Доступно обновление ${release.version}") },
                text = { Text("Вышла новая версия приложения. Скачать и установить сейчас?") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            installError = null
                            installerLaunched = false
                            onStartDownload(release)
                        }
                    ) {
                        Text("Скачать и установить", color = MaterialTheme.colorScheme.primary)
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Позже", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            )
        }

        is UpdateState.Downloading -> {
            val total = state.total
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Загрузка обновления ${release.version}") },
                text = {
                    Column {
                        if (total > 0) {
                            val fraction = (state.bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { fraction },
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        val sizeText = if (total > 0) {
                            "${formatMegabytes(state.bytes)} из ${formatMegabytes(total)} МБ"
                        } else {
                            formatMegabytes(state.bytes) + " МБ"
                        }
                        Text(
                            "Скачиваем обновление… $sizeText",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Скрыть", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            )
        }

        is UpdateState.Ready -> {
            val ready = state
            val canInstall = canRequestPackageInstalls(context)
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Обновление ${release.version}") },
                text = {
                    Text(
                        text = when {
                            installError != null -> installError.orEmpty()
                            canInstall -> "Скачано и проверено. Открываем установщик…"
                            else -> "Скачано и проверено. Нужно разрешение на установку из этого приложения."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (installError != null) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    if (!canInstall) {
                        TextButton(onClick = { showPermissionDialog = true }) {
                            Text("Разрешить", color = MaterialTheme.colorScheme.primary)
                        }
                    } else if (installError != null) {
                        TextButton(onClick = { tryInstall(ready) }) {
                            Text("Повторить", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Позже", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            )
        }

        is UpdateState.Failed -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Не удалось скачать обновление") },
                text = {
                    Text(
                        state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            installError = null
                            installerLaunched = false
                            manager.download(release)
                        }
                    ) {
                        Text("Повторить", color = MaterialTheme.colorScheme.primary)
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Позже", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            )
        }

        else -> Unit
    }

    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            title = { Text("Разрешить установку") },
            text = {
                Text(
                    "Android требует разрешить установку обновлений из этого приложения. " +
                        "Откройте настройки и включите «Разрешить из этого источника»."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPermissionDialog = false
                        val intent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { permissionLauncher.launch(intent) }
                            .onFailure { installError = "Не удалось открыть настройки разрешения" }
                    }
                ) {
                    Text("Открыть настройки", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionDialog = false }) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

private fun canRequestPackageInstalls(context: Context): Boolean =
    context.packageManager.canRequestPackageInstalls()

private fun launchInstaller(context: Context, file: File): String? {
    if (!file.exists()) return "Файл обновления не найден"
    return try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        null
    } catch (t: Throwable) {
        "Не удалось открыть установщик: ${t.message ?: "ошибка"}"
    }
}

private fun openReleasePage(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun formatMegabytes(bytes: Long): String =
    String.format(Locale("ru"), "%.1f", bytes / (1024.0 * 1024.0))
