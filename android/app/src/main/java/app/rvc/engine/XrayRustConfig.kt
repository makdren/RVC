package app.rvc.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Адаптация JSON-конфигурации от [app.rvc.core.xray.XrayConfigBuilder] под строгий парсер xray-rust.
 *
 * xray-rust принимает основной формат Xray-core (v26.11.9), включая `tun` inbound, `dns`, `fakedns`,
 * `routing`, `balancers`, `observatory`, `finalmask` и `fragment`/`noises`, но строже Xray-core:
 * - требует строковый `realitySettings.shortId` (в Xray-core поле опционально и по умолчанию `""`);
 * - требует unpadded base64url для `publicKey`/`mldsa65Verify` и ведущий `/` для непустого `spiderX`;
 * - запрещает `outbounds[].sendThrough` (даже `null`) и `tlsSettings.disableSystemRoot=true` без пина;
 * - требует явный `dns.serveExpiredTTL` в диапазоне `1..86400` при `dns.serveStale = true`;
 * - не допускает `fakedns` вместе с доменными серверами/`localhost` в `dns.servers`;
 * - выдаёт предупреждения на `stats`/`api`/`metrics`, `tun.settings.mtu`/`name` и `freedom.settings.domainStrategy`;
 * - для тестовых конфигов без `inbounds` (замер задержки через `probeOutboundUrl`) нужен явный массив `inbounds`.
 */
object XrayRustConfig {
    private const val DEFAULT_SERVE_EXPIRED_TTL = 86_400
    private val json = Json { ignoreUnknownKeys = true }
    private val STRIP_TOP_LEVEL = setOf("stats", "api", "metrics")
    private val SERVICE_OUTBOUNDS = setOf("freedom", "blackhole", "dns", "loopback")
    private val CHAIN_FORBIDDEN_OUTBOUNDS = setOf("dns", "blackhole", "loopback")
    private val XHTTP_KEYS = listOf("xhttpSettings", "splithttpSettings")
    private val REALITY_B64_KEYS = listOf("publicKey", "mldsa65Verify")
    private val ROUTING_CONDITIONS = setOf(
        "inboundTag", "network", "port", "domain", "domains", "ip",
        "sourceIP", "source", "sourcePort", "localIP", "localPort",
        "user", "protocol", "attrs", "localOS",
    )

    /**
     * Тег первого прокси-outbound'а (не freedom/blackhole/dns/loopback) для `probeOutboundUrl`,
     * чтобы проверка туннеля и пинг работали даже в `XRAY_JSON`, где `direct` объявлен первым.
     */
    fun primaryProxyTag(configJson: String): String? {
        val root = runCatching { json.parseToJsonElement(configJson).jsonObject }.getOrNull() ?: return null
        val outbounds = root["outbounds"] as? JsonArray ?: return null
        return outbounds.asSequence()
            .filterIsInstance<JsonObject>()
            .firstOrNull { (it["protocol"] as? JsonPrimitive)?.contentOrNull?.lowercase() !in SERVICE_OUTBOUNDS }
            ?.let { (it["tag"] as? JsonPrimitive)?.contentOrNull }
            ?.takeIf { it.isNotBlank() }
    }

    fun prepare(rawConfig: String, forTest: Boolean = false): String {
        val root = runCatching { json.parseToJsonElement(rawConfig).jsonObject }.getOrNull() ?: return rawConfig
        val updated = LinkedHashMap(root)
        STRIP_TOP_LEVEL.forEach { updated.remove(it) }
        if (updated["reverse"] is JsonNull) updated.remove("reverse")

        (updated["dns"] as? JsonObject)?.let { dns ->
            val (patchedDns, droppedFakeDns) = patchDns(dns)
            updated["dns"] = patchedDns
            if (droppedFakeDns) {
                updated.remove("fakedns")
                updated.remove("fakeDns")
            }
        }
        (updated["inbounds"] as? JsonArray)?.let { updated["inbounds"] = patchInbounds(it) }
        (updated["outbounds"] as? JsonArray)?.let { updated["outbounds"] = patchOutbounds(it) }
        (updated["routing"] as? JsonObject)?.let { updated["routing"] = patchRouting(it) }

        if (forTest && "inbounds" !in updated) {
            // Замер задержки выполняется через XrayCore.probeOutboundUrl без открытия локальных портов.
            updated["inbounds"] = JsonArray(
                listOf(
                    buildJsonObject {
                        put("tag", "tun")
                        put("protocol", "tun")
                    },
                ),
            )
        }
        return JsonObject(updated).toString()
    }

    private fun patchDns(dns: JsonObject): Pair<JsonObject, Boolean> {
        val copy = LinkedHashMap(dns)
        var droppedFakeDns = false

        val serveStale = (copy["serveStale"] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() == true
        if (serveStale) {
            val disableCache = (copy["disableCache"] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() == true
            if (disableCache) {
                copy.remove("serveStale")
                copy.remove("serveExpiredTTL")
            } else {
                val ttl = (copy["serveExpiredTTL"] as? JsonPrimitive)?.intOrNull
                if (ttl == null || ttl !in 1..DEFAULT_SERVE_EXPIRED_TTL) {
                    copy["serveExpiredTTL"] = JsonPrimitive(DEFAULT_SERVE_EXPIRED_TTL)
                }
            }
        }

        val servers = copy["servers"] as? JsonArray
        if (servers != null && servers.isNotEmpty()) {
            fun isFakeDnsEntry(el: JsonElement): Boolean = when (el) {
                is JsonPrimitive -> el.isString && el.content.equals("fakedns", ignoreCase = true)
                is JsonObject -> (el["address"] as? JsonPrimitive)?.contentOrNull.equals("fakedns", ignoreCase = true)
                else -> false
            }
            val fakeIndex = servers.indexOfFirst(::isFakeDnsEntry)
            if (fakeIndex >= 0) {
                val fakeEntry = servers[fakeIndex]
                val fakeHasDomains = (fakeEntry as? JsonObject)?.get("domains")?.let {
                    (it as? JsonArray)?.isNotEmpty() == true || (it as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true
                } == true
                val otherIncompatible = servers.withIndex().any { (i, el) ->
                    i != fakeIndex && when (el) {
                        is JsonPrimitive -> el.isString && el.content.equals("localhost", ignoreCase = true)
                        is JsonObject -> {
                            val addr = (el["address"] as? JsonPrimitive)?.contentOrNull
                            val hasDomains = (el["domains"] as? JsonArray)?.isNotEmpty() == true ||
                                (el["domains"] as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true
                            addr.equals("localhost", ignoreCase = true) || hasDomains
                        }
                        else -> false
                    }
                }
                if (fakeIndex != 0 || fakeHasDomains || otherIncompatible) {
                    val withoutFake = servers.filterNot(::isFakeDnsEntry)
                    if (withoutFake.isNotEmpty()) {
                        copy["servers"] = JsonArray(withoutFake)
                        droppedFakeDns = true
                    }
                }
            }
        }

        return JsonObject(copy) to droppedFakeDns
    }

    private fun patchInbounds(inbounds: JsonArray): JsonArray = JsonArray(
        inbounds.map { item ->
            val obj = item as? JsonObject ?: return@map item
            val proto = (obj["protocol"] as? JsonPrimitive)?.contentOrNull
            if (proto != "tun") return@map obj
            val settings = obj["settings"] as? JsonObject ?: return@map obj
            val userLevel = settings["userLevel"]
            val copy = LinkedHashMap(obj)
            if (userLevel != null) {
                copy["settings"] = JsonObject(mapOf("userLevel" to userLevel))
            } else {
                copy.remove("settings")
            }
            JsonObject(copy)
        },
    )

    private fun patchOutbounds(outbounds: JsonArray): JsonArray = JsonArray(
        outbounds.map { item ->
            val obj = item as? JsonObject ?: return@map item
            val copy = LinkedHashMap(obj)
            // xray-rust отклоняет `sendThrough` при любом значении, включая `null`.
            copy.remove("sendThrough")

            val proto = (copy["protocol"] as? JsonPrimitive)?.contentOrNull?.lowercase()
            // Служебные outbound'ы (dns, blackhole, loopback) не являются TCP-носителями:
            // xray-rust отвергает их участие в цепочке, даже если proxySettings/dialerProxy стоят на dns-out.
            if (proto in CHAIN_FORBIDDEN_OUTBOUNDS) {
                copy.remove("proxySettings")
                (copy["streamSettings"] as? JsonObject)?.let { stream ->
                    val sockopt = stream["sockopt"] as? JsonObject
                    if (sockopt != null && "dialerProxy" in sockopt) {
                        val newSockopt = LinkedHashMap(sockopt).apply { remove("dialerProxy") }
                        val newStream = LinkedHashMap(stream)
                        if (newSockopt.isEmpty()) newStream.remove("sockopt") else newStream["sockopt"] = JsonObject(newSockopt)
                        if (newStream.isEmpty()) copy.remove("streamSettings") else copy["streamSettings"] = JsonObject(newStream)
                    }
                }
            }
            if (proto == "freedom") {
                val settings = copy["settings"] as? JsonObject
                val domainStrategy = settings?.get("domainStrategy") ?: settings?.get("targetStrategy")
                if (settings != null && domainStrategy != null) {
                    val newSettings = LinkedHashMap(settings).apply {
                        remove("domainStrategy")
                        remove("targetStrategy")
                    }
                    val stream = LinkedHashMap((copy["streamSettings"] as? JsonObject).orEmpty())
                    val sockopt = LinkedHashMap((stream["sockopt"] as? JsonObject).orEmpty())
                    if ("domainStrategy" !in sockopt) {
                        sockopt["domainStrategy"] = domainStrategy
                    }
                    stream["sockopt"] = JsonObject(sockopt)
                    if (newSettings.isEmpty()) copy.remove("settings") else copy["settings"] = JsonObject(newSettings)
                    copy["streamSettings"] = JsonObject(stream)
                }
            }

            (copy["streamSettings"] as? JsonObject)?.let { stream ->
                copy["streamSettings"] = patchStreamSettings(stream)
            }
            JsonObject(copy)
        },
    )

    private fun patchStreamSettings(stream: JsonObject): JsonObject {
        val copy = LinkedHashMap(stream)

        (copy["realitySettings"] as? JsonObject)?.let { reality ->
            copy["realitySettings"] = patchRealitySettings(reality)
        }
        (copy["tlsSettings"] as? JsonObject)?.let { tls ->
            copy["tlsSettings"] = patchTlsSettings(tls)
        }
        for (xhttpKey in XHTTP_KEYS) {
            (copy[xhttpKey] as? JsonObject)?.let { xhttp ->
                copy[xhttpKey] = patchXhttpSettings(xhttp)
            }
        }

        return JsonObject(copy)
    }

    private fun patchRealitySettings(reality: JsonObject): JsonObject {
        val copy = LinkedHashMap(reality)
        val shortId = copy["shortId"]
        if (shortId !is JsonPrimitive || !shortId.isString) {
            copy["shortId"] = JsonPrimitive("")
        }
        for (b64Key in REALITY_B64_KEYS) {
            val raw = (copy[b64Key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (!raw.isNullOrEmpty()) {
                val normalized = raw.trim().trimEnd('=').replace('+', '-').replace('/', '_')
                if (normalized != raw) copy[b64Key] = JsonPrimitive(normalized)
            }
        }
        when (val spiderX = copy["spiderX"]) {
            is JsonNull -> copy.remove("spiderX")
            is JsonPrimitive -> if (spiderX.isString && spiderX.content.isNotEmpty() && !spiderX.content.startsWith('/')) {
                copy["spiderX"] = JsonPrimitive("/${spiderX.content}")
            }
            else -> {}
        }
        return JsonObject(copy)
    }

    private fun patchTlsSettings(tls: JsonObject): JsonObject {
        val copy = LinkedHashMap(tls)
        copy.remove("allowInsecure")
        val disableRoot = (copy["disableSystemRoot"] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() == true
        val pinned = (copy["pinnedPeerCertSha256"] as? JsonPrimitive)?.contentOrNull
        if (disableRoot && pinned.isNullOrBlank()) {
            copy.remove("disableSystemRoot")
        }
        return JsonObject(copy)
    }

    private fun patchXhttpSettings(xhttp: JsonObject): JsonObject {
        val copy = LinkedHashMap(xhttp)
        (copy["downloadSettings"] as? JsonObject)?.let { dl ->
            copy["downloadSettings"] = patchStreamSettings(dl)
        }
        (copy["extra"] as? JsonObject)?.let { extra ->
            val dl = extra["downloadSettings"] as? JsonObject
            if (dl != null) {
                val extraCopy = LinkedHashMap(extra)
                extraCopy["downloadSettings"] = patchStreamSettings(dl)
                copy["extra"] = JsonObject(extraCopy)
            }
        }
        return JsonObject(copy)
    }

    private fun patchRouting(routing: JsonObject): JsonObject {
        val rules = routing["rules"] as? JsonArray ?: return routing
        var changed = false
        val patched = rules.map { item ->
            val rule = item as? JsonObject ?: return@map item
            val hasCondition = ROUTING_CONDITIONS.any { key ->
                val v = rule[key]
                v != null && v !is JsonNull
            }
            if (hasCondition) {
                rule
            } else {
                changed = true
                JsonObject(LinkedHashMap(rule).apply { put("network", JsonPrimitive("tcp,udp")) })
            }
        }
        if (!changed) return routing
        return JsonObject(LinkedHashMap(routing).apply { put("rules", JsonArray(patched)) })
    }

    /** Есть ли в конфиге активный DNS (servers или fakedns), чтобы включать DNS anchor 198.18.0.1. */
    fun hasLocalDns(rawConfig: String): Boolean {
        val root = runCatching { json.parseToJsonElement(rawConfig).jsonObject }.getOrNull() ?: return false
        val dns = root["dns"] as? JsonObject ?: return false
        val servers = dns["servers"] as? JsonArray
        if (servers != null && servers.isNotEmpty()) return true
        val fakeIp = dns["fakeIp"] as? JsonObject
        val enabled = (fakeIp?.get("enabled") as? JsonPrimitive)?.content?.toBooleanStrictOrNull() == true
        return enabled
    }
}
