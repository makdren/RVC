package app.rvc.core

import app.rvc.core.model.Protocol
import app.rvc.core.parser.Base64Util
import app.rvc.core.parser.LinkParser
import app.rvc.core.parser.SubscriptionParser
import app.rvc.core.parser.VeilLink
import app.rvc.core.routing.RoutingProfile
import app.rvc.core.xray.BuildOptions
import app.rvc.core.xray.XrayConfigBuilder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VeilLinkTest {
    private val v05Vector =
        "veil://eyJTZXJ2ZXJzIjpbeyJUeXBlIjoicmVhbGl0eSIsIkFkZHIiOiIyMDMuMC4xMTMuNzo0NDMifV0sIlNlcnZlclN0YXRpY0tleUI2NCI6ImMyVnlkbVZ5IiwiU3RhdGljS2V5SW5saW5lQjY0IjoiWTJ4cFpXNTAifQ"

    @Test
    fun parsesSingleNodeVectorAndFragment() {
        val node = LinkParser.parse("$v05Vector#%F0%9F%87%A9%F0%9F%87%AA%20Veil%20DE?serverDescription=VmVpbCBub2Rl")!!
        assertEquals(Protocol.VEIL, node.protocol)
        assertTrue(node.usesVeilEngine)
        assertEquals("203.0.113.7", node.address)
        assertEquals(443, node.port)
        assertEquals("🇩🇪 Veil DE", node.name)
        assertEquals("Veil node", node.description)
        assertEquals("reality", node.params["transports"])
        assertEquals(v05Vector, node.raw)
        assertNull(node.securityIssue)
        assertEquals(listOf("Veil", "Reality"), node.tags)
        assertEquals("Veil node", node.subtitle)

        val noDesc = LinkParser.parse(v05Vector)!!
        assertEquals("203.0.113.7:443", noDesc.name)
        assertEquals("Veil · Reality", noDesc.subtitle)
    }

    @Test
    fun parsesMultiNodeLinkWithAndWithoutIds() {
        val json = """
            {
              "Nodes": [
                {
                  "ID": "n1",
                  "Name": "🇩🇪 Frankfurt",
                  "Group": "Germany",
                  "ServerStaticKeyB64": "a2V5MQ==",
                  "Servers": [
                    {"Type": "reality", "Addr": "de1.example.com:443", "SNI": "www.microsoft.com"},
                    {"Type": "quic", "Addr": "de1.example.com:18443"}
                  ]
                },
                {
                  "Name": "🇳🇱 Amsterdam",
                  "Group": "Netherlands",
                  "ServerStaticKeyB64": "a2V5Mg==",
                  "Servers": [
                    {"Type": "quic", "Addr": "nl1.example.com:18443"}
                  ]
                }
              ],
              "StaticKeyInlineB64": "Y2xpZW50S2V5"
            }
        """.trimIndent()
        val link = "veil://" + Base64Util.encodeUrlSafe(json)
        val nodes = LinkParser.parseAll(link, "sub-1")
        assertEquals(2, nodes.size)

        val n1 = nodes[0]
        assertEquals(Protocol.VEIL, n1.protocol)
        assertEquals("🇩🇪 Frankfurt", n1.name)
        assertEquals("Germany", n1.description)
        assertEquals("n1", n1.params["veil_node"])
        assertEquals("reality,quic", n1.params["transports"])
        assertNull(n1.params["udp_only"])
        assertEquals(listOf("de1.example.com"), VeilLink.veilHosts(n1))
        assertEquals(listOf("Veil", "Reality", "QUIC"), n1.tags)

        val n2 = nodes[1]
        assertEquals("🇳🇱 Amsterdam", n2.name)
        assertEquals("#2", n2.params["veil_node"])
        assertEquals("1", n2.params["udp_only"])
        assertEquals(link, n2.raw)

        val sub = SubscriptionParser.parse(Base64Util.encode(link.encodeToByteArray()), "sub-1")
        assertEquals(2, sub.nodes.size)
        assertEquals("sub-1", sub.nodes[0].sourceId)
    }

    @Test
    fun rejectsOldFormatAndMissingInlineKey() {
        assertTrue(VeilLink.parse("veil://reality?addr=203.0.113.7:443&sni=www.microsoft.com&pbk=abc").isEmpty())
        val noUserKey = "veil://" + Base64Util.encodeUrlSafe("""{"Servers":[{"Type":"quic","Addr":"1.2.3.4:443"}],"ServerStaticKeyB64":"a2V5"}""")
        assertNull(LinkParser.parse(noUserKey))
    }

    @Test
    fun deepLinksImportDataAndBridgeConfig() {
        val deep = DeepLinks.parse(v05Vector) as DeepLink.ImportNodes
        assertEquals(v05Vector, deep.text)
        val imported = ImportData.parse(v05Vector) as DeepLink.ImportNodes
        assertEquals(v05Vector, imported.text)

        val rawNode = LinkParser.parse(
            "veil://" + Base64Util.encodeUrlSafe(
                """{"Servers":[{"Type":"wss","Addr":"edge.example.com:443"}],"ServerStaticKeyB64":"a2V5","StaticKeyInlineB64":"dXNlcg=="}""",
            ),
        )!!
        val bridge = XrayConfigBuilder.veilBridgeNode(rawNode, 41234, "u123", "p456")
        assertEquals(Protocol.SOCKS, bridge.protocol)
        assertEquals("127.0.0.1", bridge.address)
        assertEquals(41234, bridge.port)

        val xrayJson = XrayConfigBuilder.build(
            bridge,
            BuildOptions(routing = RoutingProfile.GLOBAL, extraDirectDomains = VeilLink.veilHosts(rawNode)),
        )
        val root = Json.parseToJsonElement(xrayJson).jsonObject
        val socksOutbound = root["outbounds"]!!.jsonArray.first().jsonObject
        assertEquals("socks", socksOutbound["protocol"]!!.jsonPrimitive.content)
        val dnsServers = root["dns"]!!.jsonObject["servers"]!!.jsonArray
        assertTrue(dnsServers.toString().contains("full:edge.example.com"))
    }
}
