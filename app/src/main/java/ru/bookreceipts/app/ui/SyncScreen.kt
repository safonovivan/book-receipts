package ru.bookreceipts.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import ru.bookreceipts.app.sync.LibraryName
import ru.bookreceipts.app.sync.QrCodec
import ru.bookreceipts.app.sync.ScannedInvite
import ru.bookreceipts.app.sync.SyncController
import ru.bookreceipts.app.sync.SyncInvite
import ru.bookreceipts.app.sync.SyncRole
import ru.bookreceipts.app.sync.SyncUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MODE_MENU = "menu"
private const val MODE_HOST = "host"
private const val MODE_GUEST = "guest"

@Composable
fun SyncScreen(controller: SyncController, onBack: () -> Unit) {
    var mode by remember { mutableStateOf(modeFor(controller)) }
    var scanning by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var renamingLibrary by remember { mutableStateOf(false) }
    var newLibraryName by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var backupDialog by remember { mutableStateOf(false) }
    var pendingRole by remember { mutableStateOf(MODE_HOST) }
    var backupBusy by remember { mutableStateOf(false) }
    var backupDone by remember { mutableStateOf(false) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    val state by controller.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val libraryName = remember(state, refresh) { controller.libraryName() }
    val deviceName = remember(state, refresh) { controller.deviceName() }
    val lastSync = remember(state, refresh) { controller.lastSyncAt() }

    var notificationsGranted by remember { mutableStateOf(notificationsAllowed(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        notificationsGranted = notificationsAllowed(context)
        mode = MODE_HOST
        controller.startHost()
    }

    val startHosting: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 && !notificationsGranted) {
            runCatching { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        } else {
            mode = MODE_HOST
            controller.startHost()
        }
    }

    val beginGuest: () -> Unit = {
        controller.reset()
        mode = MODE_GUEST
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            backupBusy = true
            scope.launch {
                val result = controller.exportBackup(uri)
                backupBusy = false
                backupDone = result.isSuccess
                backupMessage = result.fold(
                    onSuccess = { "Копия сохранена. Рецептов: $it" },
                    onFailure = { "Не получилось сохранить копию: ${it.message}" }
                )
            }
        }
    }

    val askBackup: (String) -> Boolean = { role ->
        if (controller.lastSyncAt() == 0L) {
            pendingRole = role
            backupDone = false
            backupMessage = null
            backupDialog = true
            true
        } else {
            false
        }
    }

    val backupName = remember {
        "book-receipts-before-sync-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".zip"
    }

    val leave: () -> Unit = {
        controller.reset()
        onBack()
    }

    BackHandler {
        when {
            scanning -> scanning = false
            controller.isActive -> confirmStop = true
            else -> leave()
        }
    }

    if (scanning) {
        QrScanScreen(
            onScanned = { scanned ->
                scanning = false
                when (scanned) {
                    is ScannedInvite.Sync -> {
                        val invite = scanned.invite
                        controller.join(invite.host, invite.port.toString(), invite.token)
                    }
                    is ScannedInvite.Share -> {
                        Toast.makeText(
                            context,
                            "Это QR «Поделиться». Откройте Настройки → Получить рецепты по QR",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onCancel = { scanning = false }
        )
        return
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { if (controller.isActive) confirmStop = true else leave() }
                ) {
                    Text("‹ Назад", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
            }

            Text("Синхронизация", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Два телефона в одной Wi-Fi сети. Без интернета и аккаунтов.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
            Spacer(Modifier.height(20.dp))

            when (mode) {
                MODE_MENU -> MenuPanel(
                    libraryName = libraryName,
                    deviceName = deviceName,
                    lastSync = formatSyncTime(lastSync),
                    onRenameLibrary = {
                        newLibraryName = libraryName
                        renamingLibrary = true
                    },
                    onRename = {
                        newName = deviceName
                        renaming = true
                    },
                    onHost = { if (!askBackup(MODE_HOST)) startHosting() },
                    onGuest = { if (!askBackup(MODE_GUEST)) beginGuest() }
                )

                MODE_HOST -> HostPanel(
                    state = state,
                    showNotificationHint = !notificationsGranted,
                    onApprove = { allow -> controller.approveHost(allow) },
                    onStop = {
                        controller.cancel()
                        mode = MODE_MENU
                    },
                    onDone = {
                        controller.reset()
                        mode = MODE_MENU
                    }
                )

                else -> GuestPanel(
                    state = state,
                    onJoin = { address, port, secret -> controller.join(address, port, secret) },
                    onConfirm = { matched -> controller.confirmGuest(matched) },
                    onScan = { scanning = true },
                    onStop = {
                        controller.cancel()
                        mode = MODE_MENU
                    },
                    onDone = {
                        controller.reset()
                        mode = MODE_MENU
                    }
                )
            }

            Spacer(Modifier.height(32.dp))
        }
    }

    if (backupDialog) {
        AlertDialog(
            onDismissRequest = { if (!backupBusy) backupDialog = false },
            title = { Text("Сначала копия книги") },
            text = {
                Column {
                    Text(
                        "Это первый обмен с другим телефоном. Сохраните копию книги: " +
                            "если что-то пойдёт не так, рецепты можно будет вернуть.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    backupMessage?.let { text ->
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (backupDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                    if (backupBusy) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 12.dp)
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                "Сохраняем…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !backupBusy,
                    onClick = {
                        if (backupDone) {
                            backupDialog = false
                            if (pendingRole == MODE_HOST) startHosting() else beginGuest()
                        } else {
                            runCatching { exportLauncher.launch(backupName) }
                        }
                    }
                ) {
                    Text(
                        if (backupDone) "Продолжить" else "Сохранить копию",
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !backupBusy,
                    onClick = {
                        backupDialog = false
                        if (!backupDone) {
                            if (pendingRole == MODE_HOST) startHosting() else beginGuest()
                        }
                    }
                ) {
                    Text(if (backupDone) "Отмена" else "Без копии", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Имя устройства") },
            text = {
                Column {
                    Text(
                        "Так вас увидит второй телефон на экране подтверждения.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(40) },
                        label = { Text("Например, «Мама» или «Кухня»") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        controller.renameDevice(newName)
                        refresh++
                        renaming = false
                    }
                ) {
                    Text("Сохранить", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { renaming = false }) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (renamingLibrary) {
        AlertDialog(
            onDismissRequest = { renamingLibrary = false },
            title = { Text("Название книги") },
            text = {
                Column {
                    Text(
                        "Название показывается только на этом телефоне.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newLibraryName,
                        onValueChange = { newLibraryName = it.take(LibraryName.MAX_LENGTH) },
                        label = { Text("Например, «Наши рецепты»") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newLibraryName.isNotBlank(),
                    onClick = {
                        controller.renameLibrary(newLibraryName)
                        refresh++
                        renamingLibrary = false
                    }
                ) {
                    Text("Сохранить", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingLibrary = false }) {
                    Text("Отмена", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Остановить сеанс?") },
            text = {
                Text(
                    "Второй телефон потеряет подключение. Уже принятые рецепты и пункты закупки " +
                        "останутся в книге. Обмен можно начать заново."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmStop = false
                        controller.cancel()
                        mode = MODE_MENU
                    }
                ) {
                    Text("Остановить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmStop = false }) {
                    Text("Продолжить обмен", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

private fun modeFor(controller: SyncController): String = when (controller.role) {
    SyncRole.HOST -> MODE_HOST
    SyncRole.GUEST -> MODE_GUEST
    SyncRole.NONE -> MODE_MENU
}

private fun notificationsAllowed(context: android.content.Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED

@Composable
private fun MenuPanel(
    libraryName: String,
    deviceName: String,
    lastSync: String,
    onRenameLibrary: () -> Unit,
    onRename: () -> Unit,
    onHost: () -> Unit,
    onGuest: () -> Unit
) {
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Книга", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    libraryName,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            TextButton(onClick = onRenameLibrary) {
                Text("Изменить", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Это устройство", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    deviceName,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            TextButton(onClick = onRename) {
                Text("Изменить", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outline)
        InfoLine("Последняя синхронизация", lastSync)
    }
    Spacer(Modifier.height(14.dp))
    SectionCard {
        Text("Как это работает", style = MaterialTheme.typography.titleMedium)
        Text(
            "Один телефон открывает сеанс и показывает код. Второй вводит адрес и код. " +
                "Затем оба сверяют четыре цифры и подтверждают обмен.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
    Spacer(Modifier.height(14.dp))
    Button(
        onClick = onHost,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        Text("Открыть для второго телефона", fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(10.dp))
    OutlinedButton(
        onClick = onGuest,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Text("Подключиться к телефону", color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun HostPanel(
    state: SyncUiState,
    showNotificationHint: Boolean,
    onApprove: (Boolean) -> Unit,
    onStop: () -> Unit,
    onDone: () -> Unit
) {
    if (showNotificationHint) {
        Text(
            "Уведомления выключены. Сеанс будет работать, но прогресс не покажется " +
                "на заблокированном экране.",
            style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(bottom = 12.dp)
        )
    }

    when (state) {
        is SyncUiState.HostWaiting -> {
            var manual by remember { mutableStateOf(false) }
            val invite = remember(state.address, state.port, state.token) {
                SyncInvite(state.address, state.port, state.token, "").toUri()
            }
            SectionCard {
                Text("QR-код для подключения", style = MaterialTheme.typography.titleMedium)
                Text(
                    "На втором телефоне: «Подключиться к телефону» → «Сканировать QR»",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = QrPaper,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    QrImage(
                        text = invite,
                        size = 720,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .padding(10.dp)
                    )
                }
                TextButton(onClick = { manual = !manual }) {
                    Text(
                        if (manual) "Скрыть ручной код" else "Камера не читает? Ручной код",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                if (manual) {
                    Text(
                        "${state.address}:${state.port}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Код подключения",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                    BigCode(state.code)
                    Text(
                        "Введите адрес, порт и этот код на втором телефоне",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text("Ждём подключения…", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp))
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Отменить", color = MaterialTheme.colorScheme.onSurface)
            }
        }

        is SyncUiState.HostConfirm -> {
            SectionCard {
                Text("Подключается", style = MaterialTheme.typography.titleMedium)
                Text(state.deviceName, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
                HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outline)
                Text("Код на двух экранах должен совпасть", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BigCode(state.pairCode)
                Text(
                    "Если цифры разные — это чужое устройство, нажмите «Отклонить»",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onApprove(true) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
            ) {
                Text("Разрешить", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { onApprove(false) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Отклонить", color = MaterialTheme.colorScheme.onSurface)
            }
        }

        is SyncUiState.Busy -> BusyBlock(state.message, onCancel = onStop)
        is SyncUiState.Done -> ResultBlock(state.message, onDone)
        is SyncUiState.Failed -> ResultBlock(state.message, onDone, isError = true)
        is SyncUiState.Cancelled -> ResultBlock(state.message, onDone, title = "Сеанс остановлен")
        else -> BusyBlock("Подготовка…")
    }
}

@Composable
private fun GuestPanel(
    state: SyncUiState,
    onJoin: (String, String, String) -> Unit,
    onConfirm: (Boolean) -> Unit,
    onScan: () -> Unit,
    onStop: () -> Unit,
    onDone: () -> Unit
) {
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }

    when (state) {
        is SyncUiState.GuestConfirm -> {
            SectionCard {
                Text("Подключаемся к", style = MaterialTheme.typography.titleMedium)
                Text(state.deviceName, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
                HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outline)
                Text("Код на двух экранах должен совпасть", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BigCode(state.pairCode)
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onConfirm(true) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
            ) {
                Text("Код совпадает", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { onConfirm(false) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Отмена", color = MaterialTheme.colorScheme.onSurface)
            }
        }

        is SyncUiState.Busy -> BusyBlock(state.message, onCancel = onStop)
        is SyncUiState.Done -> ResultBlock(state.message, onDone)
        is SyncUiState.Cancelled -> ResultBlock(state.message, onDone, title = "Сеанс остановлен")
        is SyncUiState.Failed -> {
            Text(
                state.message,
                style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            GuestForm(host, port, secret, { host = it }, { port = it }, { secret = it }, onJoin, onScan)
        }

        else -> GuestForm(host, port, secret, { host = it }, { port = it }, { secret = it }, onJoin, onScan)
    }
}

@Composable
private fun GuestForm(
    host: String,
    port: String,
    secret: String,
    onHost: (String) -> Unit,
    onPort: (String) -> Unit,
    onSecret: (String) -> Unit,
    onJoin: (String, String, String) -> Unit,
    onScan: () -> Unit
) {
    Button(
        onClick = onScan,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface
        )
    ) {
        Text("Сканировать QR", fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(10.dp))
    Text(
        "Или введите адрес, порт и код вручную",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(12.dp))
    OutlinedTextField(
        value = host,
        onValueChange = onHost,
        label = { Text("Адрес, например 192.168.1.42") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
    )
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = port,
        onValueChange = { value -> onPort(value.filter { it.isDigit() }) },
        label = { Text("Порт") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = secret,
        onValueChange = { value -> onSecret(value.filter { it.isLetterOrDigit() }) },
        label = { Text("Код с экрана второго телефона") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
    )
    Spacer(Modifier.height(18.dp))
    Button(
        onClick = { onJoin(host, port, secret) },
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
    ) {
        Text("Подключиться", fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BusyBlock(message: String, onCancel: (() -> Unit)? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
        }
        if (onCancel != null) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Остановить", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun ResultBlock(
    message: String,
    onDone: () -> Unit,
    isError: Boolean = false,
    title: String? = null
) {
    SectionCard {
        Text(
            title ?: if (isError) "Не получилось" else "Готово",
            style = MaterialTheme.typography.titleMedium,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        Text(
            message,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
    Spacer(Modifier.height(16.dp))
    Button(
        onClick = onDone,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
    ) {
        Text("Готово", fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun QrImage(text: String, size: Int, modifier: Modifier) {
    val bitmap = remember(text, size) {
        val matrix = QrCodec.encode(text, size)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "QR-код для подключения",
        modifier = modifier
    )
}

@Composable
private fun BigCode(code: String) {
    Text(
        code,
        fontSize = 44.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 8.sp,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    )
}