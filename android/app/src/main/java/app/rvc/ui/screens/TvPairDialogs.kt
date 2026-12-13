package app.rvc.ui.screens

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rvc.core.ImportData
import app.rvc.net.TvPairing
import app.rvc.net.TvPairOffer
import app.rvc.ui.MainViewModel
import app.rvc.ui.components.*
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address

@Composable
fun TvReceiveDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var receiver by remember { mutableStateOf<TvPairing.Receiver?>(null) }
    var bitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var incoming by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("Подготовка защищённой передачи…") }
    var retry by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    fun newCode() {
        receiver?.close()
        bitmap = null
        attempt++
    }
    LaunchedEffect(attempt) {
        retry = false
        status = "Подготовка защищённой передачи…"
        val result = try { withContext(Dispatchers.IO) { runCatching {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val address = manager.allNetworks.asSequence().filter { network ->
                val caps = manager.getNetworkCapabilities(network)
                caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) == true &&
                    (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            }.flatMap { manager.getLinkProperties(it)?.linkAddresses.orEmpty().asSequence() }
                .map { it.address }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }
                ?: error("Подключите телевизор и телефон к одной сети Wi-Fi или LAN")
            TvPairing.Receiver(address).also { receiver = it }
        } } } catch (cancelled: kotlinx.coroutines.CancellationException) {
            receiver?.close()
            throw cancelled
        }
        result.onFailure {
            status = app.rvc.core.UserMessage.readable(it.message ?: "Не удалось открыть передачу")
            retry = true
        }
        val session = result.getOrNull() ?: return@LaunchedEffect
        receiver = session
        try {
            bitmap = withContext(Dispatchers.Default) {
                val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(TvPairing.uri(session.offer),
                    com.google.zxing.BarcodeFormat.QR_CODE, 400, 400)
                android.graphics.Bitmap.createBitmap(400, 400, android.graphics.Bitmap.Config.ARGB_8888).apply {
                    val pixels = IntArray(400 * 400) { index -> if (matrix[index % 400, index / 400]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
                    setPixels(pixels, 0, 400, 0, 0, 400, 400)
                }
            }
            incoming = withContext(Dispatchers.IO) { session.receive() }
            if (incoming == null) {
                status = if (session.remainingSeconds == 0L) "Срок действия кода истёк."
                    else "Сеанс передачи завершён."
                retry = true
                bitmap = null
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status = "Передача остановлена."
            retry = true
            bitmap = null
        } finally { session.close() }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                receiver?.close()
                status = "Передача остановлена."
                retry = true
                bitmap = null
            }
        }
        lifecycle.addObserver(observer)
        onDispose { receiver?.close(); lifecycle.removeObserver(observer) }
    }
    val code = bitmap
    val transfer = incoming
    val c = Rvc.colors
    val focus = remember { FocusRequester() }
    val focusPrimary = retry || transfer != null
    val compact = LocalConfiguration.current.screenHeightDp < 460
    RvcDialog(
        if (transfer == null) "Добавить подписку с телефона" else "Подписка получена",
        onDismiss = onDismiss,
        maxWidth = 736.dp,
    ) {
        when {
            transfer != null -> {
                val source = (ImportData.parse(transfer) as? app.rvc.core.DeepLink.AddSubscription)?.url
                    ?.let { runCatching { java.net.URI(it).host }.getOrNull() }
                Text("Подтвердите добавление на этом телевизоре.", style = RvcType.body, color = c.textSecondary)
                Text(source ?: "Получена конфигурация", Modifier.padding(top = 8.dp), style = RvcType.headline)
            }
            code != null -> receiver?.let { TvPairCode(code, it, compact) }
            else -> Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!retry) CircularProgressIndicator(Modifier.size(20.dp), color = c.accent, strokeWidth = 2.dp)
                Text(status, style = RvcType.body, color = c.textSecondary)
            }
        }

        HorizontalDivider(Modifier.padding(
            top = if (compact) 6.dp else 16.dp,
            bottom = if (compact) 6.dp else 12.dp,
        ), color = c.separator)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            RvcActionButton(
                if (transfer == null) "Закрыть" else "Отклонить",
                modifier = if (focusPrimary) Modifier else Modifier.focusRequester(focus),
                primary = false,
                onClick = onDismiss,
            )
            if (transfer != null) {
                RvcActionButton("Добавить", Modifier.focusRequester(focus)) {
                    vm.importText(transfer)
                    onDismiss()
                }
            } else if (code != null || retry) {
                RvcActionButton("Новый QR-код",
                    modifier = if (retry) Modifier.focusRequester(focus) else Modifier,
                    primary = retry, onClick = ::newCode)
            }
        }
        LaunchedEffect(focusPrimary, code != null) { focus.requestFocus() }
    }
}

@Composable
private fun TvPairCode(code: android.graphics.Bitmap, session: TvPairing.Receiver, compact: Boolean) {
    val c = Rvc.colors
    val qrSize = if (compact) 142.dp else 236.dp
    val painter = remember(code) { BitmapPainter(code.asImageBitmap(), filterQuality = FilterQuality.None) }
    val qr: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)) {
            Image(painter, "QR-код для передачи подписки",
                Modifier.size(qrSize).background(Color.White, RoundedCornerShape(20.dp)).padding(if (compact) 6.dp else 10.dp))
            TvPairCountdown(session, compact)
        }
    }
    val steps: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp)) {
            TvPairStep("1", "Подключите устройства к одной сети", "Подойдёт Wi-Fi или Ethernet.", compact)
            TvPairStep("2", "Отсканируйте QR-код", "На телефоне откройте RVC → «+» → «Сканировать QR».", compact)
            TvPairStep("3", "Отправьте подписку", "Выберите подписку на телефоне и подтвердите её добавление на TV.", compact)
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()
        .background(c.fill, RoundedCornerShape(20.dp)).padding(if (compact) 8.dp else 18.dp)) {
        if (maxWidth >= 484.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                qr()
                Box(Modifier.weight(1f)) { steps() }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                qr()
                steps()
            }
        }
    }
}

@Composable
private fun TvPairCountdown(session: TvPairing.Receiver, compact: Boolean) {
    val c = Rvc.colors
    var remaining by remember(session) { mutableLongStateOf(session.remainingSeconds) }
    LaunchedEffect(session) {
        while (remaining > 0L) {
            delay(1_000)
            remaining = session.remainingSeconds
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Rounded.Schedule, null, Modifier.size(16.dp), tint = c.textSecondary)
        val time = "${remaining / 60}:${(remaining % 60).toString().padStart(2, '0')}"
        Text(if (compact) "Осталось $time" else "Код действует ещё $time",
            style = if (compact) RvcType.caption else RvcType.bodyMedium, color = c.textSecondary)
    }
}

@Composable
private fun TvPairStep(number: String, title: String, text: String, compact: Boolean) {
    val c = Rvc.colors
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(if (compact) 24.dp else 30.dp).background(c.accent.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center) {
            Text(number, style = RvcType.bodyMedium, color = c.accent)
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = if (compact) RvcType.bodyMedium else RvcType.headline, color = c.text)
            Text(text, style = if (compact) RvcType.caption else RvcType.body, color = c.textSecondary)
        }
    }
}

@Composable
fun TvSendDialog(vm: MainViewModel, offer: TvPairOffer) {
    val subscriptions by vm.store.subscriptions.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    RvcDialog(
        "Отправить подписку на TV",
        onDismiss = { if (!busy) vm.pendingTvPair = null },
        text = if (sent) "Отправлено. Теперь подтвердите добавление на телевизоре."
            else "Вставьте ссылку провайдера. Проверьте, что QR-код открыт на вашем телевизоре.",
        confirm = if (sent) DialogAction("Готово") { vm.pendingTvPair = null }
            else DialogAction(if (busy) "Отправка…" else "Отправить", enabled = !busy && ImportData.parse(text) != null) {
                busy = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) { runCatching { TvPairing.send(offer, text.trim()) } }
                    busy = false
                    result.onSuccess { sent = true }
                        .onFailure { vm.toast("Не удалось отправить. Подключите устройства к одной сети и откройте новый код на TV") }
                }
            },
        dismiss = if (!sent) DialogAction("Отмена", enabled = !busy) { vm.pendingTvPair = null } else null,
    ) {
        if (!sent) {
            RvcTextField(text, { if (it.length <= 64_000) text = it }, placeholder = "https://…", singleLine = false)
            RvcActionButton("Вставить ссылку", primary = false, enabled = !busy) {
                val value = clipboard.getText()?.text.orEmpty()
                if (value.length <= 64_000) text = value.trim() else vm.toast("Слишком большой текст")
            }
            if (subscriptions.isNotEmpty()) {
                Text("Или выберите подписку из RVC", style = RvcType.body, color = Rvc.colors.textSecondary)
                subscriptions.take(8).forEach { sub ->
                    RvcActionButton(sub.title, primary = false, enabled = !busy, modifier = Modifier.fillMaxWidth()) { text = sub.url }
                }
            }
        }
    }
}
