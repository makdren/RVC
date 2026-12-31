package app.rvc.core

import app.rvc.core.routing.RoutingProfile
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RoutingProfileEditTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun parseRulesSplitsTrimsAndDeduplicates() {
        val raw = "  domain:example.com , geosite:youtube;\nfull:test.org\ndomain:example.com\n  "
        assertEquals(
            listOf("domain:example.com", "geosite:youtube", "full:test.org"),
            RoutingProfile.parseRules(raw),
        )
    }

    @Test
    fun userEditedDefaultsFalseWhenMissingInJson() {
        val legacyJson = """{"id":"p1","name":"Legacy"}"""
        val decoded = json.decodeFromString(RoutingProfile.serializer(), legacyJson)
        assertFalse(decoded.userEdited)

        val edited = decoded.copy(userEdited = true, directSites = listOf("domain:custom.example"))
        val encoded = json.encodeToString(RoutingProfile.serializer(), edited)
        val roundTrip = json.decodeFromString(RoutingProfile.serializer(), encoded)
        assertTrue(roundTrip.userEdited)
        assertEquals(listOf("domain:custom.example"), roundTrip.directSites)
    }
}
