package com.varkula.app.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebSearchTest {

    private val sample = """
        <div class="result"><h2 class="result__title"><a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fcoffee&amp;rut=abc">Кофе <b>дома</b></a></h2><a class="result__snippet" href="x">Как варить &amp; пить кофе.</a></div>
        <div class="result"><a rel="nofollow" class="result__a" href="https://example.org/">Второй</a><a class="result__snippet" href="y">Текст 2</a></div>
    """.trimIndent()

    @Test
    fun parsesTitlesUrlsAndSnippets() {
        val hits = parseSearchResults(sample)
        assertEquals(2, hits.size)
        assertEquals("Кофе дома", hits[0].title)
        assertEquals("https://example.com/coffee", hits[0].url)
        assertEquals("Как варить & пить кофе.", hits[0].snippet)
        assertEquals("https://example.org/", hits[1].url)
        assertEquals("Текст 2", hits[1].snippet)
    }

    @Test
    fun rejectsNonHttpLinks() {
        assertNull(resolveHref("javascript:alert(1)"))
        assertEquals("https://a.test/x", resolveHref("https://a.test/x"))
    }

    @Test
    fun emptyPageHasNoHits() {
        assertEquals(0, parseSearchResults("<html></html>").size)
    }
}
