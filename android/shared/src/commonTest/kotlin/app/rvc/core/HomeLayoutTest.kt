package app.rvc.core

import kotlin.test.*

class HomeLayoutTest {
    @Test fun restoresMissingAndRemovesUnknownOrRepeatedBlocks() {
        assertEquals(listOf("locations", "power", "provider"),
            HomeLayout.normalize(listOf("locations", "unknown", "locations")))
    }
    @Test fun movePreservesEveryBlockAndClampsEdges() {
        assertEquals(listOf("provider", "power", "locations"), HomeLayout.move(HomeLayout.defaults, "power", 1))
        assertEquals(HomeLayout.defaults, HomeLayout.move(HomeLayout.defaults, "power", -1))
        assertEquals(HomeLayout.defaults, HomeLayout.move(HomeLayout.defaults, "missing", 1))
    }
}
