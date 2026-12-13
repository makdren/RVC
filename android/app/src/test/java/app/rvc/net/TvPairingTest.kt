package app.rvc.net

import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class TvPairingTest {
    @Test fun transfersOverLocalSocketAndReturnsOnlyValidatedData() {
        val address = java.net.NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp }.flatMap { it.inetAddresses.toList() }
            .filterIsInstance<java.net.Inet4Address>().firstOrNull { it.isSiteLocalAddress }
        org.junit.Assume.assumeNotNull(address)
        val receiver = TvPairing.Receiver(address!!)
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor { task -> Thread(task, "tv-pair-test").apply { isDaemon = true } }
        try {
            val result = executor.submit<String?> { receiver.receive() }
            val link = "https://example.com/sub/local-transfer"
            TvPairing.send(receiver.offer, link)
            assertEquals(link, result.get(10, java.util.concurrent.TimeUnit.SECONDS))
        } finally {
            receiver.close()
            executor.shutdownNow()
        }
    }
    private fun session(): Pair<java.security.KeyPair, TvPairOffer> {
        val keys = TvPairing.keyPair()
        return keys to TvPairOffer("192.168.1.12", 43210, TvPairing.token(), TvPairing.publicKey(keys))
    }
    @Test fun qrRoundTripAndHostRestrictions() {
        val (_, offer) = session()
        assertEquals(offer, TvPairing.offer(TvPairing.uri(offer)))
        for (host in listOf("example.com", "8.8.8.8", "127.0.0.1", "192.168.1.12@example.com")) {
            assertNull(TvPairing.offer(TvPairing.uri(offer.copy(host = host))))
        }
        assertNull(TvPairing.offer(TvPairing.uri(offer.copy(port = 80))))
        assertNull(TvPairing.offer("rvc://tvpair/invalid"))
    }
    @Test fun encryptedSubscriptionRoundTrip() {
        val (keys, offer) = session()
        val link = "https://example.com/sub/private-token"
        val packet = TvPairing.encrypt(offer, link)
        assertFalse(packet.body.contains("private-token"))
        assertEquals(link, TvPairing.decrypt(keys, offer, packet))
    }
    @Test fun rejectsModifiedCiphertextAndDifferentSession() {
        val (keys, offer) = session()
        val packet = TvPairing.encrypt(offer, "https://example.com/sub")
        val bytes = Base64.getUrlDecoder().decode(packet.body)
        bytes[0] = (bytes[0].toInt() xor 1).toByte()
        try {
            TvPairing.decrypt(keys, offer, packet.copy(body = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)))
            fail("Modified data must not authenticate")
        } catch (_: java.security.GeneralSecurityException) {}
        try {
            TvPairing.decrypt(keys, offer.copy(token = TvPairing.token()), packet)
            fail("Another session must not decrypt the packet")
        } catch (_: java.security.GeneralSecurityException) {}
    }
}
