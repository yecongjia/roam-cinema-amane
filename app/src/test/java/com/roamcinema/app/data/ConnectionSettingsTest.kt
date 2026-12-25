package com.roamcinema.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionSettingsTest {
    private fun draft() = ConnectionSettings(
        amaneBaseUrl = "192.0.2.2:18000",
        amaneToken = "  token-value  ",
        embyBaseUrl = "192.0.2.2:8096/web/index.html",
        embyUsername = "  alice  ",
        embyPassword = "secret-password",
    )

    @Test
    fun normalizesAmaneRootAndEmbyWebEntryIntoApiRoot() {
        val n = draft().normalizedOrThrow()
        assertEquals("http://192.0.2.2:18000/", n.amaneBaseUrl)
        assertEquals("token-value", n.amaneToken)
        assertEquals("http://192.0.2.2:8096/emby", n.embyBaseUrl)
        assertEquals("alice", n.embyUsername)
        assertEquals("secret-password", n.embyPassword)
        assertEquals(n, n.normalizedOrThrow())
        assertEquals("https://media.example.lan:8443/", draft().copy(amaneBaseUrl = " https://media.example.lan:8443/ ").normalizedOrThrow().amaneBaseUrl)
    }

    @Test
    fun acceptsRootOrEmbyPathOrWebEntryForEmby() {
        val root = draft().copy(embyBaseUrl = "http://192.0.2.2:8096").normalizedOrThrow()
        val withPath = draft().copy(embyBaseUrl = "http://192.0.2.2:8096/emby/").normalizedOrThrow()
        val web = draft().copy(embyBaseUrl = "http://192.0.2.2:8096/web").normalizedOrThrow()
        assertEquals("http://192.0.2.2:8096/emby", root.embyBaseUrl)
        assertEquals(root.embyBaseUrl, withPath.embyBaseUrl)
        assertEquals(root.embyBaseUrl, web.embyBaseUrl)
        val https = draft().copy(embyBaseUrl = "https://media.example.lan:8920/emby").normalizedOrThrow()
        assertEquals("https://media.example.lan:8920/emby", https.embyBaseUrl)
    }

    @Test
    fun rejectsIncompleteOrMalformedAmaneAddress() {
        for (bad in listOf(
            draft().copy(amaneBaseUrl = "http://192.0.2.2:18000/api"),
            draft().copy(amaneBaseUrl = "http://192.0.2.2:18000/?x=1"),
            draft().copy(amaneBaseUrl = "ftp://192.0.2.2"),
            draft().copy(amaneBaseUrl = "http://user:pass@192.0.2.2:18000"),
            draft().copy(amaneBaseUrl = "not an address"),
        )) assertThrows(IllegalArgumentException::class.java) { bad.normalizedOrThrow() }
    }

    @Test
    fun rejectsUnsupportedEmbyHostPathOrEmbeddedCredentials() {
        for (bad in listOf(
            "ftp://192.0.2.2:8096",
            "http://user:password@192.0.2.2:8096",
            "http://192.0.2.2:8096/api",
            "http://192.0.2.2:8096/emby/extra",
            "http://192.0.2.2:8096/emby?api_key=leak",
            "http://192.0.2.2:8096/?x=1",
            "not an address",
        )) assertThrows("Emby URL: $bad", IllegalArgumentException::class.java) {
            draft().copy(embyBaseUrl = bad).normalizedOrThrow()
        }
    }

    @Test
    fun rejectsMissingOrControlCharacterCredentials() {
        assertThrows(IllegalArgumentException::class.java) { draft().copy(amaneToken = "  ").normalizedOrThrow() }
        assertThrows(IllegalArgumentException::class.java) { draft().copy(amaneToken = "a\nb").normalizedOrThrow() }
        assertThrows(IllegalArgumentException::class.java) { draft().copy(embyUsername = "   ").normalizedOrThrow() }
        assertThrows(IllegalArgumentException::class.java) { draft().copy(embyUsername = "a\tb").normalizedOrThrow() }
        assertThrows(IllegalArgumentException::class.java) { draft().copy(embyPassword = "").normalizedOrThrow() }
        assertThrows(IllegalArgumentException::class.java) { draft().copy(embyPassword = "a\nb").normalizedOrThrow() }
    }

    @Test
    fun toStringNeverExposesCredentials() {
        val regular = draft().toString()
        val masked = draft().copy(
            amaneToken = "SUPER_SECRET_TOKEN_1",
            embyUsername = "UNIQUE_USER_2",
            embyPassword = "UNIQUE_PASSWORD_3",
        ).toString()
        for (output in listOf(regular, masked)) {
            assertFalse(output.contains("secret-password"))
            assertFalse(output.contains("token-value"))
            assertTrue(output.contains("192.0.2.2"))
        }
        for (secret in listOf("SUPER_SECRET_TOKEN_1", "UNIQUE_USER_2", "UNIQUE_PASSWORD_3")) {
            assertFalse(masked.contains(secret))
        }
        assertTrue(masked.contains("redacted"))
    }
}
