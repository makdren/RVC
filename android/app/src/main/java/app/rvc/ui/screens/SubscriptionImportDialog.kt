package app.rvc.ui.screens

import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.rvc.ui.MainViewModel
import app.rvc.ui.components.*
import com.google.zxing.*
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Camera/image results are data: always review and explicitly add before importing. */
@Composable
fun SubscriptionImportDialog(vm: MainViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveableImportText()
    var reading by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    fun fill(value: String?) {
        if (value.isNullOrBlank()) vm.toast("Ссылка не найдена")
        else if (value.startsWith("rvc://tvpair/")) {
            vm.handleDeepLink(value)
            if (vm.pendingTvPair != null) vm.showAdd = false
        }
        else if (value.length > 64_000) vm.toast("Слишком большой текст. Добавляйте одну подписку за раз")
        else text = value.trim()
    }
    val image = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            reading = true
            val result = withContext(Dispatchers.IO) { runCatching { decodeQrFromImageUri(context, uri) } }
            reading = false
            result.onSuccess(::fill).onFailure { vm.toast("QR-код не найден или изображение не удалось прочитать") }
        }
    }
    fun openImage() {
        runCatching { image.launch(arrayOf("image/*")) }
            .onFailure { vm.toast("На устройстве нет приложения для выбора файлов") }
    }
    if (scanning) {
        QrScannerDialog(
            onResult = { scanning = false; fill(it) },
            onImage = { scanning = false; openImage() },
            onDismiss = { scanning = false },
        )
        return
    }
    RvcDialog(
        "Добавить подписку или сервер",
        onDismiss = { vm.showAdd = false },
        confirm = DialogAction("Добавить", enabled = text.isNotBlank() && !reading) {
            if (app.rvc.core.ImportData.parse(text) == null) vm.toast("Нужна ссылка на подписку, сервер или конфигурация")
            else { vm.importText(text); vm.showAdd = false }
        },
        dismiss = DialogAction("Отмена") { vm.showAdd = false },
    ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (app.rvc.ui.isTelevision(context))
                    "Вставьте ссылку через клавиатуру приложения Google TV или выберите изображение QR-кода."
                    else "Вставьте ссылку или добавьте QR-код.")
                RvcTextField(text, { if (it.length <= 64_000) text = it },
                    placeholder = "Ссылка или конфигурация", singleLine = false, maxLines = 5)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RvcActionButton("Вставить", primary = false, accent = true) { fill(clipboard.getText()?.text) }
                    if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
                        RvcActionButton("Сканировать QR", primary = false, accent = true, onClick = {
                            scanning = true
                        })
                    }
                }
                RvcActionButton(if (reading) "Чтение QR…" else "QR из изображения", primary = false, enabled = !reading, onClick = ::openImage)
                if (!app.rvc.ui.isTelevision(context)) {
                    RvcActionButton("Принять с другого устройства", primary = false, accent = true) {
                        vm.showAdd = false
                        vm.showReceiveTransfer = true
                    }
                }
                Text("Проверьте данные перед добавлением.")
            }
    }
}

@Composable
private fun rememberSaveableImportText() =
    androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }

internal fun decodeQrFromImageUri(context: android.content.Context, uri: android.net.Uri): String {
    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            check(out.size() + count <= 8 * 1024 * 1024) { "Изображение больше 8 МБ" }
            out.write(buffer, 0, count)
        }
        out.toByteArray()
    } ?: error("Не удалось открыть изображение")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    check(bounds.outWidth > 0 && bounds.outHeight > 0) { "Не удалось прочитать изображение" }
    var sample = 1
    while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
    val bitmap = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: error("Не удалось прочитать изображение")
    return try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        QRCodeReaderResult(pixels, bitmap.width, bitmap.height)
    } finally {
        bitmap.recycle()
    }
}

private fun QRCodeReaderResult(pixels: IntArray, width: Int, height: Int): String {
    val source = RGBLuminanceSource(width, height, pixels)
    val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.ALSO_INVERTED to true)
    val reader = com.google.zxing.qrcode.QRCodeReader()
    return runCatching { reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text }
        .getOrElse { reader.decode(BinaryBitmap(GlobalHistogramBinarizer(source)), hints).text }
}
