package com.varkula.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {

    private fun plain(inlines: List<MdInline>): String = buildString {
        for (el in inlines) when (el) {
            is MdInline.Text -> append(el.text)
            is MdInline.Bold -> append(plain(el.children))
            is MdInline.Italic -> append(plain(el.children))
            is MdInline.Code -> append(el.text)
            is MdInline.Link -> append(el.text)
        }
    }

    @Test
    fun plainText_isOneParagraph() {
        val blocks = parseMarkdown("Привет, мир!\nВторая строка.")
        assertEquals(1, blocks.size)
        assertEquals(MdBlock.Paragraph("Привет, мир!\nВторая строка."), blocks.single())
        assertEquals(listOf(MdInline.Text("Привет")), parseInline("Привет"))
    }

    @Test
    fun paragraphsAreSeparatedByBlankLine() {
        val blocks = parseMarkdown("Первый абзац.\n\n\nВторой абзац.")
        assertEquals(listOf(MdBlock.Paragraph("Первый абзац."), MdBlock.Paragraph("Второй абзац.")), blocks)
    }

    @Test
    fun headings_needASpaceAfterHashes() {
        val blocks = parseMarkdown("# Заголовок\nТекст\n### Мелкий заголовок\n#без пробела")
        assertEquals(4, blocks.size)
        assertEquals(MdBlock.Heading(1, "Заголовок"), blocks[0])
        assertEquals(MdBlock.Paragraph("Текст"), blocks[1])
        assertEquals(MdBlock.Heading(3, "Мелкий заголовок"), blocks[2])
        assertEquals(MdBlock.Paragraph("#без пробела"), blocks[3])
    }

    @Test
    fun bulletList_groupsItemsAndStopsAtParagraph() {
        val blocks = parseMarkdown("- один\n* **два**\n+ три\nАбзац после списка.")
        assertEquals(2, blocks.size)
        assertEquals(MdBlock.Bullets(listOf("один", "**два**", "три")), blocks[0])
        assertEquals(MdBlock.Paragraph("Абзац после списка."), blocks[1])
        // Внутри пункта разметка разбирается так же, как в абзаце.
        assertTrue(parseInline("**два**").single() is MdInline.Bold)
    }

    @Test
    fun numberedList_groupsDotsAndParens() {
        val blocks = parseMarkdown("1. первый\n2. второй\n3) третий")
        assertEquals(1, blocks.size)
        assertEquals(MdBlock.Numbers(listOf("первый", "второй", "третий")), blocks.single())
    }

    @Test
    fun codeBlock_keepsContentRaw() {
        val text = "```kotlin\nval a = **1**\n# не заголовок\n- не список\n```\nПосле кода."
        val blocks = parseMarkdown(text)
        assertEquals(2, blocks.size)
        assertEquals(MdBlock.Code("kotlin", "val a = **1**\n# не заголовок\n- не список"), blocks[0])
        assertEquals(MdBlock.Paragraph("После кода."), blocks[1])
    }

    @Test
    fun unclosedCodeBlock_isStillShownAsCode() {
        val blocks = parseMarkdown("```\nval a = 1\nval b = 2")
        assertEquals(MdBlock.Code("", "val a = 1\nval b = 2"), blocks.single())
    }

    @Test
    fun inlineFormatting_boldItalicCode() {
        val inlines = parseInline("Это **жирный**, *курсив* и `код`.")
        assertEquals("Это жирный, курсив и код.", plain(inlines))
        assertTrue(inlines.any { it is MdInline.Bold && plain(it.children) == "жирный" })
        assertTrue(inlines.any { it is MdInline.Italic && plain(it.children) == "курсив" })
        assertTrue(inlines.any { it is MdInline.Code && it.text == "код" })
    }

    @Test
    fun boldCanContainItalic() {
        val inlines = parseInline("**очень *важно* тут**")
        val bold = inlines.single() as MdInline.Bold
        assertEquals("очень важно тут", plain(bold.children))
        assertTrue(bold.children.any { it is MdInline.Italic && plain(it.children) == "важно" })
    }

    @Test
    fun underscoreBoldAndItalicWork_butSnakeCaseStaysText() {
        assertEquals(listOf(MdInline.Text("snake_case_name")), parseInline("snake_case_name"))
        assertTrue(parseInline("_курсив_").single() is MdInline.Italic)
        assertTrue(parseInline("__жирный__").single() is MdInline.Bold)
        assertEquals(listOf(MdInline.Text("read_file здесь")), parseInline("read_file здесь"))
    }

    @Test
    fun unclosedMarkersStayAsPlainText() {
        assertEquals(listOf(MdInline.Text("**жирный без закрытия")), parseInline("**жирный без закрытия"))
        assertEquals(listOf(MdInline.Text("код `без закрытия")), parseInline("код `без закрытия"))
        assertEquals(listOf(MdInline.Text("звёздочка * тут")), parseInline("звёздочка * тут"))
        assertEquals(listOf(MdInline.Text("2*3*4")), parseInline("2*3*4"))
    }

    @Test
    fun inlineCode_doesNotParseMarkupInside() {
        assertEquals(listOf(MdInline.Code("**не жирный**")), parseInline("`**не жирный**`"))
    }

    @Test
    fun links_onlyHttpAndHttps() {
        val inlines = parseInline("Смотри [сайт](https://example.com) и [x](javascript:alert(1))")
        assertEquals("Смотри сайт и [x](javascript:alert(1))", plain(inlines))
        val link = inlines.filterIsInstance<MdInline.Link>().single()
        assertEquals(MdInline.Link("сайт", "https://example.com"), link)
    }

    @Test
    fun emptyText_givesNoBlocksAndNoInlines() {
        assertTrue(parseMarkdown("").isEmpty())
        assertTrue(parseMarkdown("   \n\n  ").isEmpty())
        assertTrue(parseInline("").isEmpty())
    }

    @Test
    fun streamingUnclosedBold_showsStarsUntilClosed() {
        assertEquals(listOf(MdInline.Text("Начинаю **выд")), parseInline("Начинаю **выд"))
        val closed = parseInline("Начинаю **выд**")
        assertEquals("Начинаю выд", plain(closed))
        assertTrue(closed.any { it is MdInline.Bold })
    }
}
