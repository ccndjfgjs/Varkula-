package com.varkula.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserModelsTest {

    // ── normalizeAddressInput ──────────────────────────────────────────────

    @Test fun `http passed as-is`() {
        assertEquals("http://example.org", normalizeAddressInput("http://example.org"))
    }

    @Test fun `https passed as-is`() {
        assertEquals("https://example.org", normalizeAddressInput("https://example.org"))
    }

    @Test fun `no scheme with dot becomes https`() {
        assertEquals("https://google.com", normalizeAddressInput("google.com"))
    }

    @Test fun `localhost becomes https`() {
        assertEquals("https://localhost", normalizeAddressInput("localhost"))
    }

    @Test fun `ip v4 becomes https`() {
        assertEquals("https://1.2.3.4", normalizeAddressInput("1.2.3.4"))
    }

    @Test fun `phrase with spaces becomes search`() {
        val r = normalizeAddressInput("как приготовить борщ")
        assertNotNull(r)
        assertTrue(r!!.startsWith("https://html.duckduckgo.com/html/?q="))
    }

    @Test fun `empty input returns null`() {
        assertNull(normalizeAddressInput(""))
        assertNull(normalizeAddressInput("  "))
    }

    // ── activeAfterClose ───────────────────────────────────────────────────

    @Test fun `active closed picks first remaining`() {
        // после закрытия вкладки "2" (была активна) — список ["1", "3"], первая "1"
        val tabsAfter = listOf(tab("1"), tab("3"))
        val (newId, _) = activeAfterClose(tabsAfter, "2", BrowserOwnerStr.AGENT)
        assertEquals("1", newId)
    }

    @Test fun `non-active closed keeps active`() {
        // закрыта "a1" (не активна), активная "a2" осталась в списке
        val tabsAfter = listOf(tab("a2", url = "x"), tab("a3"))
        val (newId, _) = activeAfterClose(tabsAfter, "a2", BrowserOwnerStr.AGENT)
        assertEquals("a2", newId)
    }

    @Test fun `close only tab returns null id`() {
        val tabsAfter = emptyList<BrowserTabInfo>()
        val (newId, owner) = activeAfterClose(tabsAfter, "a", BrowserOwnerStr.USER)
        assertNull(newId)
        assertEquals(BrowserOwnerStr.USER, owner)
    }

    @Test fun `close last tab creates new`() {
        val tabsAfter = listOf(tab("only"))
        val (newId, owner) = activeAfterClose(tabsAfter, "only", BrowserOwnerStr.USER)
        assertEquals("only", newId)
    }

    @Test fun `empty tabs returns null`() {
        val (id, _) = activeAfterClose(emptyList(), null, BrowserOwnerStr.AGENT)
        assertNull(id)
    }

    // ── encode / decode tabs ──────────────────────────────────────────────

    @Test fun `tabs roundtrip`() {
        val tabs = listOf(
            BrowserTabInfo("1", "Сайт", "https://site.ru", BrowserOwnerStr.USER),
            BrowserTabInfo("2", "", "about:blank"),
        )
        val json = encodeTabsFile(tabs, activeIndex = 0, newTabsToAgent = true)
        val decoded = decodeTabsFile(json)
        assertNotNull(decoded)
        val (tabs2, idx, newToAgent) = decoded!!
        assertEquals(2, tabs2.size)
        assertEquals("1", tabs2[0].id)
        assertEquals(BrowserOwnerStr.USER, tabs2[0].owner)
        assertEquals(true, newToAgent)
        assertEquals(0, idx)
    }

    @Test fun `decode broken returns null`() {
        assertNull(decodeTabsFile("{"))
        assertNull(decodeTabsFile(""))
        assertNull(decodeTabsFile("null"))
    }

    // ── encode / decode bookmarks ──────────────────────────────────────────

    @Test fun `bookmarks roundtrip`() {
        val bm = listOf(
            Bookmark("x1", "Title", "https://example.com"),
            Bookmark("x2", "", "https://empty.ru"),
        )
        val json = encodeBookmarks(bm)
        val back = decodeBookmarks(json)
        assertEquals(2, back.size)
        assertEquals("Title", back[0].title)
    }

    @Test fun `decode broken bookmarks returns empty`() {
        assertEquals(emptyList<Bookmark>(), decodeBookmarks("broken"))
    }

    // ── parseAddonSlug ────────────────────────────────────────────────────

    @Test fun `slug from full url`() {
        assertEquals("ublock-origin", parseAddonSlug("https://addons.mozilla.org/ru/firefox/addon/ublock-origin/"))
    }

    @Test fun `slug from bare slug`() {
        assertEquals("ublock-origin", parseAddonSlug("ublock-origin"))
    }

    @Test fun `slug with trailing`() {
        assertEquals("darkreader", parseAddonSlug("https://addons.mozilla.org/en/firefox/addon/darkreader"))
    }

    // ── parseAmoSearch ────────────────────────────────────────────────────

    @Test fun `parse amo search with string name`() {
        val json = """{
            "results": [
                {
                    "slug": "ublock-origin",
                    "name": "uBlock Origin",
                    "summary": "Эффективный блокировщик",
                    "authors": [{"name": "Raymond Hill"}]
                }
            ]
        }"""
        val list = parseAmoSearch(json)
        assertEquals(1, list.size)
        assertEquals("uBlock Origin", list[0].name)
        assertEquals("ublock-origin", list[0].slug)
        assertEquals("Raymond Hill", list[0].author)
        assertEquals("Эффективный блокировщик", list[0].summary)
    }

    @Test fun `parse amo search with locale name dict`() {
        val json = """{
            "results": [
                {
                    "slug": "darkreader",
                    "name": {"ru": "Dark Reader", "en": "Dark Reader"},
                    "summary": {"en": "some summary", "ru": "описание"},
                    "authors": [{"name": "alex"}]}
            ]
        }"""
        val list = parseAmoSearch(json)
        assertEquals(1, list.size)
        assertEquals("Dark Reader", list[0].name)
        assertEquals("описание", list[0].summary)
    }

    @Test fun `parse amo search empty results`() {
        val list = parseAmoSearch("""{"results": []}""")
        assertTrue(list.isEmpty())
    }

    @Test fun `parse amo broken returns empty`() {
        assertTrue(parseAmoSearch("{{{").isEmpty())
    }

    @Test fun `parse amo search with file url`() {
        val json = """{
            "results": [{
                "slug": "darkreader",
                "name": "Dark Reader",
                "current_version": {"file": {"url": "/firefox/downloads/latest/darkreader/latest-darkreader.xpi"}}
            }]
        }"""
        val list = parseAmoSearch(json)
        assertEquals(1, list.size)
        assertEquals("https://addons.mozilla.org/firefox/downloads/latest/darkreader/latest-darkreader.xpi", list[0].fileUrl)
    }

    @Test fun `parse amo addon single object`() {
        val json = """{
            "slug": "ublock-origin",
            "name": "uBlock Origin",
            "summary": "Блокировщик",
            "current_version": {"file": {"url": "https://addons.mozilla.org/firefox/downloads/latest/ublock.xpi"}}
        }"""
        val addon = parseAmoAddon(json)
        assertNotNull(addon)
        assertEquals("uBlock Origin", addon!!.name)
        assertEquals("https://addons.mozilla.org/firefox/downloads/latest/ublock.xpi", addon.fileUrl)
    }

    @Test fun `parse amo addon broken returns null`() {
        assertEquals(null, parseAmoAddon("not json"))
    }

    // ── permissionKey ──────────────────────────────────────────────────────

    @Test fun `known permission returns key`() {
        assertEquals("ext_perm_tabs", permissionKey("tabs"))
        assertEquals("ext_perm_storage", permissionKey("storage"))
        assertEquals("ext_perm_bookmarks", permissionKey("bookmarks"))
    }

    @Test fun `unknown permission returns null`() {
        assertEquals(null, permissionKey("SOME_WEIRD_PERM"))
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private fun tab(id: String, title: String = "page", url: String = "https://x.com", owner: String = BrowserOwnerStr.AGENT) =
        BrowserTabInfo(id, title, url, owner)
}
