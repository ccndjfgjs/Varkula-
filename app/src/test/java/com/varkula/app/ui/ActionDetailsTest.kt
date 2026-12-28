package com.varkula.app.ui

import com.varkula.app.model.ChatMessage
import com.varkula.app.model.Role
import com.varkula.app.model.ToolCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionDetailsTest {

    private fun call(name: String, args: String) = ToolCall("id", name, args)

    @Test
    fun browserOpen_showsUrlOnly() {
        val args = actionArgs("browser_open", """{"url":"https://example.com/page?a=1&b=2"}""")
        assertEquals(listOf(ActionArg(ArgKey.URL, "https://example.com/page?a=1&b=2")), args)
    }

    @Test
    fun browserClick_showsSelector() {
        val args = actionArgs("browser_click", """{"selector":"button.submit"}""")
        assertEquals(listOf(ActionArg(ArgKey.ELEMENT, "button.submit")), args)
    }

    @Test
    fun browserType_showsFieldAndCutsLongText() {
        val long = "а".repeat(200)
        val args = actionArgs("browser_type", """{"selector":"input[name=q]","text":"$long"}""")
        assertEquals(ArgKey.FIELD, args[0].key)
        assertEquals("input[name=q]", args[0].value)
        assertEquals(ArgKey.TEXT, args[1].key)
        assertTrue(args[1].value.endsWith("…"))
        assertTrue(args[1].value.length <= 81)
        // Обрезка не съедает начало текста.
        assertTrue(args[1].value.startsWith("ааа"))
    }

    @Test
    fun browserType_shortTextStaysWhole() {
        val args = actionArgs("browser_type", """{"selector":"#q","text":"привет"}""")
        assertEquals(ActionArg(ArgKey.TEXT, "привет"), args[1])
    }

    @Test
    fun browserRead_hasNoArgs() {
        assertTrue(actionArgs("browser_read", "{}").isEmpty())
    }

    @Test
    fun files_showPathAndWriteShowsSizeNotContent() {
        assertEquals(
            listOf(ActionArg(ArgKey.FILE, "notes.txt")),
            actionArgs("read_file", """{"path":"notes.txt"}"""),
        )
        assertEquals(
            listOf(ActionArg(ArgKey.FILE, "old.txt")),
            actionArgs("delete_file", """{"path":"old.txt"}"""),
        )
        assertEquals(
            listOf(ActionArg(ArgKey.FILE_SIZE, "a.txt", "5")),
            actionArgs("write_file", """{"path":"a.txt","content":"12345"}"""),
        )
        // Содержимое файла и сырой JSON не должны попадать в описание.
        val args = actionArgs("write_file", """{"path":"secret.txt","content":"ПАРОЛЬ_СЕКРЕТ"}""")
        assertEquals(1, args.size)
        assertFalse(args.any { it.value.contains("ПАРОЛЬ_СЕКРЕТ") || it.extra?.contains("ПАРОЛЬ") == true })
        assertFalse(args.any { it.value.contains("{") || it.value.contains("content") })
    }

    @Test
    fun writeFile_withoutContent_hasNullExtra() {
        val args = actionArgs("write_file", """{"path":"a.txt"}""")
        assertEquals(listOf(ActionArg(ArgKey.FILE_SIZE, "a.txt", null)), args)
    }

    @Test
    fun listFiles_showsFolderOnlyWhenGiven() {
        assertTrue(actionArgs("list_files", "{}").isEmpty())
        assertEquals(
            listOf(ActionArg(ArgKey.FOLDER, "docs")),
            actionArgs("list_files", """{"path":"docs"}"""),
        )
    }

    @Test
    fun searchTools_showQuery() {
        assertEquals(
            listOf(ActionArg(ArgKey.QUERY, "кофе")),
            actionArgs("web_search", """{"query":"кофе"}"""),
        )
        assertEquals(
            listOf(ActionArg(ArgKey.QUERY, "проект")),
            actionArgs("memory_search", """{"query":"проект"}"""),
        )
        assertEquals(
            listOf(ActionArg(ArgKey.URL, "https://example.com")),
            actionArgs("web_fetch", """{"url":"https://example.com"}"""),
        )
        assertEquals(
            listOf(ActionArg(ArgKey.URL, "https://example.com")),
            actionArgs("open_url", """{"url":"https://example.com"}"""),
        )
    }

    @Test
    fun memoryAddAndSkillCreate_showHumanFields() {
        // memory_add пишет в активную базу чата: в схеме остался только fact, старый аргумент base игнорируется.
        assertEquals(
            listOf(ActionArg(ArgKey.FACT, "Люблю кофе")),
            actionArgs("memory_add", """{"base":"Личное","fact":"Люблю кофе"}"""),
        )
        assertEquals(
            listOf(ActionArg(ArgKey.FACT, "Люблю кофе")),
            actionArgs("memory_add", """{"fact":"Люблю кофе"}"""),
        )
        assertEquals(
            listOf(ActionArg(ArgKey.NAME, "Релиз"), ActionArg(ArgKey.DESCRIPTION, "Перед выпуском")),
            actionArgs("skill_create", """{"name":"Релиз","description":"Перед выпуском","instructions":"1. ..."}"""),
        )
    }

    @Test
    fun unknownToolAndBrokenJson_giveNoArgs() {
        assertTrue(actionArgs("custom_tool", """{"secret":"x","path":"a"}""").isEmpty())
        assertTrue(actionArgs("browser_open", "не json").isEmpty())
        assertTrue(actionArgs("browser_open", "").isEmpty())
        // Нестроковое поле не должно ронять разбор.
        assertTrue(actionArgs("browser_open", """{"url":{"nested":1}}""").isEmpty())
        assertTrue(actionArgs("browser_open", """{"url":"  "}""").isEmpty())
    }

    @Test
    fun groupState_runningWins_overError_andAllDoneIsDone() {
        val ok = ChatMessage(role = Role.TOOL, text = "ok", toolCallId = "1")
        val fail = ChatMessage(role = Role.TOOL, text = "Ошибка", toolCallId = "2", isError = true)
        val done = ActionEntry(call("read_file", "{}"), ok)
        val running = ActionEntry(call("read_file", "{}"), null)
        val error = ActionEntry(call("read_file", "{}"), fail)

        assertEquals(ActionState.DONE, groupState(listOf(done, done)))
        assertEquals(ActionState.ERROR, groupState(listOf(done, error)))
        assertEquals(ActionState.RUNNING, groupState(listOf(done, error, running)))
        assertEquals(ActionState.DONE, groupState(emptyList()))
    }

    @Test
    fun actionArgs_canBeEmptyListForKnownToolWithoutValue() {
        val args = actionArgs("browser_click", "{}")
        assertTrue(args.isEmpty())
        assertNull(args.firstOrNull())
    }
}
