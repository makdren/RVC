package app.rvc.core.provider

import app.rvc.core.parser.ParsedSubscription
import app.rvc.core.parser.SubscriptionParser
import kotlinx.serialization.Serializable

@Serializable
data class FetchResponse(
    val ok: Boolean = false,
    val status: Int = 0,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val error: String? = null,
    val finalUrl: String? = null,
    val bytes: Long = 0,
    val elapsedMs: Long = 0,
)

object SubscriptionDelivery {
    data class Loaded(val subscription: ParsedSubscription, val migratedUrl: String?)

    private val endpoint = Regex("""(https?)://(\[[0-9a-f:.]+\]|[a-z0-9.-]+)(?::([0-9]{1,5}))?([/?][^#\s\\]*)?""", RegexOption.IGNORE_CASE)
    private val dnsName = Regex("""[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)*\.?""", RegexOption.IGNORE_CASE)

    private fun address(url: String): MatchResult? {
        if (url.any { it.code < 33 || it.code == 127 }) return null
        val match = endpoint.matchEntire(url) ?: return null
        val port = match.groupValues[3]
        return match.takeIf { port.isEmpty() || port.toInt() in 1..65535 }
    }

    fun migratedUrl(current: String, meta: ProviderMeta): String? {
        val base = current.substringBefore('#')
        val from = address(base)
        val full = meta.newUrl?.takeIf { address(it)?.groupValues?.get(1).equals("https", true) }
        val next = full ?: run {
            val old = from?.groupValues ?: return null
            val domain = meta.newDomain?.takeIf { it.length <= 253 && dnsName.matches(it) } ?: return null
            if (!old[1].equals("https", true) || old[2].equals(domain, true)) return null
            val port = old[3].let { if (it.isEmpty()) "" else ":$it" }
            "https://$domain$port${old[4]}"
        }
        if (next == base) return null
        val to = address(next)!!.groupValues
        val old = from?.groupValues
        val sameOrigin = old != null && old[1].equals(to[1], true) && old[2].equals(to[2], true) &&
            old[3].ifEmpty { "443" } == to[3].ifEmpty { "443" }
        val fragment = current.substringAfter('#', "")
        val preserved = if (sameOrigin) fragment else fragment.substringBefore('?')
        return if (preserved.isEmpty()) next else "$next#$preserved"
    }

    private fun backup(primary: String, value: String?): String? {
        val url = value?.takeUnless { it == primary } ?: return null
        val scheme = address(url)?.groupValues?.get(1) ?: return null
        if (primary.startsWith("https:", true) && !scheme.equals("https", true)) return null
        return url
    }

    fun load(
        current: String,
        sourceId: String,
        previousFallback: String?,
        fetch: (String) -> FetchResponse,
        fetchThroughTunnel: () -> FetchResponse? = { null },
    ): Result<Loaded> {
        val primary = current.substringBefore('#')
        fun inspect(response: FetchResponse, isPrimary: Boolean): Result<Loaded>? {
            val parsed = if (response.ok) SubscriptionParser.parse(response.body.orEmpty(), sourceId, response.headers) else null
            val meta = parsed?.meta ?: ProviderMeta.parse(response.headers.mapKeys { it.key.lowercase() })
            val restriction = when {
                meta.hwidMaxDevicesReached -> "Достигнут лимит устройств для подписки"
                meta.hwidNotSupported && parsed?.nodes.isNullOrEmpty() -> "Провайдер требует HWID"
                else -> null
            }
            if (restriction != null && (parsed == null || parsed.nodes.isEmpty())) return failure(restriction)
            if (isPrimary && response.status in listOf(404, 410)) return failure(httpMessage(response))
            if (parsed == null || (parsed.nodes.isEmpty() && parsed.notices.isEmpty())) return null
            val keptFallback = if (isPrimary) backup(primary, meta.fallbackUrl) else previousFallback
            val nextAddress = if (isPrimary && parsed.nodes.isNotEmpty()) migratedUrl(current, meta) else null
            val fallbackUrl = backup(nextAddress?.substringBefore('#') ?: primary, keptFallback)
            val raw = parsed.rawMeta - "fallback-url" + listOfNotNull(fallbackUrl?.let { "fallback-url" to it })
            return Result.success(Loaded(parsed.copy(meta = meta.copy(fallbackUrl = fallbackUrl), rawMeta = raw), nextAddress))
        }

        val original = fetch(primary)
        inspect(original, isPrimary = true)?.let { return it }
        // A working provider can announce a backup even while serving an error page.
        val announced = original.headers.entries.firstOrNull { it.key.equals("fallback-url", true) }?.value
        val candidate = backup(primary, announced) ?: backup(primary, previousFallback)
        if (candidate != null) {
            val standby = fetch(candidate)
            inspect(standby, isPrimary = false)?.let { result ->
                return result.map { loaded ->
                    val parsed = loaded.subscription
                    loaded.copy(subscription = parsed.copy(
                        meta = parsed.meta.copy(fallbackUrl = candidate),
                        rawMeta = parsed.rawMeta + ("fallback-url" to candidate),
                    ))
                }
            }
        }
        fetchThroughTunnel()?.let { reply ->
            inspect(reply, isPrimary = true)?.let { return it }
        }
        return failure(httpMessage(original))
    }

    private fun failure(message: String): Result<Loaded> = Result.failure(IllegalStateException(message))

    private fun httpMessage(response: FetchResponse): String = when {
        response.status == 404 -> "Подписка не найдена (404)"
        response.status == 410 -> "Подписка удалена (410)"
        response.ok && response.body.orEmpty().trimStart().startsWith("<") -> "Вместо подписки пришла веб-страница"
        response.ok -> "В подписке нет серверов"
        response.status > 0 -> "Сервер ответил HTTP ${response.status}"
        else -> response.error ?: "Не удалось загрузить подписку"
    }
}
