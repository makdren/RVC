package app.rvc.data

import kotlinx.serialization.Serializable

@Serializable
enum class BackgroundStyle(val title: String) {
    DEFAULT("Автоматический"),
    BLUE("Синий"),
    TEAL("Бирюзовый"),
    PURPLE("Фиолетовый"),
    PLAIN("Однотонный"),
}
