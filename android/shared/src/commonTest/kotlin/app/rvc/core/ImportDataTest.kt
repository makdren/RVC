package app.rvc.core

import kotlin.test.*

class ImportDataTest {
    @Test fun acceptsSubscriptionAndServerData() {
        assertIs<DeepLink.AddSubscription>(ImportData.parse(" https://example.com/sub/abc "))
        assertIs<DeepLink.ImportNodes>(ImportData.parse("vless://00000000-0000-0000-0000-000000000000@example.com:443#test"))
    }
    @Test fun rejectsControlCommandsAndOversizedQr() {
        for (value in listOf("rvc://connect", "happ://disconnect", "toggle", "", "x".repeat(64_001))) {
            assertNull(ImportData.parse(value))
        }
    }
}
