package com.varkula.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectorsTest {

    private val catalog = connectorCatalog()

    @Test
    fun catalog_hasAllMockupServicesWithUniqueIds() {
        assertEquals(21, catalog.size)
        assertEquals(catalog.size, catalog.map { it.id }.toSet().size)
        assertEquals(catalog.size, catalog.map { it.name }.toSet().size)
    }

    @Test
    fun catalog_coversEveryCategory() {
        ConnectorCategory.entries.forEach { cat ->
            assertTrue("category $cat is empty", catalog.any { it.category == cat })
        }
    }

    @Test
    fun catalog_popularAreExactlyTheStarredOnes() {
        val popular = catalog.filter { it.popular }.map { it.name }.toSet()
        assertEquals(setOf("GitHub", "Google Drive", "Notion"), popular)
    }

    @Test
    fun filters_splitByCategoryAndPopularity() {
        assertEquals(catalog.size, filterConnectors(catalog, ConnectorFilter.ALL).size)
        assertEquals(3, filterConnectors(catalog, ConnectorFilter.POPULAR).size)
        assertTrue(filterConnectors(catalog, ConnectorFilter.DEV).all { it.category == ConnectorCategory.DEV })
        assertTrue(filterConnectors(catalog, ConnectorFilter.WORK).all { it.category == ConnectorCategory.WORK })
        assertTrue(filterConnectors(catalog, ConnectorFilter.AI).all { it.category == ConnectorCategory.AI })
        assertTrue(filterConnectors(catalog, ConnectorFilter.CHAT).all { it.category == ConnectorCategory.CHAT })
    }

    @Test
    fun github_specHasAbilitiesCheckAndHelp() {
        val gh = connectorSpec("github")!!
        assertEquals(ConnectorAuth.TOKEN, gh.auth)
        assertEquals(ConnectorCheck.GITHUB, gh.check)
        assertEquals(6, gh.abilities.size)
        assertNotNull(gh.helpUrl)
        assertTrue(gh.popular)
    }

    @Test
    fun aiConnectors_areConfiguredAsProviders() {
        listOf("openai", "claude", "groq", "openrouter").forEach { id ->
            val spec = connectorSpec(id)!!
            assertEquals("$id must be provider-backed", ConnectorAuth.PROVIDER, spec.auth)
            assertTrue(spec.providerNames.isNotEmpty())
        }
    }

    @Test
    fun providerStatus_activeWhenMatchingProviderHasKey_elseTune() {
        val groq = connectorSpec("groq")!!
        val empty = AppState()
        assertEquals(ConnectorStatus.TUNE, connectorStatus(groq, empty))

        val configured = empty.copy(
            providers = listOf(ProviderConfig(name = "Groq", protocol = Protocol.OPENAI_COMPATIBLE,
                baseUrl = "https://api.groq.com/openai/v1", apiKey = "gsk_test", model = "m"))
        )
        assertEquals(ConnectorStatus.ACTIVE, connectorStatus(groq, configured))

        val keyless = empty.copy(
            providers = listOf(ProviderConfig(name = "Groq", protocol = Protocol.OPENAI_COMPATIBLE,
                baseUrl = "https://api.groq.com/openai/v1", apiKey = "", model = "m"))
        )
        assertEquals(ConnectorStatus.TUNE, connectorStatus(groq, keyless))
    }

    @Test
    fun tokenConnector_offWithoutLink_activeWithToken_errorAfterFailedCheck() {
        val gh = connectorSpec("github")!!
        assertEquals(ConnectorStatus.OFF, connectorStatus(gh, AppState()))

        val saved = AppState(settings = Settings(connectorLinks = listOf(ConnectorLink("github", token = "t"))))
        assertEquals(ConnectorStatus.ACTIVE, connectorStatus(gh, saved))

        val failed = AppState(settings = Settings(connectorLinks = listOf(
            ConnectorLink("github", token = "t", lastCheckOk = false)
        )))
        assertEquals(ConnectorStatus.ERROR, connectorStatus(gh, failed))

        val disabled = AppState(settings = Settings(connectorLinks = listOf(
            ConnectorLink("github", token = "t", enabled = false)
        )))
        assertEquals(ConnectorStatus.OFF, connectorStatus(gh, disabled))
    }

    @Test
    fun folderConnector_needsAddressNotToken() {
        val obsidian = connectorSpec("obsidian")!!
        assertEquals(ConnectorAuth.FOLDER, obsidian.auth)
        assertEquals(ConnectorExtra.FOLDER, obsidian.extra)
        assertEquals(ConnectorStatus.OFF, connectorStatus(obsidian, AppState()))

        val linked = AppState(settings = Settings(connectorLinks = listOf(
            ConnectorLink("obsidian", address = "content://tree/notes")
        )))
        assertEquals(ConnectorStatus.ACTIVE, connectorStatus(obsidian, linked))
    }

    @Test
    fun linkHelpers_upsertAndRemove() {
        val a = ConnectorLink("github", token = "one")
        val b = ConnectorLink("github", token = "two")
        val c = ConnectorLink("slack", token = "three")

        var links = withConnectorLink(emptyList(), a)
        assertEquals(1, links.size)
        assertEquals("one", links.first().token)

        links = withConnectorLink(links, b)
        assertEquals(1, links.size)
        assertEquals("two", links.first().token)

        links = withConnectorLink(links, c)
        assertEquals(2, links.size)

        links = withoutConnectorLink(links, "github")
        assertEquals(listOf("slack"), links.map { it.id })
    }

    @Test
    fun customConnectorValidation_andInitials() {
        val existing = listOf(CustomConnector(name = "Мой сервис"))
        assertEquals(ConnectorNameError.EMPTY, validateCustomConnector("  ", existing, catalog))
        assertEquals(ConnectorNameError.DUPLICATE, validateCustomConnector("github", existing, catalog))
        assertEquals(ConnectorNameError.DUPLICATE, validateCustomConnector("мой сервис", existing, catalog))
        assertNull(validateCustomConnector("  Новый сервис ", existing, catalog))

        assertEquals("МС", connectorInitials("Мой сервис"))
        assertEquals("NO", connectorInitials("Notion"))
        assertEquals("?", connectorInitials("   "))
    }

    @Test
    fun buildCustomConnector_trimsAndConvertsToSpec() {
        val c = buildCustomConnector("  Мой сервис  ", ConnectorCategory.WORK, "  Заметки  ")
        assertEquals("Мой сервис", c.name)
        assertEquals(ConnectorCategory.WORK, c.category)
        assertEquals("Заметки", c.description)
        val spec = c.toSpec()
        assertEquals(c.id, spec.id)
        assertEquals("МС", spec.initials)
        assertEquals(ConnectorCategory.WORK, spec.category)
        assertEquals(ConnectorCheck.NONE, spec.check)
        // Пользовательский коннектор без токена отключён, с токеном — активен.
        assertEquals(ConnectorStatus.OFF, connectorStatus(spec, AppState()))
        val linked = AppState(settings = Settings(connectorLinks = listOf(ConnectorLink(c.id, token = "x"))))
        assertEquals(ConnectorStatus.ACTIVE, connectorStatus(spec, linked))
    }
}
