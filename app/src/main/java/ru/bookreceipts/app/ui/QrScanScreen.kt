package ru.bookreceipts.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.zxing.MultiFormatReader
import ru.bookreceipts.app.sync.QrCodec
import ru.bookreceipts.app.sync.ScannedInvite
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun QrScanScreen(
    onScanned: (ScannedInvite) -> Unit,
    onCancel: () -> Unit,
    hint: String = "Код появится на экране «Открыть для второго телефона»"
) {
    val view = LocalView.current
    val appScheme = MaterialTheme.colorScheme
    val currentScheme by rememberUpdatedState(appScheme)

    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        applySystemBars(window, view, dark = true, BookDarkColors.background)
    }
    DisposableEffect(Unit) {
        onDispose {
            val window = view.context.findActivity()?.window
            if (window != null) {
                val scheme = currentScheme
                applySystemBars(
                    window,
                    view,
                    dark = scheme.background.luminance() < 0.5f,
                    scheme.background
                )
            }
        }
    }

    MaterialTheme(colorScheme = BookDarkColors) {
        QrScanContent(onScanned = onScanned, onCancel = onCancel, hint = hint)
    }
}

@Composable
private fun QrScanContent(
    onScanned: (ScannedInvite) -> Unit,
    onCancel: () -> Unit,
    hint: String
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var askedOnce by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result ->
        granted = result
    }

    LaunchedEffect(Unit) {
        if (!granted && !askedOnce) {
            askedOnce = true
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if (granted) {
                CameraScanner(onInvite = onScanned, modifier = Modifier.fillMaxSize())
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(50)
                    ) {
                        TextButton(onClick = onCancel) {
                            Text("‹ Назад", color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (granted) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.Transparent,
                            border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(240.dp)
                        ) {}
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (granted) {
                            Text(
                                "Наведите камеру на QR-код на втором телефоне",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.sp,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                hint,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        } else {
                            Text(
                                "Нужно разрешение на камеру",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 16.sp,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "Без камеры QR не прочитать — введите адрес и код вручную",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                            Button(
                                onClick = { launcher.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier
                                    .padding(top = 14.dp)
                                    .width(220.dp)
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Text("Разрешить камеру")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraScanner(onInvite: (ScannedInvite) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = context as? LifecycleOwner
    val executor = remember { Executors.newSingleThreadExecutor() }
    val reader = remember { QrCodec.newReader() }
    val found = remember { AtomicBoolean(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    val provider = try {
                        providerFuture.get()
                    } catch (t: Throwable) {
                        Log.e("QrScan", "camera provider failed", t)
                        error = "Камера недоступна"
                        return@addListener
                    }
                    val owner = lifecycleOwner ?: return@addListener
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { image ->
                        if (found.get()) {
                            image.close()
                            return@setAnalyzer
                        }
                        val invite = try {
                            decodeInvite(reader, image)
                        } catch (t: Throwable) {
                            Log.w("QrScan", "decode failed", t)
                            null
                        } finally {
                            image.close()
                        }
                        if (invite != null && found.compareAndSet(false, true)) {
                            previewView.post { onInvite(invite) }
                        }
                    }
                    try {
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            owner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis
                        )
                    } catch (t: Throwable) {
                        Log.e("QrScan", "bind failed", t)
                        error = "Не удалось включить камеру"
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )

        error?.let {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                Text(
                    it,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        }
    }
}

private fun decodeInvite(reader: MultiFormatReader, image: ImageProxy): ScannedInvite? {
    val plane = image.planes.firstOrNull() ?: return null
    val width = image.width
    val height = image.height
    if (width <= 0 || height <= 0) return null

    val data = QrCodec.copyPlane(
        buffer = plane.buffer,
        width = width,
        height = height,
        rowStride = plane.rowStride,
        pixelStride = plane.pixelStride
    )

    val text = QrCodec.decode(reader, data, width, height) ?: return null
    return ScannedInvite.parse(text)
}