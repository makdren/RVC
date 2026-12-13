package app.rvc.net

import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class TvPairOffer(val host: String, val port: Int, val token: String, val key: String)
@Serializable
data class TvPairPacket(val key: String, val iv: String, val body: String)

/** QR pins the TV public key. Only ciphertext crosses the LAN; no account or relay server. */
object TvPairing {
    private val json = Json
    private val random = SecureRandom()
    private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    private fun decode(text: String) = Base64.getUrlDecoder().decode(text)
    fun keyPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()
    fun publicKey(pair: KeyPair): String = encode(pair.public.encoded)
    fun token(): String = encode(ByteArray(32).also(random::nextBytes))
    fun uri(offer: TvPairOffer): String = "rvc://tvpair/" + encode(json.encodeToString(offer).toByteArray())
    fun offer(uri: String): TvPairOffer? = runCatching {
        require(uri.startsWith("rvc://tvpair/") && uri.length <= 2048)
        json.decodeFromString<TvPairOffer>(decode(uri.removePrefix("rvc://tvpair/")).toString(Charsets.UTF_8)).also {
            require(localHost(it.host) && it.port in 1024..65535)
            require(decode(it.token).size == 32)
            require(decode(it.key).size in 64..256)
            require((KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decode(it.key))) as ECPublicKey).params.curve.field.fieldSize == 256)
        }
    }.getOrNull()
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
    fun encrypt(offer: TvPairOffer, text: String): TvPairPacket {
        require(text.toByteArray().size in 1..64_000)
        val pair = keyPair()
        val key = secret(pair, offer.key, offer.token)
        val iv = ByteArray(12).also(random::nextBytes)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(offer.token.toByteArray())
            return TvPairPacket(publicKey(pair), encode(iv), encode(cipher.doFinal(text.toByteArray())))
        } finally { key.fill(0) }
    }
    fun decrypt(pair: KeyPair, offer: TvPairOffer, packet: TvPairPacket): String {
        require(packet.key.length <= 512 && packet.iv.length <= 32 && packet.body.length <= 86_000)
        val iv = decode(packet.iv)
        require(iv.size == 12)
        val key = secret(pair, packet.key, offer.token)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(offer.token.toByteArray())
            return cipher.doFinal(decode(packet.body)).also { require(it.size in 1..64_000) }.toString(Charsets.UTF_8)
        } finally { key.fill(0) }
    }
    fun send(offer: TvPairOffer, text: String) {
        require(localHost(offer.host))
        val bytes = json.encodeToString(encrypt(offer, text)).toByteArray()
        Socket().use { socket ->
            val timer = java.util.Timer("rvc-tv-send-timeout", true)
            timer.schedule(object : java.util.TimerTask() { override fun run() { runCatching { socket.close() } } }, 8000)
            try {
            socket.connect(InetSocketAddress(offer.host, offer.port), 5000)
            socket.soTimeout = 8000
            val output = socket.getOutputStream()
            output.write(("POST /pair/${offer.token} HTTP/1.1\r\nHost: ${offer.host}\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray(StandardCharsets.US_ASCII))
            output.write(bytes); output.flush()
            val status = line(socket, 1024)
            check(status.startsWith("HTTP/1.1 202 ")) { "Телевизор не принял подписку. Откройте новый QR-код и повторите" }
            } finally { timer.cancel() }
        }
    }
    private fun line(socket: Socket, limit: Int, deadline: Long = System.nanoTime() + 8_000_000_000): String {
        val out = java.io.ByteArrayOutputStream()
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
    class Receiver(address: Inet4Address) : java.io.Closeable {
        private val pair = keyPair()
        private val server = ServerSocket(0, 2, address).apply { soTimeout = 1000 }
        val offer = TvPairOffer(address.hostAddress!!, server.localPort, token(), publicKey(pair))
        @Volatile private var closed = false
        @Volatile private var activeClient: Socket? = null
        private val until = System.nanoTime() + 5L * 60 * 1_000_000_000
        internal val remainingSeconds: Long
            get() = ((until - System.nanoTime()).coerceAtLeast(0L) + 999_999_999L) / 1_000_000_000L
        /** Blocking loop: caller runs it on Dispatchers.IO and closes it on screen exit. */
        fun receive(): String? {
            var attempts = 0
            while (!closed && System.nanoTime() < until && attempts < 20) {
                val client = try { server.accept() } catch (_: java.net.SocketTimeoutException) { continue }
                attempts++
                activeClient = client
                if (closed) { client.close(); return null }
                client.use { socket ->
                    val deadline = minOf(until, System.nanoTime() + 4_000_000_000)
                    try {
                        require(socket.inetAddress.isSiteLocalAddress)
                        require(line(socket, 1024, deadline) == "POST /pair/${offer.token} HTTP/1.1")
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
                        val bytes = ByteArray(length)
                        var offset = 0
                        while (offset < length) {
                            val remaining = (deadline - System.nanoTime()) / 1_000_000
                            require(remaining > 0)
                            socket.soTimeout = remaining.coerceAtMost(4000).toInt()
                            val count = socket.getInputStream().read(bytes, offset, length - offset)
                            require(count > 0)
                            offset += count
                        }
                        require(System.nanoTime() < until && !closed)
                        val text = decrypt(pair, offer, json.decodeFromString<TvPairPacket>(bytes.toString(Charsets.UTF_8)))
                        require(app.rvc.core.ImportData.parse(text) != null)
                        socket.getOutputStream().write("HTTP/1.1 202 Accepted\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        return text
                    } catch (_: Exception) {
                        runCatching { socket.getOutputStream().write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()) }
                    } finally { activeClient = null }
                }
            }
            return null
        }
        override fun close() {
            closed = true
            runCatching { activeClient?.close() }
            server.close()
        }
    }
}
