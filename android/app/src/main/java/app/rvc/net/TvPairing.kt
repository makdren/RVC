package app.rvc.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import app.rvc.core.PairOffer
import app.rvc.core.PairPacket
import app.rvc.core.PeerTransfer
import java.net.Inet4Address
import java.net.Socket
import java.security.KeyPair
import kotlinx.serialization.Serializable

@Serializable
data class TvPairOffer(val host: String, val port: Int, val token: String, val key: String)

@Serializable
data class TvPairPacket(val key: String, val iv: String, val body: String)

internal fun TvPairOffer.toCore(): PairOffer = PairOffer(host, port, token, key)
internal fun PairOffer.toTv(): TvPairOffer = TvPairOffer(host, port, token, key)
internal fun TvPairPacket.toCore(): PairPacket = PairPacket(key, iv, body)
internal fun PairPacket.toTv(): TvPairPacket = TvPairPacket(key, iv, body)

/** QR pins the receiver public key. Only ciphertext crosses the LAN; no account or relay server. */
object TvPairing {
    fun keyPair(): KeyPair = PeerTransfer.keyPair()
    fun publicKey(pair: KeyPair): String = PeerTransfer.publicKey(pair)
    fun token(): String = PeerTransfer.token()
    fun uri(offer: TvPairOffer): String = PeerTransfer.uri(offer.toCore())
    fun offer(uri: String): TvPairOffer? = PeerTransfer.offer(uri)?.toTv()
    fun encrypt(offer: TvPairOffer, text: String): TvPairPacket = PeerTransfer.encrypt(offer.toCore(), text).toTv()
    fun decrypt(pair: KeyPair, offer: TvPairOffer, packet: TvPairPacket): String =
        PeerTransfer.decrypt(pair, offer.toCore(), packet.toCore())

    fun send(offer: TvPairOffer, text: String) {
        PeerTransfer.send(offer.toCore(), text)
    }

    class Receiver(address: Inet4Address) : java.io.Closeable {
        private val delegate = PeerTransfer.Receiver(address, enableDiscovery = false)
        val offer: TvPairOffer = delegate.offer.toTv()
        internal val remainingSeconds: Long get() = delegate.remainingSeconds
        fun receive(): String? = delegate.receive()
        override fun close() = delegate.close()
    }
}

fun localLanNetwork(context: Context): Network? {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
    return manager.allNetworks.firstOrNull { network ->
        val caps = manager.getNetworkCapabilities(network)
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) == true &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
    }
}

fun localLanAddress(context: Context): Inet4Address? {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
    val network = localLanNetwork(context) ?: return null
    return manager.getLinkProperties(network)?.linkAddresses.orEmpty()
        .map { it.address }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { it.isSiteLocalAddress }
}

/** Binds outbound LAN sockets to Wi-Fi/Ethernet so active VPN TUN doesn't hijack local transfers. */
fun lanSocketFactory(context: Context): () -> Socket {
    val appContext = context.applicationContext
    return {
        val network = localLanNetwork(appContext)
        network?.socketFactory?.createSocket() ?: Socket()
    }
}

/** Binds UDP discovery socket to Wi-Fi/Ethernet when available so active VPN doesn't swallow LAN broadcasts. */
fun lanDatagramSocketFactory(context: Context): () -> java.net.DatagramSocket {
    val appContext = context.applicationContext
    return {
        java.net.DatagramSocket(0).also { sock ->
            runCatching { localLanNetwork(appContext)?.bindSocket(sock) }
        }
    }
}

fun deviceDisplayName(): String {
    val manufacturer = Build.MANUFACTURER.orEmpty().trim()
    val model = Build.MODEL.orEmpty().trim()
    val raw = when {
        model.isEmpty() -> manufacturer
        manufacturer.isEmpty() -> model
        model.startsWith(manufacturer, ignoreCase = true) -> model
        else -> "$manufacturer $model"
    }
    return raw.ifBlank { "Android" }.replaceFirstChar { it.uppercase() }.take(48)
}
