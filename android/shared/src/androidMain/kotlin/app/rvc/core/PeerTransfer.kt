package app.rvc.core

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale
import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PairOffer(val host: String, val port: Int, val token: String, val key: String)

@Serializable
data class PairPacket(val key: String, val iv: String, val body: String)

@Serializable
data class DiscoveredPeer(
    val id: String,
    val name: String,
    val platform: String,
    val host: String,
    val port: Int,
    val key: String,
    val v2: Boolean = true,
)

@Serializable
internal data class PinVerifyRequest(val nonce: String, val proof: String)

@Serializable
internal data class PinVerifyResponse(val proof: String, val iv: String, val token: String)

enum class SendErrorKind {
    UNREACHABLE,
    INVALID_PIN,
    TOO_MANY_ATTEMPTS,
    REJECTED_OR_OUTDATED,
}

class PeerTransferException(val kind: SendErrorKind, message: String, cause: Throwable? = null) :
    Exception(message, cause)

object LanAddresses {
    private val EXCLUDED_KEYWORDS = listOf(
        "wintun", "rvc", "tun", "tap", "utun", "wg", "tailscale", "zerotier",
        "docker", "vethernet", "wsl", "hyper-v", "vmware", "vbox", "virtualbox",
        "loopback", "npcap", "hamachi", "radmin",
    )

    private val PREFERRED_KEYWORDS = listOf(
        "wlan", "wi-fi", "wifi", "eth", "en", "беспровод", "ethernet",
    )

    private fun isCandidateInterface(iface: NetworkInterface): Boolean {
        if (!iface.isUp || iface.isLoopback || iface.isPointToPoint || iface.isVirtual) return false
        val name = iface.name.orEmpty().lowercase()
        val display = iface.displayName.orEmpty().lowercase()
        return EXCLUDED_KEYWORDS.none { kw -> name.contains(kw) || display.contains(kw) }
    }

    private fun score(iface: NetworkInterface, addr: Inet4Address): Int {
        var s = 0
        val host = addr.hostAddress.orEmpty()
        if (host.startsWith("192.168.")) s += 10
        else if (host.startsWith("10.")) s += 5
        val name = (iface.name.orEmpty() + " " + iface.displayName.orEmpty()).lowercase()
        if (PREFERRED_KEYWORDS.any { name.contains(it) }) s += 8
        return s
    }

    fun findLocalIpv4(): Inet4Address? {
        val ifaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }.getOrDefault(emptyList())
        return ifaces.asSequence()
            .filter(::isCandidateInterface)
            .flatMap { iface ->
                iface.inetAddresses.toList().asSequence()
                    .filterIsInstance<Inet4Address>()
                    .filter { it.isSiteLocalAddress }
                    .map { iface to it }
            }
            .maxByOrNull { (iface, addr) -> score(iface, addr) }
            ?.second
    }

    fun findBroadcastTargets(): List<InetAddress> {
        val result = linkedSetOf<InetAddress>()
        val ifaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }.getOrDefault(emptyList())
        for (iface in ifaces) {
            if (!isCandidateInterface(iface)) continue
            for (ia in iface.interfaceAddresses) {
                val bcast = ia.broadcast
                if (bcast is Inet4Address) result.add(bcast)
            }
        }
        runCatching { InetAddress.getByName("255.255.255.255") }.getOrNull()?.let { result.add(it) }
        return result.toList()
    }
}

/**
 * Шифрованная передача подписок по локальной сети (ECDH secp256r1 + HKDF-SHA256 + AES-256-GCM).
 * Совместима по формату `rvc://tvpair/...` и `POST /pair/<token>` с предыдущими версиями RVC.
 */
object PeerTransfer {
    const val URI_PREFIX = "rvc://tvpair/"
    const val DISCOVERY_PORT = 47621
    private const val DISCOVERY_PROBE = "{\"rvcDiscover\":1}"
    private val CONTROL_CHARS = Regex("[\\p{Cc}\\p{Cf}]")

    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()

    private fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    private fun decode(text: String): ByteArray = Base64.getUrlDecoder().decode(text)
    private fun sanitizeName(raw: String): String =
        raw.replace(CONTROL_CHARS, " ").trim().take(48).ifBlank { "RVC" }

    fun keyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    fun publicKey(pair: KeyPair): String = encode(pair.public.encoded)

    fun token(): String = encode(ByteArray(32).also(random::nextBytes))

    fun pin(): String = String.format(Locale.US, "%06d", random.nextInt(1_000_000))

    fun formatPin(pin: String): String {
        val d = pin.filter { it in '0'..'9' }
        return if (d.length == 6) "${d.substring(0, 3)} ${d.substring(3)}" else pin
    }

    fun uri(offer: PairOffer): String = URI_PREFIX + encode(json.encodeToString(offer).toByteArray())

    fun offer(uri: String): PairOffer? = runCatching {
        val trimmed = uri.trim()
        require(trimmed.startsWith(URI_PREFIX) && trimmed.length <= 2048)
        json.decodeFromString<PairOffer>(decode(trimmed.removePrefix(URI_PREFIX)).toString(Charsets.UTF_8)).also {
            require(localHost(it.host) && it.port in 1024..65535)
            require(decode(it.token).size == 32)
            validateEcKey(it.key)
        }
    }.getOrNull()

    private fun validateEcKey(keyBase64: String) {
        val bytes = decode(keyBase64)
        require(bytes.size in 64..256)
        val ecKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes)) as ECPublicKey
        require(ecKey.params.curve.field.fieldSize == 256)
    }

    private fun localHost(host: String): Boolean {
        if (!host.matches(Regex("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))) return false
        return runCatching { InetAddress.getByName(host).isSiteLocalAddress }.getOrDefault(false)
    }

    private fun secret(pair: KeyPair, peer: String, token: String): ByteArray {
        val public = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decode(peer))) as ECPublicKey
        require(public.params.order == (pair.public as ECPublicKey).params.order)
        val shared = KeyAgreement.getInstance("ECDH").apply { init(pair.private); doPhase(public, true) }.generateSecret()
        val prk = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(decode(token), "HmacSHA256")) }.doFinal(shared)
        shared.fill(0)
        return Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(prk, "HmacSHA256")) }
            .doFinal("RVC TV subscription v1".toByteArray() + byteArrayOf(1)).also { prk.fill(0) }
    }

    private fun derivePinKey(pinDigits: String, receiverPubKeyBase64: String): ByteArray {
        val salt = decode(receiverPubKeyBase64)
        val spec = PBEKeySpec(pinDigits.toCharArray(), salt, 32_768, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun hmacSha256(key: ByteArray, data: String): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
            .doFinal(data.toByteArray(StandardCharsets.UTF_8))

    fun encrypt(offer: PairOffer, text: String): PairPacket {
        require(text.toByteArray().size in 1..64_000)
        val pair = keyPair()
        val key = secret(pair, offer.key, offer.token)
        val iv = ByteArray(12).also(random::nextBytes)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(offer.token.toByteArray())
            return PairPacket(publicKey(pair), encode(iv), encode(cipher.doFinal(text.toByteArray())))
        } finally {
            key.fill(0)
        }
    }

    fun decrypt(pair: KeyPair, offer: PairOffer, packet: PairPacket): String {
        require(packet.key.length <= 512 && packet.iv.length <= 32 && packet.body.length <= 86_000)
        val iv = decode(packet.iv)
        require(iv.size == 12)
        val key = secret(pair, packet.key, offer.token)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(offer.token.toByteArray())
            return cipher.doFinal(decode(packet.body)).also { require(it.size in 1..64_000) }.toString(Charsets.UTF_8)
        } finally {
            key.fill(0)
        }
    }

    fun authenticateWithPin(
        peer: DiscoveredPeer,
        pin: String,
        socketFactory: () -> Socket = { Socket() },
    ): PairOffer {
        val digits = pin.filter { it in '0'..'9' }
        require(digits.length == 6) { "Введите 6-значный код" }
        require(localHost(peer.host) && peer.port in 1024..65535)
        validateEcKey(peer.key)

        val pinKey = derivePinKey(digits, peer.key)
        try {
            val nonceS = encode(ByteArray(16).also(random::nextBytes))
            val proofS = encode(hmacSha256(pinKey, "RVC-PIN-S-v1|$nonceS|${peer.key}"))
            val reqBytes = json.encodeToString(PinVerifyRequest(nonceS, proofS)).toByteArray()

            val (status, body) = try {
                postJson(peer.host, peer.port, "/verify", reqBytes, socketFactory)
            } catch (e: IOException) {
                throw PeerTransferException(
                    SendErrorKind.UNREACHABLE,
                    "Не удалось подключиться к устройству. Проверьте, что оба устройства в одной сети Wi-Fi / LAN",
                    e,
                )
            }

            when {
                status.startsWith("HTTP/1.1 403 ") -> throw PeerTransferException(
                    SendErrorKind.INVALID_PIN,
                    "Неверный 6-значный код",
                )
                status.startsWith("HTTP/1.1 429 ") -> throw PeerTransferException(
                    SendErrorKind.TOO_MANY_ATTEMPTS,
                    "Слишком много неверных попыток. Откройте новый код на принимающем устройстве",
                )
                !status.startsWith("HTTP/1.1 200 ") -> throw PeerTransferException(
                    SendErrorKind.REJECTED_OR_OUTDATED,
                    "Получатель отклонил запрос. Откройте новый код и повторите",
                )
            }

            return try {
                val resp = json.decodeFromString<PinVerifyResponse>(body.toString(Charsets.UTF_8))
                val expectedProofR = hmacSha256(pinKey, "RVC-PIN-R-v1|$nonceS|${peer.host}:${peer.port}|${peer.key}")
                val actualProofR = decode(resp.proof)
                if (!MessageDigest.isEqual(expectedProofR, actualProofR)) {
                    throw PeerTransferException(SendErrorKind.INVALID_PIN, "Ошибка проверки подлинности получателя")
                }
                val iv = decode(resp.iv)
                require(iv.size == 12)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(pinKey, "AES"), GCMParameterSpec(128, iv))
                cipher.updateAAD("RVC-PIN-TOK-v1|$nonceS".toByteArray(StandardCharsets.UTF_8))
                val token = cipher.doFinal(decode(resp.token)).toString(Charsets.UTF_8)
                require(decode(token).size == 32)
                PairOffer(peer.host, peer.port, token, peer.key)
            } catch (e: PeerTransferException) {
                throw e
            } catch (e: Exception) {
                throw PeerTransferException(
                    SendErrorKind.REJECTED_OR_OUTDATED,
                    "Некорректный ответ устройства. Откройте новый код и повторите",
                    e,
                )
            }
        } finally {
            pinKey.fill(0)
        }
    }

    fun send(
        offer: PairOffer,
        text: String,
        socketFactory: () -> Socket = { Socket() },
    ) {
        require(localHost(offer.host) && offer.port in 1024..65535)
        val bytes = json.encodeToString(encrypt(offer, text)).toByteArray()
        val (status, _) = try {
            postJson(offer.host, offer.port, "/pair/${offer.token}", bytes, socketFactory)
        } catch (e: IOException) {
            throw PeerTransferException(
                SendErrorKind.UNREACHABLE,
                "Не удалось подключиться к устройству. Проверьте, что оба устройства в одной сети Wi-Fi / LAN",
                e,
            )
        }
        if (!status.startsWith("HTTP/1.1 202 ")) {
            throw PeerTransferException(
                SendErrorKind.REJECTED_OR_OUTDATED,
                "Получатель отклонил данные. Откройте новый код или обновите RVC на принимающем устройстве",
            )
        }
    }

    fun sendBundle(
        offer: PairOffer,
        items: List<TransferItem>,
        sender: String?,
        preferLegacySingle: Boolean = false,
        socketFactory: () -> Socket = { Socket() },
    ) {
        val payload = PeerTransferPayload.encode(items, sender = sender, preferLegacySingle = preferLegacySingle)
        send(offer, payload, socketFactory)
    }

    private fun postJson(
        host: String,
        port: Int,
        path: String,
        bytes: ByteArray,
        socketFactory: () -> Socket,
    ): Pair<String, ByteArray> {
        socketFactory().use { socket ->
            val timer = Timer("rvc-peer-send-timeout", true)
            timer.schedule(object : TimerTask() {
                override fun run() {
                    runCatching { socket.close() }
                }
            }, 8000)
            try {
                socket.connect(InetSocketAddress(host, port), 5000)
                socket.soTimeout = 8000
                val output = socket.getOutputStream()
                output.write(
                    ("POST $path HTTP/1.1\r\nHost: $host\r\nContent-Type: application/json\r\n" +
                        "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray(StandardCharsets.US_ASCII),
                )
                output.write(bytes)
                output.flush()
                val status = line(socket, 1024)
                var contentLength = 0
                var headerBytes = 0
                while (true) {
                    val header = line(socket, 1024)
                    headerBytes += header.length + 2
                    if (headerBytes > 4096) throw IOException("Headers too large")
                    if (header.isEmpty()) break
                    if (header.startsWith("Transfer-Encoding:", true)) {
                        throw IOException("Unsupported Transfer-Encoding")
                    }
                    if (header.startsWith("Content-Length:", true)) {
                        contentLength = header.substringAfter(':').trim().toIntOrNull()
                            ?.takeIf { it in 0..16_384 }
                            ?: throw IOException("Invalid Content-Length")
                    }
                }
                val respBody = if (contentLength > 0) readExact(socket, contentLength, System.nanoTime() + 8_000_000_000) else ByteArray(0)
                return status to respBody
            } finally {
                timer.cancel()
            }
        }
    }

    private fun readExact(socket: Socket, length: Int, deadline: Long): ByteArray {
        val bytes = ByteArray(length)
        var offset = 0
        val input = socket.getInputStream()
        while (offset < length) {
            val remaining = (deadline - System.nanoTime()) / 1_000_000
            require(remaining > 0)
            socket.soTimeout = remaining.coerceAtMost(4000).toInt()
            val count = input.read(bytes, offset, length - offset)
            require(count > 0)
            offset += count
        }
        return bytes
    }

    private fun line(socket: Socket, limit: Int, deadline: Long = System.nanoTime() + 8_000_000_000): String {
        val out = ByteArrayOutputStream()
        val input = socket.getInputStream()
        while (true) {
            val remaining = (deadline - System.nanoTime()) / 1_000_000
            require(remaining > 0)
            socket.soTimeout = remaining.coerceAtMost(4000).toInt()
            val value = input.read()
            require(value >= 0 && out.size() < limit)
            if (value == 10) return out.toString("US-ASCII").trimEnd('\r')
            out.write(value)
        }
    }

    class DiscoveryScanner(
        private val discoveryPort: Int = DISCOVERY_PORT,
        private val ignoreHostPort: Pair<String, Int>? = null,
        private val datagramSocketFactory: () -> DatagramSocket = { DatagramSocket(0) },
    ) : Closeable {
        @Volatile private var socket: DatagramSocket? = null
        @Volatile private var closed = false
        private val seen = ConcurrentHashMap<String, Pair<DiscoveredPeer, Long>>()

        fun sendProbe() {
            val sock = socket ?: return
            if (closed) return
            val bytes = DISCOVERY_PROBE.toByteArray(StandardCharsets.UTF_8)
            for (target in LanAddresses.findBroadcastTargets()) {
                if (closed) return
                runCatching {
                    sock.send(DatagramPacket(bytes, bytes.size, target, discoveryPort))
                }
            }
        }

        /** Blocking loop: caller runs on Dispatchers.IO and closes on screen exit. */
        fun poll(onUpdate: (List<DiscoveredPeer>) -> Unit) {
            if (closed) return
            val sock = datagramSocketFactory().apply {
                soTimeout = 400
                broadcast = true
            }
            socket = sock
            if (closed) {
                runCatching { sock.close() }
                return
            }
            val buf = ByteArray(2048)
            var lastProbe = 0L
            var probeCount = 0
            var lastSnapshot: List<DiscoveredPeer> = emptyList()
            try {
                while (!closed) {
                    val now = System.currentTimeMillis()
                    val probeInterval = if (probeCount == 1) 350L else 1500L
                    if (now - lastProbe >= probeInterval) {
                        sendProbe()
                        lastProbe = now
                        probeCount++
                    }
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        sock.receive(packet)
                        val senderAddr = packet.address
                        if (senderAddr is Inet4Address && senderAddr.isSiteLocalAddress) {
                            val raw = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
                            val peer = runCatching { json.decodeFromString<DiscoveredPeer>(raw) }.getOrNull()
                            if (peer != null &&
                                peer.id.length in 1..64 &&
                                peer.host == senderAddr.hostAddress &&
                                peer.port in 1024..65535 &&
                                (ignoreHostPort == null || ignoreHostPort != (peer.host to peer.port)) &&
                                runCatching { validateEcKey(peer.key) }.isSuccess
                            ) {
                                val sanitized = peer.copy(
                                    name = sanitizeName(peer.name),
                                    platform = peer.platform.trim().lowercase().take(16).ifBlank { "android" },
                                )
                                seen.entries.removeIf { e ->
                                    e.key != sanitized.id &&
                                        e.value.first.host == sanitized.host &&
                                        e.value.first.name == sanitized.name &&
                                        e.value.first.platform == sanitized.platform
                                }
                                if (seen.containsKey(sanitized.id) || seen.size < 32) {
                                    seen[sanitized.id] = sanitized to System.currentTimeMillis()
                                }
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                        // periodic tick
                    } catch (_: Exception) {
                        if (closed) break
                    }

                    val cutoff = System.currentTimeMillis() - 15_000L
                    seen.entries.removeIf { it.value.second < cutoff }
                    val current = seen.values.map { it.first }.sortedBy { it.name.lowercase() }
                    if (current != lastSnapshot) {
                        lastSnapshot = current
                        onUpdate(current)
                    }
                }
            } finally {
                runCatching { sock.close() }
            }
        }

        override fun close() {
            closed = true
            runCatching { socket?.close() }
        }
    }

    class Receiver(
        address: Inet4Address,
        deviceName: String = "RVC",
        val platform: String = "android",
        enableDiscovery: Boolean = true,
        discoveryPort: Int = DISCOVERY_PORT,
    ) : Closeable {
        val deviceName: String = sanitizeName(deviceName)
        private val pair = keyPair()
        private val server = ServerSocket(0, 4, address).apply { soTimeout = 1000 }
        val offer = PairOffer(address.hostAddress!!, server.localPort, token(), publicKey(pair))
        val pin = pin()
        private val pinLock = Any()
        private val pinKey = derivePinKey(pin, offer.key)
        @Volatile private var pinKeyCleared = false
        private val peerId = encode(ByteArray(12).also(random::nextBytes))
        @Volatile private var closed = false
        @Volatile private var activeClient: Socket? = null
        @Volatile private var pinFailures = 0
        private val until = System.nanoTime() + 5L * 60 * 1_000_000_000
        private var discoverySocket: DatagramSocket? = null
        private var discoveryReplySocket: DatagramSocket? = null

        val remainingSeconds: Long
            get() = ((until - System.nanoTime()).coerceAtLeast(0L) + 999_999_999L) / 1_000_000_000L

        init {
            if (enableDiscovery) {
                runCatching {
                    fun bindDiscovery(): DatagramSocket = DatagramSocket(null).apply {
                        reuseAddress = true
                        broadcast = true
                        soTimeout = 500
                        bind(InetSocketAddress(discoveryPort))
                    }
                    val sock = try {
                        bindDiscovery()
                    } catch (_: java.net.BindException) {
                        Thread.sleep(60)
                        bindDiscovery()
                    }
                    discoverySocket = sock
                    val replySock = runCatching { DatagramSocket(InetSocketAddress(address, 0)) }.getOrNull()
                    discoveryReplySocket = replySock
                    val senderSock = replySock ?: sock
                    val replyBytes = json.encodeToString(
                        DiscoveredPeer(
                            id = peerId,
                            name = this.deviceName,
                            platform = platform,
                            host = offer.host,
                            port = offer.port,
                            key = offer.key,
                            v2 = true,
                        ),
                    ).toByteArray(StandardCharsets.UTF_8)
                    Thread({
                        val buf = ByteArray(512)
                        val scanners = LinkedHashMap<InetSocketAddress, Long>()
                        var lastHeartbeat = 0L
                        while (!closed && System.nanoTime() < until) {
                            try {
                                val pkt = DatagramPacket(buf, buf.size)
                                sock.receive(pkt)
                                val src = pkt.address
                                if (src is Inet4Address && src.isSiteLocalAddress) {
                                    val msg = String(pkt.data, pkt.offset, pkt.length, StandardCharsets.UTF_8).trim()
                                    if (msg == DISCOVERY_PROBE) {
                                        val endpoint = InetSocketAddress(src, pkt.port)
                                        val now = System.currentTimeMillis()
                                        if (!scanners.containsKey(endpoint) && scanners.size >= 16) {
                                            scanners.entries.firstOrNull()?.let { scanners.remove(it.key) }
                                        }
                                        scanners[endpoint] = now
                                        runCatching {
                                            senderSock.send(DatagramPacket(replyBytes, replyBytes.size, src, pkt.port))
                                        }
                                    }
                                }
                            } catch (_: SocketTimeoutException) {
                                // continue
                            } catch (_: Exception) {
                                if (closed) break
                            }
                            val now = System.currentTimeMillis()
                            if (scanners.isNotEmpty() && now - lastHeartbeat >= 1500L) {
                                lastHeartbeat = now
                                val iter = scanners.entries.iterator()
                                while (iter.hasNext()) {
                                    val (endpoint, ts) = iter.next()
                                    if (now - ts > 20_000L) {
                                        iter.remove()
                                        continue
                                    }
                                    try {
                                        senderSock.send(
                                            DatagramPacket(replyBytes, replyBytes.size, endpoint.address, endpoint.port),
                                        )
                                    } catch (_: java.net.PortUnreachableException) {
                                        iter.remove()
                                    } catch (_: Exception) {
                                        if (closed) break
                                    }
                                }
                            }
                        }
                    }, "rvc-peer-beacon").apply { isDaemon = true; start() }
                }
            }
        }

        /** Blocking loop: caller runs it on Dispatchers.IO and closes it on screen exit. */
        fun receive(): String? {
            var attempts = 0
            while (!closed && System.nanoTime() < until && attempts < 30) {
                val client = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                }
                attempts++
                activeClient = client
                if (closed) {
                    client.close()
                    return null
                }
                client.use { socket ->
                    val deadline = minOf(until, System.nanoTime() + 4_000_000_000)
                    try {
                        require(socket.inetAddress.isSiteLocalAddress)
                        val requestLine = line(socket, 1024, deadline)
                        var length = -1
                        var headerBytes = 0
                        while (true) {
                            val header = line(socket, 1024, deadline)
                            headerBytes += header.length + 2
                            require(headerBytes <= 8192)
                            if (header.isEmpty()) break
                            require(!header.startsWith("Transfer-Encoding:", true))
                            if (header.startsWith("Content-Length:", true)) {
                                require(length == -1)
                                length = header.substringAfter(':').trim().toInt()
                            }
                        }
                        require(length in 1..100_000)
                        val bytes = readExact(socket, length, deadline)
                        require(System.nanoTime() < until && !closed)

                        when (requestLine) {
                            "POST /verify HTTP/1.1" -> handlePinVerify(socket, bytes)
                            "POST /pair/${offer.token} HTTP/1.1" -> {
                                val text = decrypt(pair, offer, json.decodeFromString<PairPacket>(bytes.toString(Charsets.UTF_8)))
                                require(PeerTransferPayload.decode(text) != null)
                                socket.getOutputStream().write(
                                    "HTTP/1.1 202 Accepted\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(),
                                )
                                return text
                            }
                            else -> error("Unsupported path")
                        }
                    } catch (_: Exception) {
                        runCatching {
                            socket.getOutputStream().write(
                                "HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(),
                            )
                        }
                    } finally {
                        activeClient = null
                    }
                }
            }
            return null
        }

        private fun handlePinVerify(socket: Socket, bytes: ByteArray) {
            if (pinFailures >= 5) {
                socket.getOutputStream().write(
                    "HTTP/1.1 429 Too Many Requests\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(),
                )
                return
            }
            val req = json.decodeFromString<PinVerifyRequest>(bytes.toString(Charsets.UTF_8))
            require(req.nonce.length in 8..64 && req.proof.length in 16..128)
            val body: ByteArray? = synchronized(pinLock) {
                if (closed || pinKeyCleared) return@synchronized null
                val expected = hmacSha256(pinKey, "RVC-PIN-S-v1|${req.nonce}|${offer.key}")
                val actual = decode(req.proof)
                if (!MessageDigest.isEqual(expected, actual)) {
                    pinFailures++
                    val status = if (pinFailures >= 5) "429 Too Many Requests" else "403 Forbidden"
                    socket.getOutputStream().write(
                        "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(),
                    )
                    return@synchronized ByteArray(0)
                }

                val iv = ByteArray(12).also(random::nextBytes)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(pinKey, "AES"), GCMParameterSpec(128, iv))
                cipher.updateAAD("RVC-PIN-TOK-v1|${req.nonce}".toByteArray(StandardCharsets.UTF_8))
                val encryptedToken = cipher.doFinal(offer.token.toByteArray(StandardCharsets.UTF_8))
                val proofR = encode(hmacSha256(pinKey, "RVC-PIN-R-v1|${req.nonce}|${offer.host}:${offer.port}|${offer.key}"))
                json.encodeToString(PinVerifyResponse(proofR, encode(iv), encode(encryptedToken)))
                    .toByteArray(StandardCharsets.UTF_8)
            }
            if (body == null || body.isEmpty()) return
            socket.getOutputStream().write(
                ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n")
                    .toByteArray(StandardCharsets.US_ASCII),
            )
            socket.getOutputStream().write(body)
            socket.getOutputStream().flush()
        }

        override fun close() {
            closed = true
            synchronized(pinLock) {
                if (!pinKeyCleared) {
                    pinKey.fill(0)
                    pinKeyCleared = true
                }
            }
            runCatching { discoveryReplySocket?.close() }
            runCatching { discoverySocket?.close() }
            runCatching { activeClient?.close() }
            runCatching { server.close() }
        }
    }
}
