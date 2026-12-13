package app.rvc.core.parser

import app.rvc.core.model.Protocol
import app.rvc.core.model.ProxyNode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object SingBoxJson {
    private val protocols = mapOf(
        "vless" to Protocol.VLESS, "vmess" to Protocol.VMESS, "trojan" to Protocol.TROJAN,
        "shadowsocks" to Protocol.SHADOWSOCKS, "hysteria2" to Protocol.HYSTERIA2,
    )
    private val serviceTypes = setOf("direct", "block", "dns", "selector", "urltest")
    private val transportTypes = setOf("ws", "grpc", "httpupgrade")
    private val advancedTls = setOf("certificate", "certificate_path", "certificate_public_key_sha256", "client_certificate", "client_certificate_path",
        "client_key", "client_key_path", "ech", "min_version", "max_version", "cipher_suites", "curve_preferences", "disable_sni")

    fun outbounds(config: JsonObject): List<JsonObject>? {
        val entries = (config["outbounds"] as? JsonArray)?.filterIsInstance<JsonObject>() ?: return null
        return entries.takeIf { it.any { entry -> entry.string("type") != null && entry["protocol"] == null } }
    }

    fun isService(outbound: JsonObject): Boolean = outbound.string("type") in serviceTypes

    fun parse(outbound: JsonObject, sourceId: String): ProxyNode? {
        val protocol = protocols[outbound.string("type")] ?: return null
        val host = outbound.string("server")?.removeSurrounding("[", "]")?.takeIf { it.none { c -> c.isWhitespace() || c in "/?#@" } } ?: return null
        val port = outbound.string("server_port")?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val secret = outbound.string(if (protocol == Protocol.VLESS || protocol == Protocol.VMESS) "uuid" else "password") ?: return null
        if (outbound.string("detour") != null || outbound.obj("multiplex")?.enabled() == true ||
            outbound.string("packet_encoding")?.let { it != "xudp" } == true ||
            outbound.string("plugin") != null || outbound["server_ports"] != null || outbound["hop_interval"] != null) return null

        val params = LinkedHashMap<String, String>()
        outbound.string("flow")?.let { params["flow"] = it }
        if (protocol == Protocol.VMESS) {
            outbound.string("alter_id")?.let { params["aid"] = it }
            outbound.string("security")?.let { params["scy"] = it }
        }
        if (protocol == Protocol.SHADOWSOCKS) params["method"] = outbound.string("method") ?: return null
        val transport = outbound.obj("transport")
        if (transport != null) {
            val type = transport.string("type")?.takeIf { it in transportTypes } ?: return null
            if (protocol == Protocol.SHADOWSOCKS || protocol == Protocol.HYSTERIA2 ||
                transport.string("max_early_data")?.toIntOrNull()?.let { it > 0 } == true) return null
            val headers = transport.obj("headers").orEmpty()
            if (headers.keys.any { !it.equals("Host", ignoreCase = true) }) return null
            val hostHeader = headers.entries.firstOrNull { it.key.equals("Host", ignoreCase = true) }?.value
            val hostValue = when (hostHeader) {
                is JsonPrimitive -> hostHeader.contentOrNull
                is JsonArray -> (hostHeader.singleOrNull() as? JsonPrimitive)?.contentOrNull ?: return null
                else -> transport.string("host")
            }
            params["type"] = type
            hostValue?.let { params["host"] = it }
            transport.string("path")?.let { params["path"] = it }
            transport.string("service_name")?.let { params["serviceName"] = it }
        }
        val tls = outbound.obj("tls")
        if (tls?.enabled() == true) {
            if (protocol == Protocol.SHADOWSOCKS || tls.string("insecure") == "true" ||
                tls.keys.any { it in advancedTls }) return null
            val reality = tls.obj("reality")?.takeIf { it.enabled() }
            if (reality != null && protocol == Protocol.HYSTERIA2) return null
            params["security"] = if (reality != null) "reality" else "tls"
            tls.string("server_name")?.let { params["sni"] = it }
            val alpn = (tls["alpn"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            if (alpn.isNotEmpty()) params["alpn"] = alpn.joinToString(",")
            tls.obj("utls")?.takeIf { it.enabled() }?.string("fingerprint")?.let { params["fp"] = it }
            if (reality != null) {
                params["pbk"] = reality.string("public_key") ?: return null
                reality.string("short_id")?.let { params["sid"] = it }
            }
        } else if (protocol == Protocol.TROJAN) {
            params["security"] = "none"
        } else if (protocol == Protocol.HYSTERIA2) {
            return null
        }
        if (protocol == Protocol.HYSTERIA2) {
            outbound.obj("obfs")?.let {
                if (it.string("type") != "salamander") return null
                params["obfs"] = "salamander"
                params["obfs-password"] = it.string("password") ?: return null
            }
        }

        val name = outbound.string("tag") ?: "$host:$port"
        val raw = shareLink(protocol, host, port, secret, name, params)
        val id = LinkParser.parse(raw, sourceId)?.id ?: return null
        return ProxyNode(id, protocol, name, host, port, secret, params, raw, sourceId)
    }

    private fun shareLink(protocol: Protocol, host: String, port: Int, secret: String, name: String, params: Map<String, String>): String {
        if (protocol == Protocol.VMESS) {
            val config = buildJsonObject {
                put("v", "2"); put("ps", name); put("add", host); put("port", port); put("id", secret)
                put("aid", params["aid"] ?: "0"); put("scy", params["scy"] ?: "auto")
                put("net", params["type"] ?: "tcp")
                put("host", params["host"] ?: ""); put("path", params["serviceName"] ?: params["path"] ?: "")
                put("tls", params["security"] ?: ""); put("sni", params["sni"] ?: ""); put("fp", params["fp"] ?: "")
                put("alpn", params["alpn"] ?: ""); put("pbk", params["pbk"] ?: ""); put("sid", params["sid"] ?: "")
            }
            return "vmess://" + Base64Util.encodeUrlSafe(config.toString()) + "#" + percent(name)
        }
        val scheme = if (protocol == Protocol.SHADOWSOCKS) "ss" else protocol.name.lowercase()
        val credential = if (protocol == Protocol.SHADOWSOCKS) Base64Util.encodeUrlSafe("${params.getValue("method")}:$secret") else percent(secret)
        val query = params.filterKeys { protocol != Protocol.SHADOWSOCKS || it != "method" }
            .entries.joinToString("&") { (key, value) -> "$key=${percent(value)}" }
        val authority = if (':' in host) "[$host]" else host
        return "$scheme://$credential@$authority:$port" + (if (query.isEmpty()) "" else "?$query") + "#" + percent(name)
    }

    private fun percent(value: String): String = buildString {
        val hex = "0123456789ABCDEF"
        for (byte in value.encodeToByteArray()) {
            val code = byte.toInt() and 255
            val char = code.toChar()
            if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "-._~") append(char)
            else append('%').append(hex[code shr 4]).append(hex[code and 15])
        }
    }

    private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    private fun JsonObject.obj(key: String) = get(key) as? JsonObject
    private fun JsonObject.enabled() = string("enabled") == "true"
}
