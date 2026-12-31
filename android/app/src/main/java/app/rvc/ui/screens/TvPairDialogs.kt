package app.rvc.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rvc.core.DiscoveredPeer
import app.rvc.core.ImportData
import app.rvc.core.LanAddresses
import app.rvc.core.PeerTransfer
import app.rvc.core.PeerTransferException
import app.rvc.core.PeerTransferPayload
import app.rvc.core.TransferItem
import app.rvc.net.TvPairOffer
import app.rvc.net.deviceDisplayName
import app.rvc.net.lanDatagramSocketFactory
import app.rvc.net.lanSocketFactory
import app.rvc.net.localLanAddress
import app.rvc.net.toCore
import app.rvc.ui.LocalTvInterface
import app.rvc.ui.MainViewModel
import app.rvc.ui.components.*
import app.rvc.ui.copySensitive
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TvReceiveDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val tv = LocalTvInterface.current
    var receiver by remember { mutableStateOf<PeerTransfer.Receiver?>(null) }
    var bitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var incoming by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("Подготовка защищённой передачи…") }
    var retry by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    fun newCode() {
        val old = receiver
        refreshing = bitmap != null
        old?.close()
        attempt++
    }

    LaunchedEffect(attempt) {
        val myAttempt = attempt
        retry = false
        if (bitmap == null) status = "Подготовка защищённой передачи…"
        var created: PeerTransfer.Receiver? = null
        val result = try {
            withContext(Dispatchers.IO) {
                runCatching {
                    val address = localLanAddress(context)
                        ?: LanAddresses.findLocalIpv4()
                        ?: error("Подключите устройства к одной сети Wi-Fi или LAN")
                    PeerTransfer.Receiver(
                        address = address,
                        deviceName = deviceDisplayName(),
                        platform = if (tv) "tv" else "android",
                        enableDiscovery = true,
                    ).also { created = it }
                }
            }
        } catch (cancelled: CancellationException) {
            created?.close()
            throw cancelled
        }
        val session = result.getOrElse {
            if (myAttempt == attempt) {
                receiver = null
                refreshing = false
                bitmap = null
                status = app.rvc.core.UserMessage.readable(it.message ?: "Не удалось открыть передачу")
                retry = true
            }
            return@LaunchedEffect
        }
        if (myAttempt != attempt) {
            session.close()
            return@LaunchedEffect
        }
        try {
            val qr = withContext(Dispatchers.Default) {
                val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
                    PeerTransfer.uri(session.offer),
                    com.google.zxing.BarcodeFormat.QR_CODE,
                    400,
                    400,
                )
                android.graphics.Bitmap.createBitmap(400, 400, android.graphics.Bitmap.Config.ARGB_8888).apply {
                    val pixels = IntArray(400 * 400) { index ->
                        if (matrix[index % 400, index / 400]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                    }
                    setPixels(pixels, 0, 400, 0, 0, 400, 400)
                }
            }
            if (myAttempt != attempt) return@LaunchedEffect
            receiver = session
            bitmap = qr
            refreshing = false
            val received = withContext(Dispatchers.IO) { session.receive() }
            if (myAttempt != attempt) return@LaunchedEffect
            incoming = received
            if (received == null) {
                receiver = null
                status = if (session.remainingSeconds == 0L) "Срок действия кода истёк." else "Сеанс передачи завершён."
                retry = true
                bitmap = null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (myAttempt == attempt) {
                receiver = null
                refreshing = false
                status = "Передача остановлена."
                retry = true
                bitmap = null
            }
        } finally {
            if (receiver === session && myAttempt == attempt) receiver = null
            session.close()
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && incoming == null) {
                val old = receiver
                receiver = null
                old?.close()
                status = "Передача остановлена."
                retry = true
                bitmap = null
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            val old = receiver
            receiver = null
            old?.close()
            lifecycle.removeObserver(observer)
        }
    }

    val code = bitmap
    val transfer = incoming
    val bundle = remember(transfer) { transfer?.let(PeerTransferPayload::decode) }
    val c = Rvc.colors
    val focus = remember { FocusRequester() }
    val focusPrimary = retry || bundle != null
    val compact = LocalConfiguration.current.screenHeightDp < 460
    val title = when {
        bundle == null -> if (tv) "Добавить подписку на TV" else "Принять подписку"
        bundle.items.size == 1 -> "Подписка получена"
        else -> "Получены подписки (${bundle.items.size})"
    }

    RvcDialog(title, onDismiss = onDismiss, maxWidth = 736.dp) {
        when {
            bundle != null -> {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        bundle.sender?.let { "От устройства: $it" } ?: "Подтвердите добавление на этом устройстве.",
                        style = RvcType.body,
                        color = c.textSecondary,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        bundle.items.forEach { item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.fill)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    PeerTransferPayload.displayLabel(item),
                                    style = RvcType.bodyMedium,
                                    color = c.text,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.hidden) {
                                    Icon(Icons.Rounded.Lock, "Ссылка скрыта", Modifier.size(16.dp), tint = c.textSecondary)
                                }
                            }
                        }
                    }
                }
            }
            code != null -> receiver?.let { session ->
                TvPairCode(code, session, compact, tv, refreshing)
                if (!tv) {
                    Spacer(Modifier.height(10.dp))
                    RvcActionButton("Копировать код передачи", Modifier.fillMaxWidth(), primary = false, accent = true, enabled = !refreshing) {
                        copySensitive(context, "Код передачи", PeerTransfer.uri(session.offer))
                        vm.toast("Код передачи скопирован")
                    }
                }
            }
            else -> Row(
                Modifier.padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!retry) CircularProgressIndicator(Modifier.size(20.dp), color = c.accent, strokeWidth = 2.dp)
                Text(status, style = RvcType.body, color = c.textSecondary)
            }
        }

        HorizontalDivider(
            Modifier.padding(top = if (compact) 6.dp else 14.dp, bottom = if (compact) 6.dp else 10.dp),
            color = c.separator,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            RvcActionButton(
                if (bundle == null) "Закрыть" else "Отклонить",
                modifier = if (focusPrimary) Modifier else Modifier.focusRequester(focus),
                primary = false,
                onClick = onDismiss,
            )
            if (bundle != null) {
                RvcActionButton("Добавить", Modifier.focusRequester(focus)) {
                    vm.importTransferBundle(bundle)
                    onDismiss()
                }
            } else if (code != null || retry) {
                RvcActionButton(
                    if (refreshing) "Обновление…" else "Новый код",
                    modifier = if (retry) Modifier.focusRequester(focus) else Modifier,
                    primary = retry,
                    enabled = !refreshing,
                    onClick = ::newCode,
                )
            }
        }
        LaunchedEffect(focusPrimary, code != null) {
            if (tv) focus.requestFocus()
        }
    }
}

@Composable
private fun TvPairCode(code: android.graphics.Bitmap, session: PeerTransfer.Receiver, compact: Boolean, tv: Boolean, refreshing: Boolean = false) {
    val c = Rvc.colors
    val qrSize = if (compact) 136.dp else 212.dp
    val painter = remember(code) { BitmapPainter(code.asImageBitmap(), filterQuality = FilterQuality.None) }
    val qr: @Composable () -> Unit = {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
        ) {
            Image(
                painter,
                "QR-код для передачи подписки",
                Modifier.size(qrSize).graphicsLayer { alpha = if (refreshing) 0.5f else 1f }.background(Color.White, RoundedCornerShape(18.dp)).padding(if (compact) 6.dp else 10.dp),
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.accent.copy(alpha = 0.14f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    "Код: ${PeerTransfer.formatPin(session.pin)}",
                    style = RvcType.headline.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
                    color = c.accent,
                )
            }
            TvPairCountdown(session, compact)
        }
    }
    val steps: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp)) {
            TvPairStep("1", "Одна сеть Wi-Fi или LAN", "Оба устройства должны быть в одной локальной сети.", compact)
            TvPairStep(
                "2",
                if (tv) "С телефона или ПК" else "Отсканируйте или выберите устройство",
                "Откройте RVC на отправителе: на телефоне отсканируйте QR или выберите это устройство и введите 6-значный код.",
                compact,
            )
            TvPairStep("3", "Подтвердите добавление", "Данные передаются напрямую и зашифрованы.", compact)
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().background(c.fill, RoundedCornerShape(20.dp)).padding(if (compact) 8.dp else 16.dp),
    ) {
        if (maxWidth >= 484.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                qr()
                Box(Modifier.weight(1f)) { steps() }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                qr()
                steps()
            }
        }
    }
}

@Composable
private fun TvPairCountdown(session: PeerTransfer.Receiver, compact: Boolean) {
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
        Text(
            if (compact) "Осталось $time" else "Код действует ещё $time",
            style = if (compact) RvcType.caption else RvcType.bodyMedium,
            color = c.textSecondary,
        )
    }
}

@Composable
private fun TvPairStep(number: String, title: String, text: String, compact: Boolean) {
    val c = Rvc.colors
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(if (compact) 24.dp else 28.dp).background(c.accent.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, style = RvcType.bodyMedium.copy(lineHeight = 15.sp), color = c.accent)
        }
        Column(Modifier.padding(top = if (compact) 1.dp else 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = if (compact) RvcType.bodyMedium else RvcType.headline, color = c.text)
            Text(text, style = if (compact) RvcType.caption else RvcType.body, color = c.textSecondary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvSendDialog(
    vm: MainViewModel,
    initialOffer: TvPairOffer? = null,
    preselectIds: Set<String>? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val tv = LocalTvInterface.current
    val subscriptions by vm.store.subscriptions.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val c = Rvc.colors

    var activeOffer by remember(initialOffer) { mutableStateOf(initialOffer?.toCore()) }
    var useManual by remember { mutableStateOf(subscriptions.isEmpty()) }
    var manualText by remember { mutableStateOf("") }
    var selectedIds by remember(preselectIds) {
        mutableStateOf(
            when {
                preselectIds != null && preselectIds.isNotEmpty() -> preselectIds.intersect(subscriptions.map { it.id }.toSet())
                subscriptions.size == 1 -> setOf(subscriptions.first().id)
                else -> subscriptions.map { it.id }.toSet()
            },
        )
    }
    var peers by remember { mutableStateOf<List<DiscoveredPeer>>(emptyList()) }
    var selectedPeer by remember { mutableStateOf<DiscoveredPeer?>(null) }
    var pinInput by remember { mutableStateOf("") }
    var scanningQr by remember { mutableStateOf(false) }
    var readingQrImage by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }

    val qrImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            readingQrImage = true
            val result = withContext(Dispatchers.IO) { runCatching { decodeQrFromImageUri(context, uri) } }
            readingQrImage = false
            result.onSuccess { text ->
                val parsed = PeerTransfer.offer(text.trim())
                if (parsed != null) {
                    activeOffer = parsed
                    selectedPeer = null
                    pinInput = ""
                } else {
                    vm.toast("В изображении не найден код передачи RVC")
                }
            }.onFailure {
                vm.toast("QR-код не найден или изображение не удалось прочитать")
            }
        }
    }

    fun openQrImage() {
        runCatching { qrImageLauncher.launch(arrayOf("image/*")) }
            .onFailure { vm.toast("На устройстве нет приложения для выбора файлов") }
    }

    LaunchedEffect(activeOffer == null, sent) {
        if (activeOffer != null || sent) return@LaunchedEffect
        val scanner = PeerTransfer.DiscoveryScanner(datagramSocketFactory = lanDatagramSocketFactory(context))
        try {
            withContext(Dispatchers.IO) {
                scanner.poll { list ->
                    scope.launch(Dispatchers.Main) {
                        peers = list
                        val currentId = selectedPeer?.id
                        if (currentId != null && list.none { it.id == currentId }) {
                            selectedPeer = null
                            pinInput = ""
                        } else if (currentId == null && list.size == 1) {
                            selectedPeer = list.first()
                        }
                    }
                }
            }
        } finally {
            scanner.close()
        }
    }

    if (scanningQr) {
        QrScannerDialog(
            onResult = { scanned ->
                scanningQr = false
                val parsed = PeerTransfer.offer(scanned.trim())
                if (parsed != null) {
                    activeOffer = parsed
                    selectedPeer = null
                    pinInput = ""
                } else {
                    vm.toast("Нужен QR-код передачи с другого устройства RVC")
                }
            },
            onImage = {
                scanningQr = false
                openQrImage()
            },
            onDismiss = { scanningQr = false },
        )
        return
    }

    val itemsToSend: List<TransferItem> = remember(useManual, manualText, selectedIds, subscriptions) {
        if (useManual) {
            val trimmed = manualText.trim()
            if (ImportData.parse(trimmed) != null) listOf(TransferItem(trimmed)) else emptyList()
        } else {
            subscriptions.filter { it.id in selectedIds }.map { sub ->
                TransferItem(
                    text = sub.url,
                    title = sub.title,
                    name = sub.name,
                    hidden = sub.isUrlHidden,
                )
            }
        }
    }

    val singleShareableUrl: String? = remember(useManual, selectedIds, subscriptions) {
        if (!useManual && selectedIds.size == 1) {
            subscriptions.firstOrNull { it.id in selectedIds && !it.isUrlHidden }?.url
        } else {
            null
        }
    }

    val readyToSend = !busy && itemsToSend.isNotEmpty() &&
        (activeOffer != null || (selectedPeer != null && pinInput.filter { it in '0'..'9' }.length == 6))

    RvcDialog(
        "Отправить подписку",
        onDismiss = { if (!busy) onDismiss() },
        text = if (sent) "Отправлено. Подтвердите добавление на принимающем устройстве." else null,
        confirm = if (sent) {
            DialogAction("Готово") { onDismiss() }
        } else {
            DialogAction(if (busy) "Отправка…" else "Отправить", enabled = readyToSend) {
                busy = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val factory = lanSocketFactory(context)
                            val offer = activeOffer ?: PeerTransfer.authenticateWithPin(selectedPeer!!, pinInput, factory)
                            val preferLegacy = selectedPeer?.v2 == false || (activeOffer != null && itemsToSend.size == 1 && !itemsToSend[0].hidden)
                            PeerTransfer.sendBundle(
                                offer = offer,
                                items = itemsToSend,
                                sender = deviceDisplayName(),
                                preferLegacySingle = preferLegacy,
                                socketFactory = factory,
                            )
                        }
                    }
                    busy = false
                    result.onSuccess { sent = true }
                        .onFailure { e ->
                            val msg = (e as? PeerTransferException)?.message
                                ?: "Не удалось отправить. Проверьте сеть и код на принимающем устройстве"
                            vm.toast(msg)
                        }
                }
            }
        },
        dismiss = if (!sent) DialogAction("Отмена", enabled = !busy) { onDismiss() } else null,
    ) {
        if (!sent) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (subscriptions.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Что отправить", style = RvcType.headline, color = c.text)
                        if (!useManual && subscriptions.size > 1) {
                            val allSelected = selectedIds.size == subscriptions.size
                            Text(
                                if (allSelected) "Снять выбор" else "Выбрать все",
                                style = RvcType.caption,
                                color = c.accent,
                                modifier = Modifier.clickable(enabled = !busy) {
                                    selectedIds = if (allSelected) emptySet() else subscriptions.map { it.id }.toSet()
                                },
                            )
                        }
                    }
                    if (!useManual) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            subscriptions.forEach { sub ->
                                val checked = sub.id in selectedIds
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (checked) c.accent.copy(alpha = 0.14f) else c.fill)
                                        .border(
                                            1.dp,
                                            if (checked) c.accent.copy(alpha = 0.45f) else Color.Transparent,
                                            RoundedCornerShape(14.dp),
                                        )
                                        .clickable(enabled = !busy) {
                                            selectedIds = if (checked) selectedIds - sub.id else selectedIds + sub.id
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                        null,
                                        Modifier.size(20.dp),
                                        tint = if (checked) c.accent else c.textTertiary,
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(sub.title, style = RvcType.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (sub.isUrlHidden) "Ссылка скрыта провайдером" else "${sub.nodeCount} серв.",
                                            style = RvcType.caption,
                                            color = c.textSecondary,
                                        )
                                    }
                                    if (sub.isUrlHidden) {
                                        Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp), tint = c.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }

                if (useManual || subscriptions.isEmpty()) {
                    RvcTextField(
                        manualText,
                        { if (it.length <= 64_000) manualText = it },
                        placeholder = "https://… или конфигурация",
                        singleLine = false,
                        maxLines = 3,
                    )
                    RvcActionButton("Вставить ссылку", primary = false, accent = true, enabled = !busy) {
                        val value = clipboard.getText()?.text.orEmpty()
                        if (value.length <= 64_000) manualText = value.trim() else vm.toast("Слишком большой текст")
                    }
                }

                if (subscriptions.isNotEmpty()) {
                    Text(
                        if (useManual) "Выбрать из моих подписок" else "Отправить другую ссылку",
                        style = RvcType.caption,
                        color = c.accent,
                        modifier = Modifier.clickable(enabled = !busy) { useManual = !useManual },
                    )
                }

                HorizontalDivider(color = c.separator)
                Text("Куда отправить", style = RvcType.headline, color = c.text)

                val offer = activeOffer
                if (offer != null) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.connected.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = c.connected)
                        Column(Modifier.weight(1f)) {
                            Text("Получатель подключён", style = RvcType.bodyMedium, color = c.text)
                            Text("${offer.host}:${offer.port}", style = RvcType.caption, color = c.textSecondary)
                        }
                        Text(
                            "Изменить",
                            style = RvcType.caption,
                            color = c.accent,
                            modifier = Modifier.clickable(enabled = !busy) { activeOffer = null },
                        )
                    }
                } else {
                    if (peers.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = c.accent, strokeWidth = 2.dp)
                            Text(
                                "Поиск устройств RVC в локальной сети…\nОткройте «Принять» на другом устройстве.",
                                style = RvcType.caption,
                                color = c.textSecondary,
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            peers.forEach { peer ->
                                val selected = selectedPeer?.id == peer.id
                                val icon = when (peer.platform) {
                                    "tv" -> Icons.Rounded.Tv
                                    "windows", "linux", "macos" -> Icons.Rounded.Computer
                                    else -> Icons.Rounded.Smartphone
                                }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) c.accent.copy(alpha = 0.14f) else c.fill)
                                        .border(
                                            1.dp,
                                            if (selected) c.accent.copy(alpha = 0.45f) else Color.Transparent,
                                            RoundedCornerShape(14.dp),
                                        )
                                        .clickable(enabled = !busy) {
                                            if (selectedPeer?.id != peer.id) pinInput = ""
                                            selectedPeer = peer
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(icon, null, Modifier.size(20.dp), tint = if (selected) c.accent else c.textSecondary)
                                    Column(Modifier.weight(1f)) {
                                        Text(peer.name, style = RvcType.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(peer.host, style = RvcType.caption, color = c.textSecondary)
                                    }
                                    if (selected) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = c.accent)
                                }
                            }
                        }
                    }

                    if (selectedPeer != null) {
                        RvcTextField(
                            value = pinInput,
                            onValueChange = { raw -> pinInput = raw.filter { it in '0'..'9' }.take(6) },
                            placeholder = "6-значный код с экрана получателя",
                            keyboardType = KeyboardType.Number,
                        )
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!tv) {
                            RvcActionButton("Сканировать QR", primary = false, accent = true, enabled = !busy) { scanningQr = true }
                            RvcActionButton(
                                if (readingQrImage) "Чтение QR…" else "QR из фото",
                                primary = false,
                                enabled = !busy && !readingQrImage,
                                onClick = ::openQrImage,
                            )
                        }
                        RvcActionButton("Вставить код", primary = false, accent = true, enabled = !busy) {
                            val value = clipboard.getText()?.text?.trim().orEmpty()
                            val parsed = PeerTransfer.offer(value)
                            if (parsed != null) {
                                activeOffer = parsed
                                selectedPeer = null
                                pinInput = ""
                            } else {
                                vm.toast("В буфере нет кода передачи rvc://tvpair/…")
                            }
                        }
                    }
                }

                if (!tv && singleShareableUrl != null) {
                    RvcActionButton("Поделиться ссылкой…", Modifier.fillMaxWidth(), primary = false, enabled = !busy) {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, singleShareableUrl)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(intent, "Поделиться подпиской"))
                        }.onFailure {
                            vm.toast("Не удалось открыть меню отправки")
                        }
                    }
                }
            }
        }
    }
}
