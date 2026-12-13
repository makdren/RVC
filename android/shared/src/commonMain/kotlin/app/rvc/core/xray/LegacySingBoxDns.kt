package app.rvc.core.xray

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Accepts the legacy sing-box DNS syntax sometimes used inside provider Xray templates. */
internal object LegacySingBoxDns {
    private val matchFields = setOf("domain", "domain_suffix", "domain_keyword", "domain_regex")
    private val xrayPrefixes = setOf("domain", "geosite", "ext", "full", "regexp", "keyword")

    fun convert(config: JsonObject): JsonObject {
        val dns = config["dns"] as? JsonObject ?: return config
        val servers = dns["servers"] as? JsonArray ?: return config
        val legacyRules = dns["rules"] as? JsonArray
        val hasDetours = servers.filterIsInstance<JsonObject>().any { "detour" in it }
        if (legacyRules == null && !hasDetours) return config

        val byTag = servers.associate { entry ->
            val server = entry as? JsonObject ?: unsupported("укажите тег каждого DNS-сервера")
            val tag = server["tag"].text() ?: unsupported("укажите тег каждого DNS-сервера")
            if ("type" in server) unsupported("для DNS-сервера укажите address")
            if (server["address"].text() == null) unsupported("укажите адрес DNS-сервера")
            tag to server
        }
        if (byTag.isEmpty() || byTag.size != servers.size) unsupported("теги DNS-серверов должны быть уникальными")

        val final = dns["final"].text() ?: byTag.keys.first()
        if (final !in byTag) unsupported("тег DNS по умолчанию не найден")
        val matched = LinkedHashMap<String, List<String>>()
        for (entry in legacyRules.orEmpty()) {
            val rule = entry as? JsonObject ?: unsupported("правило DNS должно быть объектом")
            if (rule.keys.any { it !in matchFields && it != "server" }) unsupported("поддерживаются только правила выбора DNS по домену")
            val fields = rule.keys.intersect(matchFields)
            if (fields.size != 1) unsupported("в правиле DNS укажите один вид доменного условия")
            val tag = rule["server"].text() ?: unsupported("в правиле DNS не указан сервер")
            if (tag !in byTag) unsupported("цель правила DNS не найдена в списке серверов")
            val field = fields.single()
            val values = when (val value = rule[field]) {
                is JsonArray -> value.map { it.text() ?: unsupported("пустое доменное условие") }
                else -> listOfNotNull(value.text())
            }
            if (values.isEmpty()) unsupported("пустое доменное условие")
            if (tag in matched && matched.keys.last() != tag) unsupported("несмежные правила одного DNS-сервера")
            matched[tag] = matched[tag].orEmpty() + values.map { domain ->
                when (field) {
                    "domain_suffix" -> "domain:" + domain.trimStart('.')
                    "domain_keyword" -> "keyword:$domain"
                    "domain_regex" -> "regexp:$domain"
                    else -> if (domain.substringBefore(':', "") in xrayPrefixes) domain else "full:$domain"
                }
            }
        }

        val routing = config["routing"] as? JsonObject ?: JsonObject(emptyMap())
        val outboundTags = (config["outbounds"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.get("tag").text() }.toSet() + "direct"
        val routes = mutableListOf<JsonObject>()
        val converted = (matched.keys + final + byTag.keys).distinct().map { tag ->
            val original = byTag.getValue(tag)
            val detour = original["detour"].text()
            if (detour != null) {
                val outbound = if (detour in outboundTags) detour else unsupported("выход DNS «$detour» отсутствует в конфигурации Xray")
                routes += buildJsonObject {
                    put("type", "field")
                    put("inboundTag", JsonArray(listOf(JsonPrimitive(tag))))
                    put("outboundTag", outbound)
                }
            }
            val fields = (original - "detour").toMutableMap()
            matched[tag]?.let { fields["domains"] = JsonArray(it.map(::JsonPrimitive)) }
            if (legacyRules != null) fields["skipFallback"] = JsonPrimitive(tag != final)
            JsonObject(fields)
        }
        val dnsFields = (dns - "rules" - "final") + ("servers" to JsonArray(converted))
        val routingFields = routing + ("rules" to JsonArray(routes + (routing["rules"] as? JsonArray).orEmpty()))
        return JsonObject(config + ("dns" to JsonObject(dnsFields)) + ("routing" to JsonObject(routingFields)))
    }

    private fun JsonElement?.text() = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    private fun unsupported(detail: String): Nothing = error("Не удалось преобразовать DNS sing-box: $detail")
}
