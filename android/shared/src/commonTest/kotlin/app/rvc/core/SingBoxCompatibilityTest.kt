package app.rvc.core

import app.rvc.core.model.Protocol
import app.rvc.core.parser.LinkParser
import app.rvc.core.parser.SubscriptionParser
import app.rvc.core.xray.BuildOptions
import app.rvc.core.xray.XrayConfigBuilder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SingBoxCompatibilityTest {
    @Test
    fun importsSupportedServersAndKeepsProviderHeaders() {
        val parsed = SubscriptionParser.parse("""
            {"outbounds":[
                {"type":"urltest","tag":"Auto","outbounds":["🇫🇮 Finland"]},
                {"type":"vless","tag":"🇫🇮 Finland","server":"vless.example","server_port":443,"uuid":"830db398-4939-4dc8-84e2-75487162c51e",
                 "flow":"xtls-rprx-vision","tls":{"enabled":true,"server_name":"example.org","utls":{"enabled":true,"fingerprint":"chrome"},
                 "reality":{"enabled":true,"public_key":"fixture-key","short_id":"01234567"}}},
                {"type":"vmess","tag":"VMess","server":"vmess.example","server_port":443,"uuid":"830db398-4939-4dc8-84e2-75487162c51e","security":"auto",
                 "tls":{"enabled":true,"server_name":"vmess.example"},"transport":{"type":"grpc","service_name":"example"}},
                {"type":"trojan","tag":"Trojan","server":"tr.example","server_port":443,"password":"a+b @ ю",
                 "tls":{"enabled":true},"transport":{"type":"ws","path":"/path?a=b","headers":{"Host":"ws.example"}}},
                {"type":"shadowsocks","tag":"SS","server":"ss.example","server_port":8388,"method":"chacha20-ietf-poly1305","password":"fixture"},
                {"type":"hysteria2","tag":"HY2","server":"hy.example","server_port":443,"password":"fixture","tls":{"enabled":true},
                 "obfs":{"type":"salamander","password":"obfs"}},
                {"type":"tuic","tag":"Unsupported","server":"tuic.example","server_port":443}
            ]}
        """.trimIndent(), "fixture", mapOf("profile-title" to "Provider"))
        assertEquals(listOf(Protocol.VLESS, Protocol.VMESS, Protocol.TROJAN, Protocol.SHADOWSOCKS, Protocol.HYSTERIA2), parsed.nodes.map { it.protocol })
        assertEquals("Provider", parsed.meta.title)
        assertEquals(mapOf("sing-box/tuic" to 1), parsed.skipped)
        assertEquals("reality", parsed.nodes[0].security)
        assertEquals("fixture-key", parsed.nodes[0].params["pbk"])
        assertEquals("example", parsed.nodes[1].params["serviceName"])
        assertEquals("ws.example", parsed.nodes[2].params["host"])
        assertEquals("obfs", parsed.nodes[4].params["obfs-password"])
        for (node in parsed.nodes) {
            assertFalse(node.isJson)
            val roundTrip = assertNotNull(LinkParser.parse(node.raw))
            assertEquals(node.secret, roundTrip.secret)
            val built = Json.parseToJsonElement(XrayConfigBuilder.build(node)).jsonObject
            assertTrue(built.getValue("outbounds").jsonArray.isNotEmpty())
        }
    }

    @Test
    fun unsupportedChainsAndInsecureTlsDoNotBecomeDirectConnections() {
        val parsed = SubscriptionParser.parse("""
            {"outbounds":[
                {"type":"trojan","server":"a.example","server_port":443,"password":"a","detour":"chain"},
                {"type":"trojan","server":"b.example","server_port":443,"password":"b","tls":{"enabled":true,"insecure":true}}
            ]}
        """.trimIndent(), "fixture")
        assertTrue(parsed.nodes.isEmpty())
        assertEquals(2, parsed.skipped["sing-box/trojan"])
        assertTrue(parsed.notices.single().contains("sing-box"))
    }

    @Test
    fun convertsLegacyDnsBeforeXrayBuild() {
        val parsed = SubscriptionParser.parse("""
            {"outbounds":[
              {"protocol":"vless","tag":"proxy","settings":{"vnext":[{"address":"proxy.example","port":443,"users":[{"id":"fixture"}]}]}},
              {"protocol":"freedom","tag":"direct"}
             ],
             "routing":{"rules":[{"type":"field","network":"tcp,udp","outboundTag":"proxy"}]},
             "dns":{"rules":[{"domain":["geosite:category-ru","regexp:.*\\.(ru|рф)$"],"server":"local"}],"servers":[
               {"tag":"remote","address":"https://dns.quad9.net/dns-query","detour":"proxy"},
               {"tag":"local","address":"9.9.9.9","detour":"direct"}
             ]}
            }
        """.trimIndent(), "fixture")
        val config = Json.parseToJsonElement(XrayConfigBuilder.build(parsed.nodes.single(), BuildOptions())).jsonObject
        val dns = config.getValue("dns").jsonObject
        assertFalse("rules" in dns)
        val servers = dns.getValue("servers").jsonArray.map { it.jsonObject }
        assertEquals(listOf("local", "remote"), servers.map { it.getValue("tag").jsonPrimitive.content })
        assertEquals("true", servers[0].getValue("skipFallback").jsonPrimitive.content)
        assertEquals(listOf("geosite:category-ru", "regexp:.*\\.(ru|рф)$"), servers[0].getValue("domains").jsonArray.map { it.jsonPrimitive.content })
        val rules = config.getValue("routing").jsonObject.getValue("rules").jsonArray.map { it.jsonObject }
        assertEquals("direct", rules.first { (it["inboundTag"] as? JsonArray)?.toString() == "[\"local\"]" }.getValue("outboundTag").jsonPrimitive.content)
        assertEquals("proxy", rules.first { (it["inboundTag"] as? JsonArray)?.toString() == "[\"remote\"]" }.getValue("outboundTag").jsonPrimitive.content)
    }

    @Test
    fun rejectsUnrepresentableDnsPolicy() {
        val node = LinkParser.parse("vless://id@proxy.example:443")!!.copy(raw = """
            {"outbounds":[{"tag":"proxy","protocol":"vless"}],
             "dns":{"servers":[{"tag":"default","address":"9.9.9.9"}],
                    "rules":[{"rule_set":["geo"],"server":"default"}]}}
        """.trimIndent())
        assertTrue(assertFailsWith<IllegalStateException> { XrayConfigBuilder.build(node) }.message.orEmpty().contains("sing-box"))
    }

    @Test
    fun flattensLegacyOutboundSettingsAndBuildsFlatVless() {
        val generated = Json.parseToJsonElement(
            XrayConfigBuilder.build(LinkParser.parse("vless://11111111-1111-1111-1111-111111111111@v.example:443?flow=xtls-rprx-vision")!!)
        ).jsonObject
        val genSettings = generated.getValue("outbounds").jsonArray.first().jsonObject.getValue("settings").jsonObject
        assertEquals("v.example", genSettings.getValue("address").jsonPrimitive.content)
        assertEquals("11111111-1111-1111-1111-111111111111", genSettings.getValue("id").jsonPrimitive.content)
        assertTrue("vnext" !in genSettings)

        val legacyNode = LinkParser.parse("vless://id@proxy.example:443")!!.copy(raw = """
            {"outbounds":[
              {"tag":"proxy","protocol":"vless","settings":{"vnext":[{"address":"legacy.example","port":443,"users":[{"id":"uid-1","encryption":"none"}]}]}}
            ]}
        """.trimIndent())
        val patched = Json.parseToJsonElement(XrayConfigBuilder.build(legacyNode)).jsonObject
        val patchedSettings = patched.getValue("outbounds").jsonArray.first().jsonObject.getValue("settings").jsonObject
        assertEquals("legacy.example", patchedSettings.getValue("address").jsonPrimitive.content)
        assertEquals("uid-1", patchedSettings.getValue("id").jsonPrimitive.content)
        assertTrue("vnext" !in patchedSettings)
    }
}
