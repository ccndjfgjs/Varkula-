package com.varkula.app.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomThemesTest {

    private val sunset = CustomTheme(
        id = "sunset-id", name = "Sunset", description = "Warm sunset",
        kind = ThemeKind.AUTO, background = "#120C0F", card = "#1E1519", accent = "#FF8A4C", text = "#F8EFEA", muted = "#B09B93",
    )
    private val paper = CustomTheme(
        id = "paper-id", name = "Paper", kind = ThemeKind.AUTO,
        background = "#FAF7F2", card = "#FFFFFF", accent = "#E5484D", text = "#1F1B18", muted = "#756E66",
    )

    // ----- HEX и цвета -----

    @Test
    fun normalizeHex_acceptsShortLongAndNoHash() {
        assertEquals("#AABBCC", normalizeHexColor("#abc"))
        assertEquals("#120C0F", normalizeHexColor("120c0f"))
        assertEquals("#FF8A4C", normalizeHexColor("  #ff8a4c  "))
        assertNull(normalizeHexColor(""))
        assertNull(normalizeHexColor("#12"))
        assertNull(normalizeHexColor("zzzzzz"))
        assertNull(normalizeHexColor("#GGGGGG"))
    }

    @Test
    fun parseHexColor_returnsOpaqueArgb() {
        assertEquals(0xFFFFFFFFL, parseHexColor("#ffffff"))
        assertEquals(0xFF120C0FL, parseHexColor("120c0f"))
        assertNull(parseHexColor("nope"))
    }

    @Test
    fun mixHex_mixesChannelsAndKeepsEndpoints() {
        assertEquals("#000000", mixHex("#000000", "#FFFFFF", 0f))
        assertEquals("#FFFFFF", mixHex("#000000", "#FFFFFF", 1f))
        assertEquals("#808080", mixHex("#000000", "#FFFFFF", 0.5f))
    }

    @Test
    fun contrast_whiteOnBlackIs21_andSameColorIs1() {
        assertEquals(21.0, contrastRatio("#FFFFFF", "#000000"), 0.01)
        assertEquals(1.0, contrastRatio("#123456", "#123456"), 0.01)
        assertEquals(21.0, contrastRatio("#000000", "#FFFFFF"), 0.01)
    }

    @Test
    fun sunsetPalette_matchesMockupReadability() {
        // По формуле WCAG: #F8EFEA на #120C0F ≈ 17.07:1 (в макете показывалось 17.3 — округление JS).
        assertEquals(17.07, contrastRatio(sunset.text, sunset.background), 0.02)
        assertTrue(hasReadableContrast(sunset.text, sunset.background))
        assertFalse(hasReadableContrast("#222222", "#1A1A1A"))
    }

    @Test
    fun isDarkBackground_usesLuminanceThreshold() {
        assertTrue(isDarkBackground("#120C0F"))
        assertTrue(isDarkBackground("#000000"))
        assertFalse(isDarkBackground("#FAF7F2"))
        assertFalse(isDarkBackground("#FFFFFF"))
    }

    @Test
    fun customThemeIsDark_respectsKindAndAutoBrightness() {
        assertTrue(customThemeIsDark(sunset)) // AUTO + тёмный фон
        assertFalse(customThemeIsDark(paper)) // AUTO + светлый фон
        assertFalse(customThemeIsDark(sunset.copy(kind = ThemeKind.LIGHT)))
        assertTrue(customThemeIsDark(paper.copy(kind = ThemeKind.DARK)))
    }

    // ----- Палитра -----

    @Test
    fun palette_derivesAccentsFieldsAndOnAccent() {
        val p = themePalette(sunset)
        assertTrue(p.isDark)
        assertEquals("#120C0F", p.background)
        assertEquals("#1E1519", p.card)
        assertEquals("#FF8A4C", p.accent)
        assertEquals("#F8EFEA", p.text)
        assertEquals("#B09B93", p.muted)
        assertEquals(mixHex("#FF8A4C", "#FFFFFF", 0.30f), p.accentBright)
        assertEquals(mixHex("#1E1519", "#F8EFEA", 0.05f), p.field)
        assertEquals(mixHex("#120C0F", "#F8EFEA", 0.14f), p.line)
        assertEquals("#3FB950", p.success)
        // Чёрный текст на оранжевом акценте контрастнее белого.
        assertEquals("#000000", p.onAccent)
        listOf(p.surface, p.field, p.line, p.outline, p.accentBright, p.soft, p.softStrong, p.onAccent, p.success).forEach {
            assertNotNull("bad color $it", normalizeHexColor(it))
        }
    }

    @Test
    fun palette_lightThemeIsLightAndChoosesDarkAccentText() {
        val p = themePalette(paper)
        assertFalse(p.isDark)
        assertEquals("#1F883D", p.success)
        assertEquals(mixHex("#E5484D", "#000000", 0.22f), p.accentBright)
        // На красном акценте #E5484D чёрный текст контрастнее белого по WCAG.
        assertEquals("#000000", p.onAccent)
        // Тёмный текст на светлом фоне — читается.
        assertTrue(contrastRatio(p.text, p.background) >= 4.5)
    }

    @Test
    fun palette_brokenHexFallsBackToSafeColors() {
        val p = themePalette(CustomTheme(name = "Bad", background = "oops", card = "", accent = "x", text = "?", muted = ""))
        assertNotNull(normalizeHexColor(p.background))
        assertNotNull(normalizeHexColor(p.card))
        assertNotNull(normalizeHexColor(p.accent))
        assertNotNull(normalizeHexColor(p.text))
        assertNotNull(normalizeHexColor(p.muted))
        assertNotNull(normalizeHexColor(p.onAccent))
    }

    // ----- Какая тема активна -----

    @Test
    fun resolveActiveTheme_withoutCustom_matchesBuiltInRules() {
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.BLUE), resolveActiveTheme(ThemeChoice.BLUE, null, followSystem = false, systemDark = false))
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.LIGHT), resolveActiveTheme(ThemeChoice.BLUE, null, followSystem = true, systemDark = false))
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.BLUE), resolveActiveTheme(ThemeChoice.BLUE, null, followSystem = true, systemDark = true))
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.BLACK_RED), resolveActiveTheme(ThemeChoice.LIGHT, null, followSystem = true, systemDark = true))
    }

    @Test
    fun resolveActiveTheme_customWithoutFollow_isAlwaysCustom() {
        assertEquals(ActiveTheme.Custom(sunset), resolveActiveTheme(ThemeChoice.BLUE, sunset, followSystem = false, systemDark = true))
        assertEquals(ActiveTheme.Custom(sunset), resolveActiveTheme(ThemeChoice.BLUE, sunset, followSystem = false, systemDark = false))
        assertEquals(ActiveTheme.Custom(paper), resolveActiveTheme(ThemeChoice.BLACK_RED, paper, followSystem = false, systemDark = true))
    }

    @Test
    fun resolveActiveTheme_customWithFollow_lightSystemShowsBuiltInLight() {
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.LIGHT), resolveActiveTheme(ThemeChoice.BLUE, sunset, followSystem = true, systemDark = false))
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.LIGHT), resolveActiveTheme(ThemeChoice.BLUE, paper, followSystem = true, systemDark = false))
    }

    @Test
    fun resolveActiveTheme_customWithFollow_darkSystemShowsDarkCustomOrFallsBack() {
        assertEquals(ActiveTheme.Custom(sunset), resolveActiveTheme(ThemeChoice.BLUE, sunset, followSystem = true, systemDark = true))
        // Светлая своя тема при тёмной системе → встроенная «Чёрно-красная», как раньше со «Светлой».
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.BLACK_RED), resolveActiveTheme(ThemeChoice.BLUE, paper, followSystem = true, systemDark = true))
        // Ручной тип «Тёмная» важнее светлого фона.
        val manualDark = paper.copy(kind = ThemeKind.DARK)
        assertEquals(ActiveTheme.Custom(manualDark), resolveActiveTheme(ThemeChoice.BLUE, manualDark, followSystem = true, systemDark = true))
        // Ручной тип «Светлая» важнее тёмного фона.
        val manualLight = sunset.copy(kind = ThemeKind.LIGHT)
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.BLACK_RED), resolveActiveTheme(ThemeChoice.BLUE, manualLight, followSystem = true, systemDark = true))
    }

    @Test
    fun resolveActiveTheme_fromSettings_usesActiveCustomIdOrFallsBack() {
        val base = Settings(theme = ThemeChoice.GREEN, followSystemTheme = false, customThemes = listOf(sunset, paper))
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.GREEN), resolveActiveTheme(base, systemDark = true))
        val onSunset = base.copy(activeCustomThemeId = "sunset-id")
        assertEquals(ActiveTheme.Custom(sunset), resolveActiveTheme(onSunset, systemDark = true))
        // Удалённая тема: id остался, но её нет — работает встроенная.
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.GREEN), resolveActiveTheme(base.copy(activeCustomThemeId = "gone"), systemDark = true))
        assertNull(activeCustomTheme(base.copy(activeCustomThemeId = "gone")))
    }

    // ----- Выбор, сохранение, удаление -----

    @Test
    fun selectBuiltInTheme_clearsCustomAndStopsFollowing() {
        val s = Settings(theme = ThemeChoice.BLUE, followSystemTheme = true, customThemes = listOf(sunset), activeCustomThemeId = "sunset-id")
        val next = selectBuiltInTheme(s, ThemeChoice.PURPLE)
        assertEquals(ThemeChoice.PURPLE, next.theme)
        assertNull(next.activeCustomThemeId)
        assertFalse(next.followSystemTheme)
        assertEquals(listOf(sunset), next.customThemes)
    }

    @Test
    fun selectCustomTheme_appliesAndStopsFollowing_unknownIdIsIgnored() {
        val s = Settings(theme = ThemeChoice.BLUE, followSystemTheme = true, customThemes = listOf(sunset))
        val next = selectCustomTheme(s, "sunset-id")
        assertEquals("sunset-id", next.activeCustomThemeId)
        assertFalse(next.followSystemTheme)
        assertEquals(ThemeChoice.BLUE, next.theme) // встроенный выбор запоминается на случай удаления своей
        assertEquals(s, selectCustomTheme(s, "missing"))
    }

    @Test
    fun saveCustomTheme_addsNewTrimsNameAndApplies() {
        val s = Settings(customThemes = listOf(sunset), activeCustomThemeId = "sunset-id")
        val fresh = paper.copy(id = "new-id", name = "  Paper  ")
        val next = saveCustomTheme(s, fresh)
        assertEquals(2, next.customThemes.size)
        val saved = next.customThemes.first { it.id == "new-id" }
        assertEquals("Paper", saved.name)
        assertEquals("new-id", next.activeCustomThemeId)
        assertFalse(next.followSystemTheme)
    }

    @Test
    fun saveCustomTheme_editingExistingKeepsOrderAndDoesNotDuplicate() {
        val s = Settings(customThemes = listOf(sunset, paper))
        val edited = sunset.copy(name = "Sunset 2", accent = "#00FF00")
        val next = saveCustomTheme(s, edited)
        assertEquals(2, next.customThemes.size)
        assertEquals("Sunset 2", next.customThemes[0].name)
        assertEquals("#00FF00", next.customThemes[0].accent)
        assertEquals("Warm sunset", next.customThemes[0].description)
        assertEquals("paper-id", next.customThemes[1].id)
        assertEquals("sunset-id", next.activeCustomThemeId)
    }

    @Test
    fun deleteCustomTheme_activeFallsBackToBuiltIn_otherKeepsActive() {
        val s = Settings(
            theme = ThemeChoice.GREEN, followSystemTheme = false,
            customThemes = listOf(sunset, paper), activeCustomThemeId = "sunset-id",
        )
        val afterActive = deleteCustomTheme(s, "sunset-id")
        assertEquals(listOf(paper), afterActive.customThemes)
        assertNull(afterActive.activeCustomThemeId)
        // Следующая тема — встроенная зелёная, а не вторая своя.
        assertEquals(ActiveTheme.BuiltIn(ThemeChoice.GREEN), resolveActiveTheme(afterActive, systemDark = true))

        val afterOther = deleteCustomTheme(s, "paper-id")
        assertEquals("sunset-id", afterOther.activeCustomThemeId)
        assertEquals(listOf(sunset), afterOther.customThemes)
    }

    @Test
    fun toggleFollowSystemTheme_lightBuiltInBecomesBlackRed_customStaysSelected() {
        val light = Settings(theme = ThemeChoice.LIGHT, followSystemTheme = false)
        val on = toggleFollowSystemTheme(light, true)
        assertTrue(on.followSystemTheme)
        assertEquals(ThemeChoice.BLACK_RED, on.theme)

        val custom = Settings(theme = ThemeChoice.LIGHT, followSystemTheme = false, customThemes = listOf(sunset), activeCustomThemeId = "sunset-id")
        val customOn = toggleFollowSystemTheme(custom, true)
        assertTrue(customOn.followSystemTheme)
        assertEquals("sunset-id", customOn.activeCustomThemeId)
        assertEquals(ThemeChoice.LIGHT, customOn.theme)
        assertFalse(toggleFollowSystemTheme(customOn, false).followSystemTheme)
    }

    @Test
    fun validateThemeName_emptyDuplicateAndEditOwn() {
        assertEquals(ThemeNameError.EMPTY, validateThemeName("   ", listOf(sunset)))
        assertEquals(ThemeNameError.DUPLICATE, validateThemeName("sunset", listOf(sunset)))
        assertEquals(ThemeNameError.DUPLICATE, validateThemeName("  SUNSET ", listOf(sunset)))
        assertNull(validateThemeName("Sunset", listOf(sunset), excludeId = "sunset-id"))
        assertNull(validateThemeName("Mint", listOf(sunset)))
        assertNull(validateThemeName("Paper", listOf(sunset, paper), excludeId = "paper-id"))
        assertEquals(ThemeNameError.DUPLICATE, validateThemeName("Paper", listOf(sunset, paper)))
    }

    @Test
    fun presets_areFiveWithValidColorsAndPaperIsLight() {
        val presets = themePresets()
        assertEquals(5, presets.size)
        assertEquals(setOf("sunset", "mint", "ocean", "coffee", "paper"), presets.map { it.key }.toSet())
        presets.forEach { p ->
            listOf(p.theme.background, p.theme.card, p.theme.accent, p.theme.text, p.theme.muted).forEach {
                assertNotNull("preset ${p.key} bad color $it", normalizeHexColor(it))
            }
            assertEquals(ThemeKind.AUTO, p.theme.kind)
            assertTrue("preset ${p.key} text contrast", hasReadableContrast(p.theme.text, p.theme.background))
        }
        assertFalse(customThemeIsDark(presets.first { it.key == "paper" }.theme))
        assertTrue(presets.filter { it.key != "paper" }.all { customThemeIsDark(it.theme) })
    }

    // ----- Предложения агента -----

    private fun proposal(id: String = "p1", chatId: String = "chat-1", callId: String = "call-1", theme: CustomTheme = sunset.copy(id = "theme-from-agent")) =
        ThemeProposal(id = id, chatId = chatId, callId = callId, theme = theme)

    @Test
    fun addThemeProposal_addsAndReplacesSameCall() {
        val s0 = Settings()
        val s1 = addThemeProposal(s0, proposal())
        assertEquals(1, s1.themeProposals.size)
        assertEquals(ThemeProposalStatus.PENDING, s1.themeProposals[0].status)
        assertNull(s1.activeCustomThemeId)
        assertTrue(s1.customThemes.isEmpty())

        // Повторный вызов с тем же вызовом инструмента заменяет запись, а не плодит.
        val replaced = proposal(id = "p2", theme = paper.copy(id = "theme-2"))
        val s2 = addThemeProposal(s1, replaced)
        assertEquals(1, s2.themeProposals.size)
        assertEquals("p2", s2.themeProposals[0].id)
        assertEquals(paper.copy(id = "theme-2"), s2.themeProposals[0].theme)

        // Другой чат — отдельная запись.
        val s3 = addThemeProposal(s1, proposal(id = "p3", chatId = "chat-2", callId = "call-1"))
        assertEquals(2, s3.themeProposals.size)
    }

    @Test
    fun applyThemeProposal_savesToMyThemesAndActivates() {
        val s = Settings(theme = ThemeChoice.BLUE, followSystemTheme = true, themeProposals = listOf(proposal()))
        val next = applyThemeProposal(s, "p1")
        assertEquals(1, next.customThemes.size)
        val saved = next.customThemes[0]
        assertEquals("theme-from-agent", saved.id)
        assertEquals("Sunset", saved.name)
        assertEquals("Warm sunset", saved.description)
        assertEquals(ThemeKind.AUTO, saved.kind)
        assertEquals("#FF8A4C", saved.accent)
        assertEquals("theme-from-agent", next.activeCustomThemeId)
        assertFalse(next.followSystemTheme)
        assertEquals(ThemeProposalStatus.APPLIED, next.themeProposals[0].status)
        // Тема сразу активна.
        assertEquals(ActiveTheme.Custom(saved), resolveActiveTheme(next, systemDark = true))
    }

    @Test
    fun applyThemeProposal_twiceOrAfterDecline_changesNothing() {
        val s = Settings(themeProposals = listOf(proposal()))
        val once = applyThemeProposal(s, "p1")
        val twice = applyThemeProposal(once, "p1")
        assertEquals(once, twice)
        assertEquals(1, twice.customThemes.size)

        val declined = declineThemeProposal(s, "p1")
        assertEquals(ThemeProposalStatus.DECLINED, declined.themeProposals[0].status)
        assertTrue(declined.customThemes.isEmpty())
        assertEquals(declined, applyThemeProposal(declined, "p1"))
        assertEquals(s.copy(themeProposals = declined.themeProposals), declined)
    }

    @Test
    fun declineThemeProposal_leavesSettingsUntouched() {
        val s = Settings(
            theme = ThemeChoice.GREEN, followSystemTheme = true,
            customThemes = listOf(paper), activeCustomThemeId = "paper-id",
            themeProposals = listOf(proposal(), proposal(id = "p2", callId = "call-2")),
        )
        val next = declineThemeProposal(s, "p1")
        assertEquals(ThemeProposalStatus.DECLINED, next.themeProposals.first { it.id == "p1" }.status)
        assertEquals(ThemeProposalStatus.PENDING, next.themeProposals.first { it.id == "p2" }.status)
        assertEquals(s.customThemes, next.customThemes)
        assertEquals(s.activeCustomThemeId, next.activeCustomThemeId)
        assertEquals(s.followSystemTheme, next.followSystemTheme)
        assertEquals(s.theme, next.theme)
        assertEquals(s.copy(themeProposals = next.themeProposals), next)
    }

    @Test
    fun applyThemeProposal_idCollisionGetsNewId() {
        val clash = sunset.copy(id = "same-id", name = "Old Sunset")
        val incoming = paper.copy(id = "same-id", name = "New Paper")
        val s = Settings(customThemes = listOf(clash), themeProposals = listOf(proposal(theme = incoming)))
        val next = applyThemeProposal(s, "p1")
        assertEquals(2, next.customThemes.size)
        assertEquals("Old Sunset", next.customThemes[0].name) // старая цела
        val saved = next.customThemes[1]
        assertEquals("New Paper", saved.name)
        assertNotEquals("same-id", saved.id)
        assertEquals(saved.id, next.activeCustomThemeId)
    }

    @Test
    fun removeThemeProposalsForChat_removesOnlyThatChat() {
        val s = Settings(themeProposals = listOf(proposal(), proposal(id = "p2", chatId = "chat-2", callId = "c2")))
        val next = removeThemeProposalsForChat(s, "chat-1")
        assertEquals(listOf("p2"), next.themeProposals.map { it.id })
    }

    // ----- Хранение -----

    @Test
    fun settings_oldJsonWithoutThemeFields_loadsDefaults() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val settings = json.decodeFromString(Settings.serializer(), "{}")
        assertTrue(settings.customThemes.isEmpty())
        assertNull(settings.activeCustomThemeId)
        assertTrue(settings.themeProposals.isEmpty())
    }

    @Test
    fun settings_roundTrip_keepsCustomThemesAndProposals() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val s = Settings(
            theme = ThemeChoice.BLACK_RED,
            customThemes = listOf(sunset, paper),
            activeCustomThemeId = "sunset-id",
            themeProposals = listOf(proposal()),
        )
        val decoded = json.decodeFromString(Settings.serializer(), json.encodeToString(Settings.serializer(), s))
        assertEquals(s.customThemes, decoded.customThemes)
        assertEquals("sunset-id", decoded.activeCustomThemeId)
        assertEquals(s.themeProposals, decoded.themeProposals)
        assertEquals(ThemeProposalStatus.PENDING, decoded.themeProposals[0].status)
    }

    // ----- Логотипы коннекторов -----

    @Test
    fun everyBuiltInConnectorHasLogo_customHasNone() {
        val catalog = connectorCatalog()
        assertEquals(21, catalog.size)
        assertTrue(catalog.all { it.logoRes != null && it.logoRes != 0 })
        assertEquals(21, catalog.map { it.logoRes }.toSet().size)
        val custom = CustomConnector(name = "MyService", category = ConnectorCategory.DEV).toSpec()
        assertNull(custom.logoRes)
    }
}
