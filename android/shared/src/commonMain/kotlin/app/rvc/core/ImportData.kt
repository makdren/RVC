package app.rvc.core

/** Input from clipboard, QR and keyboard must never execute VPN control commands. */
object ImportData {
    fun parse(raw: String): DeepLink? {
        val text = raw.trim()
        if (text.isEmpty() || text.length > 64_000) return null
        val link = DeepLinks.parse(text) ?: when {
            text.startsWith("{") || text.startsWith("[") || '\n' in text -> DeepLink.ImportNodes(text)
            else -> DeepLinks.parse("rvc://import/$text")
        }
        return link?.takeIf {
            it is DeepLink.AddSubscription || it is DeepLink.ImportNodes || it is DeepLink.Routing
        }
    }
}
