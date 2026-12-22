package app.rvc.net

import app.rvc.core.DiscoveredPeer
import app.rvc.core.LanAddresses
import app.rvc.core.PeerTransfer
import app.rvc.core.PeerTransferException
import app.rvc.core.PeerTransferPayload
import app.rvc.core.SendErrorKind
import app.rvc.core.TransferItem
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test

class PeerTransferTest {
    @Test
    fun pinAuthenticationAndMultiBundleTransfer() {
        val address = LanAddresses.findLocalIpv4()
        Assume.assumeNotNull(address)
        val receiver = PeerTransfer.Receiver(
            address = address!!,
            deviceName = "Test TV",
            platform = "tv",
            enableDiscovery = false,
        )
        val executor = Executors.newSingleThreadExecutor { Thread(it, "peer-test").apply { isDaemon = true } }
        try {
            val future = executor.submit<String?> { receiver.receive() }
            val peer = DiscoveredPeer(
                id = "test-peer",
                name = receiver.deviceName,
                platform = receiver.platform,
                host = receiver.offer.host,
                port = receiver.offer.port,
                key = receiver.offer.key,
                v2 = true,
            )

            // Неверный PIN отклоняется с INVALID_PIN.
            val wrongPin = if (receiver.pin == "000000") "111111" else "000000"
            try {
                PeerTransfer.authenticateWithPin(peer, wrongPin)
                fail("Wrong PIN must fail")
            } catch (e: PeerTransferException) {
                assertEquals(SendErrorKind.INVALID_PIN, e.kind)
            }

            // Правильный PIN выдаёт одноразовый PairOffer, через который отправляется пакет с несколькими подписками.
            val offer = PeerTransfer.authenticateWithPin(peer, receiver.pin)
            val items = listOf(
                TransferItem("https://example.com/one", title = "One"),
                TransferItem("https://hidden.example/secret", title = "Hidden", hidden = true),
            )
            PeerTransfer.sendBundle(offer, items, sender = "Pixel", preferLegacySingle = false)

            val receivedRaw = future.get(10, TimeUnit.SECONDS)
            assertNotNull(receivedRaw)
            val bundle = PeerTransferPayload.decode(receivedRaw!!)
            assertNotNull(bundle)
            assertEquals("Pixel", bundle!!.sender)
            assertEquals(2, bundle.items.size)
            assertEquals("https://example.com/one", bundle.items[0].text)
            assertTrue(bundle.items[1].hidden)
        } finally {
            receiver.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun locksOutAfterFiveWrongPins() {
        val address = LanAddresses.findLocalIpv4()
        Assume.assumeNotNull(address)
        val receiver = PeerTransfer.Receiver(address!!, enableDiscovery = false)
        val executor = Executors.newSingleThreadExecutor { Thread(it, "peer-lockout-test").apply { isDaemon = true } }
        try {
            executor.submit<String?> { receiver.receive() }
            val peer = DiscoveredPeer("p", "TV", "tv", receiver.offer.host, receiver.offer.port, receiver.offer.key)
            val wrongPin = if (receiver.pin == "000000") "111111" else "000000"
            repeat(4) {
                try {
                    PeerTransfer.authenticateWithPin(peer, wrongPin)
                    fail("Expected INVALID_PIN")
                } catch (e: PeerTransferException) {
                    assertEquals(SendErrorKind.INVALID_PIN, e.kind)
                }
            }
            try {
                PeerTransfer.authenticateWithPin(peer, wrongPin)
                fail("Expected TOO_MANY_ATTEMPTS on 5th failure")
            } catch (e: PeerTransferException) {
                assertEquals(SendErrorKind.TOO_MANY_ATTEMPTS, e.kind)
            }
        } finally {
            receiver.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun udpDiscoveryFindsReceiverOnLan() {
        val address = LanAddresses.findLocalIpv4()
        Assume.assumeNotNull(address)
        val freePort = ServerSocket(0).use { it.localPort }
        val receiver = PeerTransfer.Receiver(
            address = address!!,
            deviceName = "Living Room TV",
            platform = "tv",
            enableDiscovery = true,
            discoveryPort = freePort,
        )
        val scanner = PeerTransfer.DiscoveryScanner(discoveryPort = freePort)
        val found = CopyOnWriteArrayList<DiscoveredPeer>()
        val latch = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            executor.submit<String?> { receiver.receive() }
            executor.submit {
                scanner.poll { list ->
                    found.clear()
                    found.addAll(list)
                    if (list.any { it.host == receiver.offer.host && it.port == receiver.offer.port }) {
                        latch.countDown()
                    }
                }
            }
            assertTrue("Expected UDP discovery to find receiver", latch.await(6, TimeUnit.SECONDS))
            val peer = found.first { it.port == receiver.offer.port }
            assertEquals("Living Room TV", peer.name)
            assertEquals("tv", peer.platform)
        } finally {
            scanner.close()
            receiver.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun pinIsAsciiAndOfferUriIsTrimmedAndCloseSafe() {
        val pin = PeerTransfer.pin()
        assertEquals(6, pin.length)
        assertTrue(pin.all { it in '0'..'9' })

        val address = LanAddresses.findLocalIpv4()
        Assume.assumeNotNull(address)
        val receiver = PeerTransfer.Receiver(address!!, deviceName = "My\u0000\u0007 TV", enableDiscovery = false)
        assertEquals("My   TV", receiver.deviceName)
        val uri = PeerTransfer.uri(receiver.offer)
        assertEquals(receiver.offer, PeerTransfer.offer("  $uri \n\t "))

        val peer = DiscoveredPeer("p", receiver.deviceName, "tv", receiver.offer.host, receiver.offer.port, receiver.offer.key)
        receiver.close()
        try {
            PeerTransfer.authenticateWithPin(peer, receiver.pin)
            fail("Closed receiver must reject or fail cleanly")
        } catch (_: PeerTransferException) {
            // ожидаемо: UNREACHABLE или REJECTED_OR_OUTDATED, без крэша
        }
    }
}
