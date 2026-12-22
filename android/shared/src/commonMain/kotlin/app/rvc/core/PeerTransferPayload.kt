package app.rvc.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class TransferItem(
    val text: String,
    val title: String? = null,
    val name: String? = null,
    val hidden: Boolean = false,
)

@Serializable
data class TransferBundle(
    val v: Int = 1,
    val sender: String? = null,
    val items: List<TransferItem>,
)

object PeerTransferPayload {
    const val PREFIX = "rvc-transfer:v1:"
    const val MAX_ITEMS = 25
    private const val MAX_BYTES = 64_000

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun encode(
        items: List<TransferItem>,
        sender: String? = null,
        preferLegacySingle: Boolean = false,
    ): String {
        require(items.size in 1..MAX_ITEMS)
        val normalized = items.map { item ->
            val clean = item.text.trim()
            require(clean.isNotEmpty() && ImportData.parse(clean) != null)
            TransferItem(
                text = clean,
                title = item.title?.trim()?.take(80)?.ifBlank { null },
                name = item.name?.trim()?.take(80)?.ifBlank { null },
                hidden = item.hidden,
            )
        }
        val out = if (preferLegacySingle && normalized.size == 1 && !normalized[0].hidden) {
            normalized[0].text
        } else {
            val bundle = TransferBundle(
                v = 1,
                sender = sender?.trim()?.take(48)?.ifBlank { null },
                items = normalized,
            )
            PREFIX + json.encodeToString(bundle)
        }
        require(out.encodeToByteArray().size in 1..MAX_BYTES)
        return out
    }

    fun decode(raw: String): TransferBundle? = runCatching {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && trimmed.encodeToByteArray().size <= MAX_BYTES)
        if (trimmed.startsWith(PREFIX)) {
            val parsed = json.decodeFromString<TransferBundle>(trimmed.removePrefix(PREFIX))
            require(parsed.v == 1 && parsed.items.size in 1..MAX_ITEMS)
            val cleanItems = parsed.items.map { item ->
                val cleanText = item.text.trim()
                require(cleanText.isNotEmpty() && ImportData.parse(cleanText) != null)
                TransferItem(
                    text = cleanText,
                    title = item.title?.trim()?.take(80)?.ifBlank { null },
                    name = item.name?.trim()?.take(80)?.ifBlank { null },
                    hidden = item.hidden,
                )
            }
            TransferBundle(
                v = 1,
                sender = parsed.sender?.trim()?.take(48)?.ifBlank { null },
                items = cleanItems,
            )
        } else {
            require(ImportData.parse(trimmed) != null)
            TransferBundle(
                v = 1,
                items = listOf(TransferItem(text = trimmed)),
            )
        }
    }.getOrNull()

    fun displayLabel(item: TransferItem): String {
        item.title?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        item.name?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        if (item.hidden) return "Подписка (ссылка скрыта)"
        return when (val link = ImportData.parse(item.text)) {
            is DeepLink.AddSubscription -> {
                if (link.hidden) "Подписка (ссылка скрыта)"
                else link.name?.takeIf { it.isNotBlank() }
                    ?: link.url.substringAfter("://").substringBefore('/').substringBefore('?').substringAfter('@').ifBlank { "Подписка" }
            }
            is DeepLink.Routing -> "Профиль маршрутизации"
            else -> "Конфигурация"
        }
    }
}
