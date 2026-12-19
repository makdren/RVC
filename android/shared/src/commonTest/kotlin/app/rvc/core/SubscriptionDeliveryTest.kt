package app.rvc.core

import app.rvc.core.model.isAuto
import app.rvc.core.provider.FetchResponse
import app.rvc.core.provider.ProviderMeta
import app.rvc.core.provider.SubscriptionDelivery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubscriptionDeliveryTest {
    private val main = "https://old.example:8443?token=abc%2Fdef"
    private val standby = "https://backup.example/s/abc"
    private val valid = "vless://2490cdd0-0cf7-458f-83ec-9547b9665eb8@server.example:443#Server"
    private fun response(vararg headers: Pair<String, String>) = FetchResponse(true, 200, headers.toMap(), valid)

    @Test
    fun replacementPreservesQueryPortAndLabelButDropsOldHostOverrides() {
        val current = "$main#Example?host=old.example&resolve-address=192.0.2.1"
        assertEquals(
            "https://new.example:8443?token=abc%2Fdef#Example",
            SubscriptionDelivery.migratedUrl(current, ProviderMeta(newDomain = "new.example")),
        )
        assertEquals(
            "https://old.example:8443/other#Example?host=old.example&resolve-address=192.0.2.1",
            SubscriptionDelivery.migratedUrl(current, ProviderMeta(newUrl = "https://old.example:8443/other", newDomain = "new.example")),
        )
        assertNull(SubscriptionDelivery.migratedUrl(current, ProviderMeta(newUrl = main, newDomain = "new.example")))
        assertNull(SubscriptionDelivery.migratedUrl(current, ProviderMeta(newUrl = "https://user@new.example/abc")))
        assertNull(SubscriptionDelivery.migratedUrl(current, ProviderMeta(newDomain = "user@new.example")))
    }

    @Test
    fun backupHandlesInvalidSuccessfulResponsesAndSurvivesRepeatedUse() {
        var previousFallback: String? = null
        repeat(2) { pass ->
            val requests = mutableListOf<String>()
            val loaded = SubscriptionDelivery.load(main, "sub", previousFallback, fetch = { url ->
                requests += url
                if (url == main) {
                    FetchResponse(true, 200, if (pass == 0) mapOf("Fallback-URL" to standby) else emptyMap(), "<html>offline</html>")
                } else {
                    response("new-url" to "https://another.example/sub")
                }
            }).getOrThrow()
            assertEquals(listOf(main, standby), requests)
            assertEquals(1, loaded.subscription.nodes.size)
            assertNull(loaded.migratedUrl)
            previousFallback = loaded.subscription.meta.fallbackUrl
            assertEquals(standby, previousFallback)
        }
    }

    @Test
    fun deletedSubscriptionsAndDeviceLimitsAreTerminal() {
        for (reply in listOf(
            FetchResponse(status = 404),
            FetchResponse(status = 410),
            FetchResponse(status = 403, headers = mapOf("X-Hwid-Max-Devices-Reached" to "true")),
        )) {
            var calls = 0
            val result = SubscriptionDelivery.load(main, "sub", standby, fetch = { calls++; reply }, fetchThroughTunnel = { error("Tunnel requested") })
            assertTrue(result.isFailure)
            assertEquals(1, calls)
        }
    }

    @Test
    fun failureOfBackupStillAllowsRetryThroughTunnel() {
        val result = SubscriptionDelivery.load(main, "sub", standby, fetch = {
            FetchResponse(status = if (it == main) 503 else 404)
        }, fetchThroughTunnel = { response("new-domain" to "next.example") }).getOrThrow()
        assertEquals("https://next.example:8443?token=abc%2Fdef", result.migratedUrl)
        assertNotNull(result.subscription.nodes.firstOrNull())
    }

    @Test
    fun secureSubscriptionCannotDowngradeToHttpBackup() {
        val requests = mutableListOf<String>()
        val result = SubscriptionDelivery.load(main, "sub", "http://127.0.0.1/backup", fetch = {
            requests += it
            FetchResponse(status = 503)
        })
        assertTrue(result.isFailure)
        assertEquals(listOf(main), requests)
    }

    private val fullExtendedJson = """
        [
          {"remarks":"🇩🇪 DE","meta":{"serverDescription":"Низкая задержка"},"outbounds":[{"tag":"proxy","protocol":"vless","settings":{"vnext":[{"address":"de.example.com","port":443,"users":[{"id":"u"}]}]}}]},
          {"remarks":"⚡ Автовыбор","outbounds":[{"tag":"p1","protocol":"vless","settings":{"vnext":[{"address":"a.example.com","port":443,"users":[{"id":"u"}]}]}},{"tag":"p2","protocol":"vless","settings":{"vnext":[{"address":"b.example.com","port":443,"users":[{"id":"u"}]}]}}],"routing":{"balancers":[{"tag":"bal","selector":["p"]}]}}
        ]
    """.trimIndent()

    @Test
    fun skipsCompatProbeWhenPrimaryAlreadyHasBalancerAndDescriptions() {
        var compatCalls = 0
        val loaded = SubscriptionDelivery.load(
            main,
            "sub",
            null,
            fetch = { FetchResponse(true, 200, body = fullExtendedJson) },
            fetchCompat = { compatCalls++; error("Should not probe compat") },
        ).getOrThrow()
        assertEquals(0, compatCalls)
        assertFalse(loaded.usedCompatUserAgent)
        assertFalse(loaded.compatProbed)
        assertTrue(loaded.subscription.nodes.any { it.isAuto })
        assertTrue(loaded.subscription.nodes.any { it.description == "Низкая задержка" })
    }

    @Test
    fun upgradesToCompatWhenPrimaryLacksBalancerOrDescription() {
        var compatUrl: String? = null
        val loaded = SubscriptionDelivery.load(
            main,
            "sub",
            null,
            fetch = { response() },
            fetchCompat = { url ->
                compatUrl = url
                FetchResponse(true, 200, body = fullExtendedJson)
            },
        ).getOrThrow()
        assertEquals(main, compatUrl)
        assertTrue(loaded.usedCompatUserAgent)
        assertTrue(loaded.compatProbed)
        assertEquals(2, loaded.subscription.nodes.size)
        assertTrue(loaded.subscription.nodes.any { it.isAuto })
        assertTrue(loaded.subscription.nodes.any { it.description == "Низкая задержка" })
    }

    @Test
    fun keepsPrimaryWhenCompatFailsOrDoesNotImprove() {
        for (compatReply in listOf(FetchResponse(status = 500), response())) {
            val loaded = SubscriptionDelivery.load(
                main,
                "sub",
                null,
                fetch = { response() },
                fetchCompat = { compatReply },
            ).getOrThrow()
            assertFalse(loaded.usedCompatUserAgent)
            assertTrue(loaded.compatProbed)
            assertEquals(1, loaded.subscription.nodes.size)
        }
    }

    @Test
    fun cachedCompatUsesSingleRequestAndFallsBackToPrimaryWhenCompatDegrades() {
        var primaryCalls = 0
        var compatCalls = 0
        val fast = SubscriptionDelivery.load(
            main,
            "sub",
            null,
            fetch = { primaryCalls++; response() },
            preferCompat = true,
            fetchCompat = { compatCalls++; FetchResponse(true, 200, body = fullExtendedJson) },
        ).getOrThrow()
        assertEquals(0, primaryCalls)
        assertEquals(1, compatCalls)
        assertTrue(fast.usedCompatUserAgent)

        val fallback = SubscriptionDelivery.load(
            main,
            "sub",
            null,
            fetch = { primaryCalls++; FetchResponse(true, 200, body = fullExtendedJson) },
            preferCompat = true,
            fetchCompat = { compatCalls++; FetchResponse(status = 403) },
        ).getOrThrow()
        assertEquals(1, primaryCalls)
        assertEquals(2, compatCalls)
        assertFalse(fallback.usedCompatUserAgent)
        assertTrue(fallback.compatProbed)
    }
}
