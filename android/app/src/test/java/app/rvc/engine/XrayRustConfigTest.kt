package app.rvc.engine

import app.rvc.core.model.Protocol
import app.rvc.core.model.ProxyNode
import app.rvc.core.xray.BuildOptions
import app.rvc.core.xray.XrayConfigBuilder
import app.rvc.data.AppSettings
import app.rvc.data.CoreEngine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XrayRustConfigTest {
    private val vlessNode = ProxyNode(
        id = "test-1",
        protocol = Protocol.VLESS,
        name = "Test DE",
        address = "1.2.3.4",
        port = 443,
        secret = "11111111-1111-1111-1111-111111111111",
        params = mapOf(
            "type" to "tcp",
            "security" to "reality",
            "sni" to "example.com",
            "pbk" to "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
            "sid" to "1234abcd",
            "flow" to "xtls-rprx-vision",
        ),
        raw = "",
    )

    @Test
    fun prepareAdaptsDnsTunAndFreedomForXrayRust() {
        val raw = XrayConfigBuilder.build(vlessNode, BuildOptions())
        val prepared = XrayRustConfig.prepare(raw, forTest = false)
        val obj = Json.parseToJsonElement(prepared).jsonObject

        assertFalse("stats should be stripped", "stats" in obj)
        assertFalse("api should be stripped", "api" in obj)
        assertFalse("metrics should be stripped", "metrics" in obj)

        // DNS serveStale requires explicit bounded serveExpiredTTL
        val dns = obj["dns"]!!.jsonObject
        assertEquals(86400, dns["serveExpiredTTL"]?.jsonPrimitive?.int)
        assertTrue("DNS anchor should be enabled for default config", XrayRustConfig.hasLocalDns(prepared))

        // TUN inbound strips mtu/name and keeps only userLevel
        val tun = obj["inbounds"]!!.jsonArray.first().jsonObject
        val tunSettings = tun["settings"]!!.jsonObject
        assertNull("tun settings should not contain mtu", tunSettings["mtu"])
        assertNull("tun settings should not contain name", tunSettings["name"])
        assertEquals(0, tunSettings["userLevel"]?.jsonPrimitive?.int)

        // Freedom outbound migrates domainStrategy to streamSettings.sockopt.domainStrategy
        val freedom = obj["outbounds"]!!.jsonArray.map { it.jsonObject }.first { it["protocol"]?.jsonPrimitive?.content == "freedom" }
        assertNull("freedom settings should not contain domainStrategy", freedom["settings"]?.jsonObject?.get("domainStrategy"))
        assertEquals(
            "UseIPv4",
            freedom["streamSettings"]?.jsonObject?.get("sockopt")?.jsonObject?.get("domainStrategy")?.jsonPrimitive?.content,
        )
        assertEquals("proxy", XrayRustConfig.primaryProxyTag(prepared))
        val directFirst = """{"outbounds":[{"tag":"direct","protocol":"freedom"},{"tag":"vless-eu","protocol":"vless"}]}"""
        assertEquals("vless-eu", XrayRustConfig.primaryProxyTag(directFirst))
    }

    @Test
    fun prepareForTestInjectsTunInboundWhenMissing() {
        val raw = XrayConfigBuilder.build(vlessNode, BuildOptions(routing = null), forTest = true)
        val rawObj = Json.parseToJsonElement(raw).jsonObject
        assertFalse("raw test config omits inbounds", "inbounds" in rawObj)

        val prepared = XrayRustConfig.prepare(raw, forTest = true)
        val obj = Json.parseToJsonElement(prepared).jsonObject
        val inbounds = obj["inbounds"]?.jsonArray
        assertNotNull("prepared test config must include inbounds", inbounds)
        assertEquals(1, inbounds!!.size)
        assertEquals("tun", inbounds[0].jsonObject["protocol"]?.jsonPrimitive?.content)
        assertFalse("test config has no local DNS", XrayRustConfig.hasLocalDns(prepared))
    }

    @Test
    fun legacyAppSettingsDefaultsToXrayCore() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val decoded = json.decodeFromString(AppSettings.serializer(), """{"mtu":8500,"ipv6":false,"autoFailover":true}""")
        assertEquals(CoreEngine.XRAY, decoded.coreEngine)
        assertTrue("interactiveGlass should default to true", decoded.interactiveGlass)

        val encoded = json.encodeToString(
            AppSettings.serializer(),
            decoded.copy(coreEngine = CoreEngine.XRAY_RUST, interactiveGlass = false),
        )
        val roundTrip = json.decodeFromString(AppSettings.serializer(), encoded)
        assertEquals(CoreEngine.XRAY_RUST, roundTrip.coreEngine)
        assertFalse("interactiveGlass=false should round-trip", roundTrip.interactiveGlass)
    }

    @Test
    fun formatUpdatedAtFormatsTimestampAndEmptyState() {
        assertEquals("не обновлялась", app.rvc.ui.formatUpdatedAt(0L))
        val formatted = app.rvc.ui.formatUpdatedAt(1_700_000_000_000L)
        assertTrue("unexpected format: $formatted", Regex("""\d{2}\.\d{2}\.\d{4}, \d{2}:\d{2}""").matches(formatted))

        assertEquals("не обновлялась", app.rvc.ui.formatUpdatedAtDisplay(0L, compact = true))
        val fullDisplay = app.rvc.ui.formatUpdatedAtDisplay(1_700_000_000_000L, compact = false)
        assertTrue("unexpected full display: $fullDisplay", Regex("""\d{2}\.\d{2}\.\d{4},\u00A0\d{2}:\d{2}""").matches(fullDisplay))

        val now = 1_700_000_000_000L
        val sameDay = app.rvc.ui.formatUpdatedAtDisplay(now - 5 * 60_000L, compact = true, now = now)
        assertTrue("unexpected same-day display: $sameDay", Regex("""сегодня,\u00A0\d{2}:\d{2}""").matches(sameDay))

        val sameYear = app.rvc.ui.formatUpdatedAtDisplay(now - 10 * 86_400_000L, compact = true, now = now)
        assertTrue("unexpected same-year display: $sameYear", Regex("""\d{2}\.\d{2},\u00A0\d{2}:\d{2}""").matches(sameYear))

        val otherYear = app.rvc.ui.formatUpdatedAtDisplay(now - 400L * 86_400_000L, compact = true, now = now)
        assertTrue("unexpected other-year display: $otherYear", Regex("""\d{2}\.\d{2}\.\d{2},\u00A0\d{2}:\d{2}""").matches(otherYear))
    }

    @Test
    fun prepareNormalizesRealityShortIdSendThroughFakeDnsAndEmptyRule() {
        val raw = """
            {
              "reverse": null,
              "fakedns": [{"ipPool": "198.18.0.0/15", "poolSize": 65535}],
              "dns": {
                "servers": [
                  {"address": "fakedns"},
                  "https://1.1.1.1/dns-query",
                  {"address": "77.88.8.8", "domains": ["geosite:category-ru"]}
                ],
                "serveStale": true
              },
              "outbounds": [
                {
                  "tag": "proxy-1",
                  "protocol": "vless",
                  "sendThrough": null,
                  "streamSettings": {
                    "network": "xhttp",
                    "security": "reality",
                    "realitySettings": {
                      "serverName": "example.com",
                      "publicKey": "AAAA+BBB/CCC==",
                      "spiderX": "custom"
                    },
                    "xhttpSettings": {
                      "extra": {
                        "downloadSettings": {
                          "security": "reality",
                          "realitySettings": {
                            "serverName": "dl.example.com",
                            "publicKey": "AAAA==",
                            "shortId": null
                          }
                        }
                      }
                    }
                  }
                }
              ],
              "routing": {
                "rules": [
                  {"type": "field", "outboundTag": "proxy-1"}
                ]
              }
            }
        """.trimIndent()

        val prepared = XrayRustConfig.prepare(raw, forTest = false)
        val obj = Json.parseToJsonElement(prepared).jsonObject

        assertFalse("null reverse should be stripped", "reverse" in obj)
        assertFalse("incompatible fakedns should be removed", "fakedns" in obj)
        val dnsServers = obj["dns"]!!.jsonObject["servers"]!!.jsonArray
        assertEquals(2, dnsServers.size)

        val outbound = obj["outbounds"]!!.jsonArray.first().jsonObject
        assertFalse("sendThrough must be stripped even if null", "sendThrough" in outbound)
        val reality = outbound["streamSettings"]!!.jsonObject["realitySettings"]!!.jsonObject
        assertEquals("", reality["shortId"]?.jsonPrimitive?.content)
        assertEquals("AAAA-BBB_CCC", reality["publicKey"]?.jsonPrimitive?.content)
        assertEquals("/custom", reality["spiderX"]?.jsonPrimitive?.content)

        val dlReality = outbound["streamSettings"]!!.jsonObject["xhttpSettings"]!!.jsonObject["extra"]!!
            .jsonObject["downloadSettings"]!!.jsonObject["realitySettings"]!!.jsonObject
        assertEquals("", dlReality["shortId"]?.jsonPrimitive?.content)
        assertEquals("AAAA", dlReality["publicKey"]?.jsonPrimitive?.content)

        val rule = obj["routing"]!!.jsonObject["rules"]!!.jsonArray.first().jsonObject
        assertEquals("tcp,udp", rule["network"]?.jsonPrimitive?.content)
    }

    @Test
    fun prepareStripsChainingFromDnsBlackholeAndLoopbackOutbounds() {
        val raw = """
            {
              "outbounds": [
                {"tag": "proxy", "protocol": "vless"},
                {
                  "tag": "dns-out",
                  "protocol": "dns",
                  "proxySettings": {"tag": "proxy", "transportLayer": true},
                  "streamSettings": {"sockopt": {"dialerProxy": "proxy", "mark": 255}}
                },
                {
                  "tag": "block",
                  "protocol": "blackhole",
                  "streamSettings": {"sockopt": {"dialerProxy": "proxy"}}
                }
              ]
            }
        """.trimIndent()

        val prepared = XrayRustConfig.prepare(raw, forTest = false)
        val outbounds = Json.parseToJsonElement(prepared).jsonObject["outbounds"]!!.jsonArray.map { it.jsonObject }
        val dnsOut = outbounds.first { it["tag"]?.jsonPrimitive?.content == "dns-out" }
        assertFalse("dns-out must not keep proxySettings", "proxySettings" in dnsOut)
        val dnsSockopt = dnsOut["streamSettings"]!!.jsonObject["sockopt"]!!.jsonObject
        assertFalse("dns-out must not keep dialerProxy", "dialerProxy" in dnsSockopt)
        assertEquals(255, dnsSockopt["mark"]?.jsonPrimitive?.int)

        val block = outbounds.first { it["tag"]?.jsonPrimitive?.content == "block" }
        assertNull("empty streamSettings on blackhole should be removed", block["streamSettings"])
    }
}
