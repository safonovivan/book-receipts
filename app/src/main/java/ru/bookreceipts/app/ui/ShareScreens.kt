package ru.bookreceipts.app.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.bookreceipts.app.sync.QrCodec
import ru.bookreceipts.app.sync.ScannedInvite
import ru.bookreceipts.app.sync.ShareController
import ru.bookreceipts.app.sync.ShareInvite
import ru.bookreceipts.app.sync.ShareUiState

@Composable
fun ShareScanScreen(
    onShareInvite: (ShareInvite) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    QrScanScreen(
        onScanned = { scanned ->
            when (scanned) {
                is ScannedInvite.Share -> onShareInvite(scanned.invite)
                is ScannedInvite.Sync -> {
                    Toast.makeText(
                        context,
                        "Это QR для полной синхронизации. Нажмите «Синхронизировать с телефоном».",
                        Toast.LENGTH_LONG
                    ).show()
                    onCancel()
                }
            }
        },
        onCancel = onCancel,
        hint = "Код появится на экране «Поделиться по QR»"
    )
}

@Composable
fun ShareSendScreen(
    titles: List<String>,
    controller: ShareController,
    onFinish: () -> Unit
) {
    val state by controller.uiState.collectAsState()
    var confirmStop by remember { mutableStateOf(false) }
    val view = LocalView.current

    DisposableEffect(Unit) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    val leave: () -> Unit = {
        controller.reset()
        onFinish()
    }
    val isInProgress = state is ShareUiState.HostWaiting ||
        state is ShareUiState.HostConfirm ||
        state is ShareUiState.Busy

    BackHandler {
        if (isInProgress) confirmStop = true else leave()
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
                TextButton(onClick = { if (isInProgress) confirmStop = true else leave() }) {
                    Text("‹ Назад", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                Text("Поделиться по QR", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(64.dp))
            }
            Spacer(Modifier.height(14.dp))

            Text(
                if (titles.size == 1) "Рецепт: ${titles.first()}"
                else "Выбрано рецептов: ${titles.size}",
                style = MaterialTheme.typography.bodyLarge
            )
            if (titles.size in 2..5) {
                Text(
                    titles.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            } else if (titles.size > 5) {
                Text(
                    titles.take(5).joinToString(" · ") + " и ещё ${titles.size - 5}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(Modifier.height(16.dp))

            when (val s = state) {
                is ShareUiState.HostWaiting -> {
                    val invite = remember(s.address, s.port, s.token) {
                        ShareInvite(s.address, s.port, s.token, "").toUri()
                    }
                    ShareSectionCard {
                        Text("QR-код для получения", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "На втором телефоне: Настройки → Получить рецепты по QR",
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
                            ShareQrImage(
                                text = invite,
                                size = 720,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .padding(10.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            "Ждём сканирование…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    ShareOutlinedButton("Остановить") { confirmStop = true }
                }

                is ShareUiState.HostConfirm -> {
                    ShareSectionCard {
                        Text("Подключается", style = MaterialTheme.typography.titleMedium)
                        Text(
                            s.deviceName,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        HorizontalDivider(
                            Modifier.padding(vertical = 14.dp),
                            color = MaterialTheme.colorScheme.outline
                        )
                        Text(
                            "Код на двух экранах должен совпасть",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        ShareBigCode(s.pairCode)
                        Text(
                            "Если цифры разные — это чужое устройство, нажмите «Отклонить»",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    SharePrimaryButton("Разрешить") { controller.approveHost(true) }
                    Spacer(Modifier.height(10.dp))
                    ShareOutlinedButton("Отклонить") { controller.approveHost(false) }
                }

                is ShareUiState.Busy -> {
                    ShareBusyBlock(s.message, onCancel = { controller.cancel() })
                }

                is ShareUiState.Done -> {
                    ShareResultBlock(s.message, onDone = leave)
                }

                is ShareUiState.Failed -> {
                    ShareResultBlock(s.message, onDone = leave, isError = true)
                }

                is ShareUiState.Cancelled -> {
                    ShareResultBlock(s.message, onDone = leave, title = "Сеанс остановлен")
                }

                ShareUiState.Idle -> {
                    ShareBusyBlock("Подготовка…")
                }

                is ShareUiState.GuestConfirm -> {
                    ShareBusyBlock("Подключение…")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Остановить сеанс?") },
            text = { Text("QR-код перестанет действовать, получатель не сможет забрать рецепты.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmStop = false
                        leave()
                    }
                ) {
                    Text("Остановить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmStop = false }) {
                    Text("Продолжить", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
fun ShareReceiveScreen(
    controller: ShareController,
    onFinish: (openBook: Boolean) -> Unit
) {
    val state by controller.uiState.collectAsState()

    val leaveToSettings: () -> Unit = {
        controller.stop()
        onFinish(false)
    }

    BackHandler { leaveToSettings() }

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
                TextButton(onClick = leaveToSettings) {
                    Text("‹ Назад", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                Text("Получение рецептов", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(64.dp))
            }
            Spacer(Modifier.height(14.dp))

            when (val s = state) {
                is ShareUiState.GuestConfirm -> {
                    ShareSectionCard {
                        Text("Отправитель", style = MaterialTheme.typography.titleMedium)
                        Text(
                            s.deviceName,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        HorizontalDivider(
                            Modifier.padding(vertical = 14.dp),
                            color = MaterialTheme.colorScheme.outline
                        )
                        Text(
                            "Код на двух экранах должен совпасть",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        ShareBigCode(s.pairCode)
                        Text(
                            "Если цифры совпали, нажмите «Совпадает», затем «Разрешить» на телефоне отправителя",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    SharePrimaryButton("Совпадает") { controller.confirmGuest(true) }
                    Spacer(Modifier.height(10.dp))
                    ShareOutlinedButton("Отмена") {
                        controller.confirmGuest(false)
                        leaveToSettings()
                    }
                }

                is ShareUiState.Busy -> {
                    ShareBusyBlock(s.message, onCancel = leaveToSettings)
                }

                is ShareUiState.Done -> {
                    ShareSectionCard {
                        Text(
                            "Готово",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            s.message,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    SharePrimaryButton("Открыть книгу") {
                        controller.reset()
                        onFinish(true)
                    }
                    Spacer(Modifier.height(10.dp))
                    ShareOutlinedButton("В настройки") {
                        controller.reset()
                        onFinish(false)
                    }
                }

                is ShareUiState.Failed -> {
                    ShareResultBlock(
                        message = s.message,
                        onDone = leaveToSettings,
                        isError = true,
                        doneLabel = "Закрыть"
                    )
                }

                is ShareUiState.Cancelled -> {
                    ShareResultBlock(
                        message = s.message,
                        onDone = leaveToSettings,
                        title = "Получение остановлено",
                        doneLabel = "Закрыть"
                    )
                }

                ShareUiState.Idle -> ShareBusyBlock("Подключение…")
                is ShareUiState.HostWaiting,
                is ShareUiState.HostConfirm -> ShareBusyBlock("Подключение…")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ShareSectionCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun ShareQrImage(text: String, size: Int, modifier: Modifier) {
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
        contentDescription = "QR-код для получения рецептов",
        modifier = modifier
    )
}

@Composable
private fun ShareBigCode(code: String) {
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

@Composable
private fun SharePrimaryButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        Text(label, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ShareOutlinedButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ShareBusyBlock(message: String, onCancel: (() -> Unit)? = null) {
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
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Text(
                message,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        if (onCancel != null) {
            Spacer(Modifier.height(16.dp))
            ShareOutlinedButton("Остановить", onCancel)
        }
    }
}

@Composable
private fun ShareResultBlock(
    message: String,
    onDone: () -> Unit,
    isError: Boolean = false,
    title: String? = null,
    doneLabel: String = "Готово"
) {
    ShareSectionCard {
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
    SharePrimaryButton(doneLabel, onDone)
}
