package app.rvc.core.parser

import app.rvc.core.model.Protocol
import app.rvc.core.model.ProxyNode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Разбор ссылок Veil (`veil://<base64url(ClientConfig JSON)>[#Имя[?serverDescription=...]]`).
 *
 * Формат соответствует `github.com/redstone-md/veil/core/internal/sharelink`:
 * - односерверная ссылка: `Servers` + `ServerStaticKeyB64` + `StaticKeyInlineB64`;
 * - мультинодовая ссылка: `Nodes` (`ID`, `Name`, `Group`, `ServerStaticKeyB64`, `Servers`) + `StaticKeyInlineB64`.
 * Старые ссылки `veil://<transport>?addr=…` (до v0.2.1) отклоняются.
 */
object VeilLink {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val TCP_TRANSPORTS = setOf("reality", "wss")

    fun parse(raw: String, sourceId: String = ProxyNode.MANUAL_SOURCE): List<ProxyNode> {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("veil://", ignoreCase = true)) return emptyList()
        val beforeFragment = trimmed.substringBefore('#').trim().trimEnd('/')
        val fragment = trimmed.substringAfter('#', "")
        val payload = beforeFragment.substringAfter("://")
        // Ссылки до v0.2.1 вида veil://reality?addr=… не содержат base64url(JSON) и не поддерживаются.
        if (payload.isEmpty() || '?' in payload) return emptyList()

        val decoded = Base64Util.decodeToString(payload) ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(decoded).jsonObject }.getOrNull() ?: return emptyList()

        val inlineKey = root.strAny("StaticKeyInlineB64", "static_key_inline_b64")
        if (inlineKey.isNullOrBlank()) return emptyList()

        val (fragmentName, fragmentDesc) = LinkParser.splitFragment(fragment)
        val canonicalLink = "veil://$payload"

        val rawNodes = root.arrayAny("Nodes", "nodes")
        if (!rawNodes.isNullOrEmpty()) {
            val result = mutableListOf<ProxyNode>()
            rawNodes.forEachIndexed { idx, el ->
                val obj = el as? JsonObject ?: return@forEachIndexed
                val serverKey = obj.strAny("ServerStaticKeyB64", "server_static_key_b64") ?: return@forEachIndexed
                if (serverKey.isBlank()) return@forEachIndexed
                val servers = obj.arrayAny("Servers", "servers").orEmpty().filterIsInstance<JsonObject>()
                val nodeId = obj.strAny("ID", "id").takeIf { !it.isNullOrBlank() } ?: "#${idx + 1}"
                val group = obj.strAny("Group", "group").orEmpty().trim()
                val nodeName = obj.strAny("Name", "name").orEmpty().trim()
                val title = nodeName.ifBlank { group }.ifBlank { fragmentName }
                val desc = fragmentDesc ?: group.takeIf { it.isNotBlank() && !title.contains(it, ignoreCase = true) }
                buildNode(
                    canonicalLink = canonicalLink,
                    idSeed = "$canonicalLink#$nodeId",
                    servers = servers,
                    fallbackTitle = title,
                    description = desc,
                    veilNodeId = nodeId,
                    sourceId = sourceId,
                )?.let(result::add)
            }
            return result
        }

        val serverKey = root.strAny("ServerStaticKeyB64", "server_static_key_b64")
        if (serverKey.isNullOrBlank()) return emptyList()
        val servers = root.arrayAny("Servers", "servers").orEmpty().filterIsInstance<JsonObject>()
        return listOfNotNull(
            buildNode(
                canonicalLink = canonicalLink,
                idSeed = canonicalLink,
                servers = servers,
                fallbackTitle = fragmentName,
                description = fragmentDesc,
                veilNodeId = null,
                sourceId = sourceId,
            ),
        )
    }

    /** Домены серверов Veil из узла (IP-адреса исключены) для прямого DNS при запуске TUN. */
    fun veilHosts(node: ProxyNode): List<String> {
        val raw = buildList {
            node.params["hosts"]?.split(',')?.forEach { add(it.trim()) }
            add(node.address.trim())
        }
        return raw.asSequence()
            .map { it.removeSurrounding("[", "]") }
            .filter { it.isNotBlank() && !isIpLiteral(it) }
            .distinct()
            .toList()
    }

    private fun buildNode(
        canonicalLink: String,
        idSeed: String,
        servers: List<JsonObject>,
        fallbackTitle: String,
        description: String?,
        veilNodeId: String?,
        sourceId: String,
    ): ProxyNode? {
        data class Endpoint(val type: String, val host: String, val port: Int, val sni: String?)

        val endpoints = servers.mapNotNull { srv ->
            val type = srv.strAny("Type", "type")?.trim()?.lowercase().orEmpty()
            val addr = srv.strAny("Addr", "addr")?.trim().orEmpty()
            val (host, port) = LinkParser.parseHostPort(addr) ?: return@mapNotNull null
            if (type.isEmpty()) return@mapNotNull null
            val sni = srv.strAny("SNI", "sni")?.trim()?.takeIf { it.isNotEmpty() }
            Endpoint(type = type, host = host, port = port, sni = sni)
        }
        val primary = endpoints.firstOrNull() ?: return null
        val transports = endpoints.map { it.type }.distinct()
        val hosts = endpoints.map { it.host }.distinct()
        val hasTcpTransport = endpoints.any { it.type in TCP_TRANSPORTS }
        val firstSni = endpoints.firstNotNullOfOrNull { it.sni }

        return ProxyNode(
            id = LinkParser.nodeId(idSeed),
            protocol = Protocol.VEIL,
            name = fallbackTitle.ifBlank { "${primary.host}:${primary.port}" },
            address = primary.host,
            port = primary.port,
            secret = "",
            params = buildMap {
                if (transports.isNotEmpty()) put("transports", transports.joinToString(","))
                if (hosts.isNotEmpty()) put("hosts", hosts.joinToString(","))
                if (!hasTcpTransport) put("udp_only", "1")
                if (veilNodeId != null) put("veil_node", veilNodeId)
                if (firstSni != null) put("sni", firstSni)
            },
            raw = canonicalLink,
            sourceId = sourceId,
            description = description?.takeIf { it.isNotBlank() },
        )
    }

    private fun isIpLiteral(host: String): Boolean =
        host.all { it.isDigit() || it == '.' } || (':' in host && host.all { it.isLetterOrDigit() || it == ':' })

    private fun JsonObject.entryIgnoreCase(vararg keys: String): JsonElement? {
        for (k in keys) {
            this[k]?.let { return it }
        }
        val matched = entries.firstOrNull { (key, _) -> keys.any { key.equals(it, ignoreCase = true) } }
        return matched?.value
    }

    private fun JsonObject.strAny(vararg keys: String): String? =
        (entryIgnoreCase(*keys) as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.arrayAny(vararg keys: String): JsonArray? =
        entryIgnoreCase(*keys) as? JsonArray
}
