package app.rvc.core.provider

import app.rvc.core.model.isAuto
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
    data class Loaded(
        val subscription: ParsedSubscription,
        val migratedUrl: String?,
        val usedCompatUserAgent: Boolean = false,
        val compatProbed: Boolean = false,
    )

    private data class ChannelSuccess(val loaded: Loaded, val directUrl: String?)

    const val COMPAT_USER_AGENT = "Happ/1.0/RVC"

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
        preferCompat: Boolean = false,
        fetchCompat: ((String) -> FetchResponse)? = null,
        fetchCompatThroughTunnel: (() -> FetchResponse?)? = null,
    ): Result<Loaded> {
        val primary = current.substringBefore('#')

        fun inspect(response: FetchResponse, isPrimary: Boolean, usedFallbackUrl: String? = null): Result<Loaded>? {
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
            val keptFallback = if (isPrimary) backup(primary, meta.fallbackUrl) else (usedFallbackUrl ?: previousFallback)
            val nextAddress = if (isPrimary && parsed.nodes.isNotEmpty()) migratedUrl(current, meta) else null
            val fallbackUrl = backup(nextAddress?.substringBefore('#') ?: primary, keptFallback)
            val raw = parsed.rawMeta - "fallback-url" + listOfNotNull(fallbackUrl?.let { "fallback-url" to it })
            return Result.success(Loaded(parsed.copy(meta = meta.copy(fallbackUrl = fallbackUrl), rawMeta = raw), nextAddress))
        }

        fun fetchAttempt(urlFetch: (String) -> FetchResponse, tunnelFetch: () -> FetchResponse?): Result<ChannelSuccess> {
            val original = urlFetch(primary)
            inspect(original, isPrimary = true)?.let { res ->
                return res.map { ChannelSuccess(it, directUrl = primary) }
            }
            // A working provider can announce a backup even while serving an error page.
            val announced = original.headers.entries.firstOrNull { it.key.equals("fallback-url", true) }?.value
            val candidate = backup(primary, announced) ?: backup(primary, previousFallback)
            if (candidate != null) {
                val standby = urlFetch(candidate)
                inspect(standby, isPrimary = false, usedFallbackUrl = candidate)?.let { res ->
                    return res.map { ChannelSuccess(it, directUrl = candidate) }
                }
            }
            tunnelFetch()?.let { reply ->
                inspect(reply, isPrimary = true)?.let { res ->
                    return res.map { ChannelSuccess(it, directUrl = null) }
                }
            }
            return failure(httpMessage(original))
        }

        if (preferCompat && fetchCompat != null) {
            val compatAttempt = fetchAttempt(fetchCompat, fetchCompatThroughTunnel ?: { null })
            val compatSuccess = compatAttempt.getOrNull()
            if (compatSuccess != null && hasAnyExtended(compatSuccess.loaded.subscription)) {
                return Result.success(compatSuccess.loaded.copy(usedCompatUserAgent = true))
            }
            val primaryAttempt = fetchAttempt(fetch, fetchThroughTunnel)
            val primarySuccess = primaryAttempt.getOrNull()
            if (primarySuccess != null) {
                if (compatSuccess != null && compatImproves(primarySuccess.loaded.subscription, compatSuccess.loaded.subscription)) {
                    return Result.success(compatSuccess.loaded.copy(usedCompatUserAgent = true, compatProbed = true))
                }
                return Result.success(primarySuccess.loaded.copy(usedCompatUserAgent = false, compatProbed = true))
            }
            if (compatSuccess != null) return Result.success(compatSuccess.loaded.copy(usedCompatUserAgent = false, compatProbed = true))
            return compatAttempt.map { it.loaded }
        }

        val primaryAttempt = fetchAttempt(fetch, fetchThroughTunnel)
        val primarySuccess = primaryAttempt.getOrElse { return Result.failure(it) }
        val primaryLoaded = primarySuccess.loaded
        if (fetchCompat == null || !shouldProbeCompat(primaryLoaded.subscription)) {
            return Result.success(primaryLoaded.copy(usedCompatUserAgent = false))
        }

        val compatResponse = if (primarySuccess.directUrl != null) {
            fetchCompat(primarySuccess.directUrl)
        } else {
            fetchCompatThroughTunnel?.invoke()
        }
        val compatLoaded = compatResponse?.let {
            val usedFallback = primarySuccess.directUrl?.takeIf { url -> url != primary }
            inspect(it, isPrimary = usedFallback == null, usedFallbackUrl = usedFallback)?.getOrNull()
        }
        return if (compatLoaded != null && compatImproves(primaryLoaded.subscription, compatLoaded.subscription)) {
            Result.success(compatLoaded.copy(usedCompatUserAgent = true, compatProbed = true))
        } else {
            Result.success(primaryLoaded.copy(usedCompatUserAgent = false, compatProbed = true))
        }
    }

    private fun hasBalancer(sub: ParsedSubscription): Boolean = sub.nodes.any { it.isAuto }

    private fun hasDescriptions(sub: ParsedSubscription): Boolean = sub.nodes.any { !it.description.isNullOrBlank() }

    private fun hasAnyExtended(sub: ParsedSubscription): Boolean = hasBalancer(sub) || hasDescriptions(sub)

    private fun shouldProbeCompat(sub: ParsedSubscription): Boolean =
        sub.nodes.isNotEmpty() && (!hasBalancer(sub) || !hasDescriptions(sub))

    private fun compatImproves(primary: ParsedSubscription, compat: ParsedSubscription): Boolean {
        if (compat.nodes.isEmpty()) return false
        val primaryAuto = hasBalancer(primary)
        val primaryDesc = hasDescriptions(primary)
        val compatAuto = hasBalancer(compat)
        val compatDesc = hasDescriptions(compat)
        if (primaryAuto && !compatAuto) return false
        if (primaryDesc && !compatDesc) return false
        return (compatAuto && !primaryAuto) || (compatDesc && !primaryDesc)
    }

    private fun <T> failure(message: String): Result<T> = Result.failure(IllegalStateException(message))

    private fun httpMessage(response: FetchResponse): String = when {
        response.status == 404 -> "Подписка не найдена (404)"
        response.status == 410 -> "Подписка удалена (410)"
        response.ok && response.body.orEmpty().trimStart().startsWith("<") -> "Вместо подписки пришла веб-страница"
        response.ok -> "В подписке нет серверов"
        response.status > 0 -> "Сервер ответил HTTP ${response.status}"
        else -> response.error ?: "Не удалось загрузить подписку"
    }
}
