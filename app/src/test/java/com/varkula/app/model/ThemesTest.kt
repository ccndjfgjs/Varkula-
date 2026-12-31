package com.varkula.app.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemesTest {

    @Test
    fun followSystemOff_keepsChosenThemeEvenInLightSystem() {
        assertEquals(ThemeChoice.BLUE, resolveTheme(ThemeChoice.BLUE, followSystem = false, systemDark = false))
        assertEquals(ThemeChoice.LIGHT, resolveTheme(ThemeChoice.LIGHT, followSystem = false, systemDark = true))
        assertEquals(ThemeChoice.BLACK_RED, resolveTheme(ThemeChoice.BLACK_RED, followSystem = false, systemDark = false))
    }

    @Test
    fun followSystemOn_lightSystemAlwaysShowsLightTheme() {
        ThemeChoice.entries.forEach { choice ->
            assertEquals(ThemeChoice.LIGHT, resolveTheme(choice, followSystem = true, systemDark = false))
        }
    }

    @Test
    fun followSystemOn_darkSystemShowsChosenDarkTheme() {
        assertEquals(ThemeChoice.BLACK_RED, resolveTheme(ThemeChoice.BLACK_RED, followSystem = true, systemDark = true))
        assertEquals(ThemeChoice.BLUE, resolveTheme(ThemeChoice.BLUE, followSystem = true, systemDark = true))
        assertEquals(ThemeChoice.GREEN, resolveTheme(ThemeChoice.GREEN, followSystem = true, systemDark = true))
        assertEquals(ThemeChoice.PURPLE, resolveTheme(ThemeChoice.PURPLE, followSystem = true, systemDark = true))
        assertEquals(ThemeChoice.DARK, resolveTheme(ThemeChoice.DARK, followSystem = true, systemDark = true))
    }

    @Test
    fun followSystemOn_lightChosenWithDarkSystem_fallsBackToBlackRed() {
        assertEquals(ThemeChoice.BLACK_RED, resolveTheme(ThemeChoice.LIGHT, followSystem = true, systemDark = true))
    }

    @Test
    fun defaults_areBlackRedAndFollowSystem() {
        val s = Settings()
        assertEquals(ThemeChoice.BLACK_RED, s.theme)
        assertTrue(s.followSystemTheme)
    }

    @Test
    fun oldSettingsWithoutThemeFields_loadAsDefaults() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val settings = json.decodeFromString(Settings.serializer(), "{}")
        assertEquals(ThemeChoice.BLACK_RED, settings.theme)
        assertTrue(settings.followSystemTheme)
        assertTrue(settings.connectorLinks.isEmpty())
        assertTrue(settings.customConnectors.isEmpty())
    }

    @Test
    fun themeRoundTrip_keepsChoiceAndFlag() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val settings = Settings(theme = ThemeChoice.PURPLE, followSystemTheme = false)
        val encoded = json.encodeToString(Settings.serializer(), settings)
        val decoded = json.decodeFromString(Settings.serializer(), encoded)
        assertEquals(ThemeChoice.PURPLE, decoded.theme)
        assertFalse(decoded.followSystemTheme)
    }

    @Test
    fun onlyLightThemeIsLight() {
        assertFalse(ThemeChoice.LIGHT.isDark)
        assertTrue(ThemeChoice.entries.filter { it != ThemeChoice.LIGHT }.all { it.isDark })
    }
}
