package app.rvc.core

object HomeLayout {
    val defaults = listOf("power", "provider", "locations")
    val titles = mapOf("power" to "Подключение", "provider" to "Подписка", "locations" to "Локации")
    fun normalize(order: List<String>): List<String> =
        (order.filter { it in defaults } + defaults).distinct()
    fun move(order: List<String>, id: String, offset: Int): List<String> {
        val result = normalize(order).toMutableList()
        val from = result.indexOf(id)
        if (from < 0) return result
        val to = (from + offset).coerceIn(result.indices)
        result.removeAt(from)
        result.add(to, id)
        return result
    }
}
