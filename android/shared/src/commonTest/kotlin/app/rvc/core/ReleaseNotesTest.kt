package app.rvc.core

import app.rvc.core.provider.ProviderMeta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReleaseNotesTest {
    @Test
    fun keepsHeadingsAndListsWithoutRepeatingTheirMarkers() {
        val notes = releaseNotes(listOf("## Обновление\nВажное изменение\n- Порты\n  Две настройки\n2. Подписки", "Оформление", " "))
        assertEquals(listOf(
            ReleaseNote("Обновление", heading = true),
            ReleaseNote("Важное изменение"),
            ReleaseNote("Порты\nДве настройки", "•"),
            ReleaseNote("Подписки", "2."),
            ReleaseNote("Оформление", "•"),
        ), notes)
    }

    @Test
    fun keepsIdentifiersAndRendersInlineStyles() {
        assertEquals(listOf(
            ReleaseNoteSpan("Прокси", ReleaseNoteStyle.STRONG),
            ReleaseNoteSpan(". "),
            ReleaseNoteSpan("10809", ReleaseNoteStyle.CODE),
            ReleaseNoteSpan(" x86_64 "),
            ReleaseNoteSpan("локально", ReleaseNoteStyle.EMPHASIS),
        ), releaseNoteSpans("**Прокси**. `10809` x86_64 *локально*"))
    }

    @Test
    fun infoButtonCanExistWithoutAnInfoBody() {
        val raw = mapOf("sub-info-button-link" to "https://example.test/account", "sub-info-button-text" to "Личный кабинет")
        val info = ProviderMeta.parse(raw).infoBanner
        assertEquals("", info?.text)
        assertEquals("https://example.test/account", info?.buttonUrl)
        assertEquals("Личный кабинет", info?.buttonText)
        assertNull(ProviderMeta.parse(raw + ("sub-info-text" to "0")).infoBanner)
    }
}
