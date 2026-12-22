package com.varkula.app.i18n

import com.varkula.app.model.Settings
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocaleTest {

    private fun resolve(choice: UiLanguage, sys: String) = resolveTag(choice, sys)

    @Test
    fun systemChoice_followsSupportedSystemLanguage() {
        assertEquals("ru", resolve(UiLanguage.SYSTEM, "ru"))
        assertEquals("en", resolve(UiLanguage.SYSTEM, "en"))
        assertEquals("de", resolve(UiLanguage.SYSTEM, "de"))
    }

    @Test
    fun systemChoice_fallsBackToRussianForOtherLanguages() {
        assertEquals("ru", resolve(UiLanguage.SYSTEM, "fr"))
        assertEquals("ru", resolve(UiLanguage.SYSTEM, "zh"))
        assertEquals("ru", resolve(UiLanguage.SYSTEM, ""))
    }

    @Test
    fun manualChoice_overridesSystem() {
        assertEquals("ru", resolve(UiLanguage.RU, "en"))
        assertEquals("en", resolve(UiLanguage.EN, "de"))
        assertEquals("de", resolve(UiLanguage.DE, "ru"))
    }

    @Test
    fun settingsWithoutUiLanguage_readsAsSystem() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val settings = json.decodeFromString(Settings.serializer(), "{}")
        assertEquals(UiLanguage.SYSTEM, settings.uiLanguage)
    }

    @Test
    fun settingsRoundTrip_keepsUiLanguage() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val settings = Settings(uiLanguage = UiLanguage.DE)
        val encoded = json.encodeToString(Settings.serializer(), settings)
        assertTrue(encoded.contains("\"uiLanguage\":\"DE\""))
        val decoded = json.decodeFromString(Settings.serializer(), encoded)
        assertEquals(UiLanguage.DE, decoded.uiLanguage)
    }

    @Test
    fun stringResources_parityAcrossLocales() {
        val ru = keysOf(File("src/main/res/values/strings.xml"))
        val en = keysOf(File("src/main/res/values-en/strings.xml"))
        val de = keysOf(File("src/main/res/values-de/strings.xml"))
        assertTrue(
            "values-en key mismatch. Only in ru: ${ru - en}. Only in en: ${en - ru}",
            ru == en,
        )
        assertTrue(
            "values-de key mismatch. Only in ru: ${ru - de}. Only in de: ${de - ru}",
            ru == de,
        )
        assertTrue("expected non-empty default strings", ru.isNotEmpty())
    }

    private fun keysOf(file: File): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it).attributes.getNamedItem("name").nodeValue }.toSet()
    }
}
