package app.rvc.core

import app.rvc.core.parser.LinkParser
import app.rvc.core.xray.BuildOptions
import app.rvc.core.xray.ProxyListen
import app.rvc.core.xray.XrayConfigBuilder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProxyModeTest {
    private val node = LinkParser.parse("vless://id@1.2.3.4:443?security=none#X")!!

    private fun build(proxy: ProxyListen?, raw: Boolean = false): JsonObject {
        val n = if (raw) node.copy(raw = """{"outbounds":[{"tag":"proxy","protocol":"vless"},{"tag":"direct","protocol":"freedom"}]}""") else node
        return Json.parseToJsonElement(XrayConfigBuilder.build(n, BuildOptions(proxy = proxy))).jsonObject
    }

    @Test
    fun lanRequiresPassword() {
        assertFailsWith<IllegalArgumentException> { build(ProxyListen(10808, 10809, lan = true, user = "", pass = "")) }
        val cfg = build(ProxyListen(10808, 10809, lan = true, user = "rvc", pass = "secret"))
        val inbound = cfg["inbounds"]!!.jsonArray[0].jsonObject
        assertEquals("0.0.0.0", inbound["listen"]!!.jsonPrimitive.content)
        assertEquals("password", inbound["settings"]!!.jsonObject["auth"]!!.jsonPrimitive.content)
    }

    @Test
    fun distinctProtocolsAndRoutingApplyToBothPorts() {
        val proxy = ProxyListen(ProxyListen.DEFAULT_SOCKS_PORT, ProxyListen.DEFAULT_HTTP_PORT, false, "rvc", "secret")
        val providerNode = node.copy(raw = """
            {"inbounds":[{"tag":"provider-socks","protocol":"socks"},{"tag":"provider-http","protocol":"http"}],
             "outbounds":[{"tag":"proxy","protocol":"vless"},{"tag":"direct","protocol":"freedom"}],
             "routing":{"rules":[{"inboundTag":["provider-socks","provider-http"],"domain":["domain:example.org"],"outboundTag":"direct"}]}}
        """.trimIndent())
        for (source in listOf(node, providerNode)) {
            val config = Json.parseToJsonElement(XrayConfigBuilder.build(source, BuildOptions(proxy = proxy))).jsonObject
            val inbounds = config.getValue("inbounds").jsonArray.map { it.jsonObject }
            assertEquals(listOf("socks", "http"), inbounds.map { it.getValue("protocol").jsonPrimitive.content })
            assertEquals(listOf("10808", "10809"), inbounds.map { it.getValue("port").jsonPrimitive.content })
            assertTrue(inbounds.all { it.getValue("listen").jsonPrimitive.content == "127.0.0.1" })
            inbounds.forEach { inbound ->
                val account = inbound.getValue("settings").jsonObject.getValue("accounts").jsonArray.single().jsonObject
                assertEquals("rvc", account.getValue("user").jsonPrimitive.content)
                assertEquals("secret", account.getValue("pass").jsonPrimitive.content)
            }
            val tags = inbounds.map { it.getValue("tag").jsonPrimitive.content }.toSet()
            val rules = config.getValue("routing").jsonObject.getValue("rules").jsonArray.map { it.jsonObject }
            val scopedRules = rules.filter {
                it["port"]?.jsonPrimitive?.content == "53" ||
                    it["outboundTag"]?.jsonPrimitive?.content == "block" && "inboundTag" in it ||
                    it["domain"]?.jsonArray?.any { domain -> domain.jsonPrimitive.content == "domain:example.org" } == true
            }
            assertEquals(if (source == providerNode) 4 else 3, scopedRules.size)
            scopedRules.forEach { rule ->
                assertEquals(tags, rule.getValue("inboundTag").jsonArray.map { it.jsonPrimitive.content }.toSet())
            }
        }
        assertFailsWith<IllegalArgumentException> { build(proxy.copy(httpPort = proxy.socksPort)) }
        assertEquals("tun", build(null).getValue("inbounds").jsonArray.single().jsonObject.getValue("protocol").jsonPrimitive.content)
    }

    @Test
    fun loopbackBlockedOnlyInProxyMode() {
        for (raw in listOf(false, true)) {
            val proxied = build(ProxyListen(10808, 10809, lan = true, user = "u", pass = "p"), raw).toString()
            assertTrue("127.0.0.0/8" in proxied && "finalRules" in proxied, "raw=$raw")
            assertTrue("\"blackhole\"" in proxied, "raw=$raw")
            val tun = build(null, raw).toString()
            assertFalse("finalRules" in tun, "raw=$raw")
        }
    }
}
