package app.rvc.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PeerTransferPayloadTest {
    @Test
    fun legacySingleRoundTrip() {
        val url = "https://example.com/sub/abc"
        val encoded = PeerTransferPayload.encode(
            items = listOf(TransferItem(text = "  $url  ", title = "My VPN")),
            sender = "Pixel 9",
            preferLegacySingle = true,
        )
        assertEquals(url, encoded)
        val decoded = PeerTransferPayload.decode(encoded)
        assertNotNull(decoded)
        assertEquals(1, decoded.items.size)
        assertEquals(url, decoded.items[0].text)
    }

    @Test
    fun v1BundleMultiAndHiddenRoundTrip() {
        val encoded = PeerTransferPayload.encode(
            items = listOf(
                TransferItem(text = "https://one.example/sub", title = "One", name = "Custom One"),
                TransferItem(text = "https://secret.example/token123", title = "Secret Sub", hidden = true),
            ),
            sender = "Work PC",
            preferLegacySingle = false,
        )
        assertTrue(encoded.startsWith(PeerTransferPayload.PREFIX))
        // Старый клиент с ImportData.parse не должен принять v1-пакет за конфиг Xray.
        assertNull(ImportData.parse(encoded))

        val decoded = PeerTransferPayload.decode(encoded)
        assertNotNull(decoded)
        assertEquals("Work PC", decoded.sender)
        assertEquals(2, decoded.items.size)
        assertEquals("One", decoded.items[0].title)
        assertEquals("Custom One", decoded.items[0].name)
        assertTrue(decoded.items[1].hidden)
        assertEquals("Secret Sub", PeerTransferPayload.displayLabel(decoded.items[1]))

        val hiddenNoTitle = PeerTransferPayload.encode(
            items = listOf(TransferItem(text = "https://secret.example/token123", hidden = true)),
        )
        assertNull(ImportData.parse(hiddenNoTitle))
        val decodedHidden = PeerTransferPayload.decode(hiddenNoTitle)!!
        assertTrue(!PeerTransferPayload.displayLabel(decodedHidden.items[0]).contains("secret.example"))
    }

    @Test
    fun rejectsControlLinksEmptyAndOverLimit() {
        assertFailsWith<IllegalArgumentException> {
            PeerTransferPayload.encode(emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            PeerTransferPayload.encode(listOf(TransferItem("rvc://disconnect")))
        }
        assertFailsWith<IllegalArgumentException> {
            PeerTransferPayload.encode(listOf(TransferItem("rvc://connect")))
        }
        val tooMany = (1..26).map { TransferItem("https://example.com/$it") }
        assertFailsWith<IllegalArgumentException> {
            PeerTransferPayload.encode(tooMany)
        }

        assertNull(PeerTransferPayload.decode("rvc://disconnect"))
        assertNull(PeerTransferPayload.decode("rvc://connect"))
        assertNull(PeerTransferPayload.decode("rvc-transfer:v1:{\"v\":1,\"items\":[{\"text\":\"rvc://disconnect\"}]}"))
        assertNull(PeerTransferPayload.decode("rvc-transfer:v1:{\"v\":2,\"items\":[{\"text\":\"https://example.com/1\"}]}"))
    }
}
