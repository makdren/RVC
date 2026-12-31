package app.rvc.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.rvc.ui.components.DialogAction
import app.rvc.ui.components.RvcActionButton
import app.rvc.ui.components.RvcDialog
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcType
import com.google.zxing.BarcodeFormat
import com.google.zxing.DecodeHintType
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.CameraPreview
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import com.journeyapps.barcodescanner.camera.CameraSettings

@Composable
fun QrScannerDialog(onResult: (String) -> Unit, onImage: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var allowed by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    RvcDialog("Сканировать QR-код", onDismiss, dismiss = DialogAction("Закрыть", onClick = onDismiss)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (allowed) {
                Text("Поместите QR-код целиком в рамку", style = RvcType.bodyMedium)
                CameraPreviewPane(onResult)
                Text("Подходит QR-код подписки или код передачи с другого устройства RVC.", color = Rvc.colors.textSecondary)
            } else {
                Text("Разрешите доступ к камере или выберите сохранённое изображение QR-кода.",
                    color = Rvc.colors.textSecondary)
                RvcActionButton("Разрешить камеру", Modifier.fillMaxWidth()) { permission.launch(Manifest.permission.CAMERA) }
            }
            RvcActionButton("QR из изображения", Modifier.fillMaxWidth(), primary = false, onClick = onImage)
        }
    }
}

@Composable
private fun CameraPreviewPane(onResult: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestResult by rememberUpdatedState(onResult)
    val hasFlash = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH) }
    var attempt by remember { mutableIntStateOf(0) }
    key(attempt) {
        var ready by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var torch by remember { mutableStateOf(false) }
        val camera = remember(context) {
            DecoratedBarcodeView(context).apply {
                decoderFactory = DefaultDecoderFactory(
                    listOf(BarcodeFormat.QR_CODE),
                    mapOf(
                        DecodeHintType.TRY_HARDER to true,
                        DecodeHintType.ALSO_INVERTED to true,
                    ),
                    null,
                    0,
                )
                barcodeView.marginFraction = 0.05
                barcodeView.cameraSettings = CameraSettings().apply {
                    focusMode = CameraSettings.FocusMode.CONTINUOUS
                    isAutoFocusEnabled = true
                    isMeteringEnabled = true
                    isExposureEnabled = true
                }
                setStatusText("")
                barcodeView.addStateListener(object : CameraPreview.StateListener {
                    override fun previewStarted() { ready = true }
                    override fun previewStopped() { ready = false }
                    override fun cameraError(error: Exception) { failed = true }
                    override fun previewSized() = Unit
                    override fun cameraClosed() = Unit
                })
                decodeSingle(object : BarcodeCallback {
                    override fun barcodeResult(result: BarcodeResult) {
                        pause()
                        latestResult(result.text)
                    }
                })
            }
        }
        DisposableEffect(lifecycle, camera) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) camera.resume()
                if (event == Lifecycle.Event.ON_PAUSE) {
                    if (torch) camera.setTorchOff()
                    torch = false
                    camera.pause()
                }
            }
            // Добавление наблюдателя доставляет текущее состояние, включая ON_RESUME.
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer); camera.pause() }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.fillMaxWidth().heightIn(max = 340.dp).aspectRatio(1.1f)
                    .clip(RoundedCornerShape(20.dp)).background(Color(0xFF101119)),
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(factory = { camera }, modifier = Modifier.fillMaxSize())
                if (failed) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Камера недоступна", color = Color.White)
                        RvcActionButton("Повторить") { attempt++ }
                    }
                } else if (!ready) {
                    CircularProgressIndicator(Modifier.size(26.dp), color = Color.White, strokeWidth = 2.dp)
                }
            }
            if (hasFlash) {
                RvcActionButton(
                    if (torch) "Выключить фонарик" else "Включить фонарик",
                    Modifier.align(Alignment.End),
                    primary = false,
                    enabled = ready && !failed,
                ) {
                    torch = !torch
                    if (torch) camera.setTorchOn() else camera.setTorchOff()
                }
            }
        }
    }
}
