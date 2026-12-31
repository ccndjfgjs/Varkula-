package com.varkula.app.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectorCheckTest {

    @Test
    fun apiBase_usesDefaultWhenBlankAndTrimsTrailingSlash() {
        assertEquals("https://gitlab.com", connectorApiBase("", "https://gitlab.com"))
        assertEquals("https://gitlab.com", connectorApiBase("   ", "https://gitlab.com"))
        assertEquals("https://git.my.corp", connectorApiBase(" https://git.my.corp/ ", "https://gitlab.com"))
    }

    @Test
    fun addressValidation_acceptsHttpAndHttpsOnly() {
        assertTrue(isValidConnectorAddress("https://ha.local:8123"))
        assertTrue(isValidConnectorAddress("http://192.168.1.10:8123"))
        assertFalse(isValidConnectorAddress("ha.local:8123"))
        assertFalse(isValidConnectorAddress("ftp://example.com"))
        assertFalse(isValidConnectorAddress(""))
    }

    @Test
    fun telegramUrl_buildsBotMethodUrlOfTrimmedToken() {
        assertEquals(
            "https://api.telegram.org/bot123:ABC/getMe",
            telegramBotMethodUrl(" 123:ABC ", "getMe"),
        )
    }

    @Test
    fun discordHeader_addsBotPrefixOnce() {
        assertEquals("Bot abc", discordAuthHeader("abc"))
        assertEquals("Bot abc", discordAuthHeader("Bot abc"))
        assertEquals("Bot abc", discordAuthHeader("bot abc"))
        assertEquals("Bearer xyz", discordAuthHeader("Bearer xyz"))
    }
}
