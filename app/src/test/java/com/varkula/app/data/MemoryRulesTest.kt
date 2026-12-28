package com.varkula.app.data

import com.varkula.app.model.AppState
import com.varkula.app.model.Chat
import com.varkula.app.model.MemoryBase
import com.varkula.app.model.MemoryFact
import com.varkula.app.model.MemoryType
import com.varkula.app.model.Project
import com.varkula.app.model.Settings
import com.varkula.app.model.Skill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryRulesTest {

    private fun base(
        name: String,
        projectId: String? = null,
        facts: List<MemoryFact> = emptyList(),
        type: MemoryType = MemoryType.PLAIN,
    ) = MemoryBase(name = name, projectId = projectId, facts = facts, type = type)

    private fun skill(name: String, baseId: String? = null, enabled: Boolean = true) =
        Skill(name = name, description = "d", instructions = "i", baseId = baseId, enabled = enabled)

    @Test
    fun defaultBase_inProject_firstExistingProjectBase() {
        val b1 = base("A")
        val b2 = base("B")
        val project = Project(name = "P", memoryBaseIds = listOf("gone", b2.id, b1.id))
        val s = AppState(memoryBases = listOf(b1, b2), projects = listOf(project))
        assertEquals(b2.id, defaultBaseIdForNewChat(s, project.id))
    }

    @Test
    fun defaultBase_inProjectWithoutBases_isNull() {
        val a = base("A")
        val project = Project(name = "P")
        val s = AppState(memoryBases = listOf(a), projects = listOf(project), settings = Settings(lastActiveBaseId = a.id))
        assertNull(defaultBaseIdForNewChat(s, project.id))
        assertNull(defaultBaseIdForNewChat(s, "no-such-project"))
    }

    @Test
    fun defaultBase_noProject_lastActiveIfExists() {
        val a = base("A")
        val b = base("B")
        val s = AppState(memoryBases = listOf(a, b), settings = Settings(lastActiveBaseId = b.id))
        assertEquals(b.id, defaultBaseIdForNewChat(s, null))
        assertNull(defaultBaseIdForNewChat(s.copy(settings = Settings(lastActiveBaseId = "missing")), null))
        assertNull(defaultBaseIdForNewChat(s.copy(settings = Settings()), null))
    }

    @Test
    fun selectActiveBase_updatesChatAndLastSelected() {
        val a = base("A")
        val b = base("B")
        val c1 = Chat()
        val c2 = Chat(activeBaseId = b.id)
        val s = AppState(memoryBases = listOf(a, b), chats = listOf(c1, c2), settings = Settings(lastActiveBaseId = a.id))
        val next = selectActiveBase(s, c1.id, b.id)
        assertEquals(b.id, next.chats.first { it.id == c1.id }.activeBaseId)
        assertEquals(b.id, next.settings.lastActiveBaseId)
        assertEquals(b.id, next.chats.first { it.id == c2.id }.activeBaseId)
        assertEquals(a.id, s.chats.first { it.id == c1.id }.activeBaseId ?: a.id)
    }

    @Test
    fun selectActiveBase_nullDoesNotTouchLast() {
        val a = base("A")
        val chat = Chat(activeBaseId = a.id)
        val s = AppState(memoryBases = listOf(a), chats = listOf(chat), settings = Settings(lastActiveBaseId = a.id))
        val next = selectActiveBase(s, chat.id, null)
        assertNull(next.chats.single().activeBaseId)
        assertEquals(a.id, next.settings.lastActiveBaseId)
    }

    @Test
    fun deleteMemoryBase_removesSkillsAndReferences() {
        val a = base("A")
        val b = base("B")
        val sa = skill("SA", a.id)
        val sb = skill("SB", b.id)
        val project = Project(name = "P", memoryBaseIds = listOf(a.id, b.id), skillIds = listOf(sa.id, sb.id))
        val chatA = Chat(activeBaseId = a.id)
        val chatB = Chat(activeBaseId = b.id)
        val s = AppState(
            memoryBases = listOf(a, b),
            skills = listOf(sa, sb),
            projects = listOf(project),
            chats = listOf(chatA, chatB),
            settings = Settings(lastActiveBaseId = a.id),
        )
        val next = deleteMemoryBaseAndRefs(s, a.id)
        assertEquals(listOf(b.id), next.memoryBases.map { it.id })
        assertEquals(listOf(sb.id), next.skills.map { it.id })
        assertNull(next.chats.first { it.id == chatA.id }.activeBaseId)
        assertEquals(b.id, next.chats.first { it.id == chatB.id }.activeBaseId)
        assertNull(next.settings.lastActiveBaseId)
        assertEquals(listOf(b.id), next.projects.single().memoryBaseIds)
        assertEquals(listOf(sb.id), next.projects.single().skillIds)
    }

    @Test
    fun deleteMemoryBase_keepsLastActiveIfOtherBase() {
        val a = base("A")
        val b = base("B")
        val s = AppState(memoryBases = listOf(a, b), settings = Settings(lastActiveBaseId = b.id))
        assertEquals(b.id, deleteMemoryBaseAndRefs(s, a.id).settings.lastActiveBaseId)
    }

    @Test
    fun addFact_writesToActiveBaseOnly() {
        val a = base("A")
        val b = base("B")
        val chat = Chat(activeBaseId = b.id)
        val s = AppState(memoryBases = listOf(a, b), chats = listOf(chat))
        val (next, selected) = addFactToActiveBase(s, chat.id, null, MemoryFact(text = "Люблю кофе", fromAgent = true))
        assertEquals(b.id, selected.id)
        assertEquals("B", selected.name)
        assertTrue(next.memoryBases.first { it.id == b.id }.facts.any { it.text == "Люблю кофе" && it.fromAgent })
        assertTrue(next.memoryBases.first { it.id == a.id }.facts.isEmpty())
        assertEquals(b.id, next.chats.single().activeBaseId)
    }

    @Test
    fun addFact_noActiveBase_usesPersonalBaseAndMakesItActive() {
        val projectBase = base("Проект", projectId = "p")
        val personal = base("Личное")
        val chat = Chat()
        val s = AppState(memoryBases = listOf(projectBase, personal), chats = listOf(chat), settings = Settings())
        val (next, selected) = addFactToActiveBase(s, chat.id, null, MemoryFact(text = "Факт", fromAgent = true))
        assertEquals(personal.id, selected.id)
        assertEquals(personal.id, next.chats.single().activeBaseId)
        assertEquals(personal.id, next.settings.lastActiveBaseId)
        assertEquals(1, next.memoryBases.first { it.id == personal.id }.facts.size)
        assertTrue(next.memoryBases.first { it.id == projectBase.id }.facts.isEmpty())
    }

    @Test
    fun addFact_noActiveBaseAndNoPersonal_createsDefaultBase() {
        val projectBase = base("Проект", projectId = "p")
        val chat = Chat()
        val s = AppState(memoryBases = listOf(projectBase), chats = listOf(chat), settings = Settings())
        val (next, selected) = addFactToActiveBase(s, chat.id, null, MemoryFact(text = "Факт", fromAgent = true))
        assertEquals(DEFAULT_SKILL_BASE_NAME, selected.name)
        assertNull(selected.projectId)
        assertEquals(2, next.memoryBases.size)
        assertEquals(selected.id, next.chats.single().activeBaseId)
        assertEquals(selected.id, next.settings.lastActiveBaseId)
        assertEquals(listOf("Факт"), next.memoryBases.first { it.id == selected.id }.facts.map { it.text })
    }

    @Test
    fun addFact_deletedActiveBase_fallsBackToPersonalAndReplacesBrokenRef() {
        val personal = base("Личное")
        val chat = Chat(activeBaseId = "deleted")
        val s = AppState(memoryBases = listOf(personal), chats = listOf(chat))
        val (next, selected) = addFactToActiveBase(s, chat.id, "deleted", MemoryFact(text = "Ф", fromAgent = true))
        assertEquals(personal.id, selected.id)
        assertEquals(personal.id, next.chats.single().activeBaseId)
    }

    @Test
    fun createSkill_setsActiveBaseId_andDoesNotTouchProjectSkillIds() {
        val a = base("A")
        val b = base("B")
        val project = Project(name = "P", memoryBaseIds = listOf(a.id), skillIds = listOf("old"))
        val chat = Chat(projectId = project.id, activeBaseId = b.id)
        val s = AppState(memoryBases = listOf(a, b), projects = listOf(project), chats = listOf(chat))
        val draft = Skill(name = "Н", description = "d", instructions = "i", createdByAgent = true)
        val (next, created) = createSkillInActiveBase(s, chat.id, null, draft)
        assertEquals(b.id, created.baseId)
        assertEquals(listOf(created.id), next.skills.map { it.id })
        assertEquals(listOf("old"), next.projects.single().skillIds)
    }

    @Test
    fun createSkill_noActiveBase_createsDefaultAndAttaches() {
        val chat = Chat()
        val s = AppState(chats = listOf(chat), settings = Settings())
        val draft = Skill(name = "Н", description = "d", instructions = "i")
        val (next, created) = createSkillInActiveBase(s, chat.id, null, draft)
        val createdBase = next.memoryBases.single()
        assertEquals(DEFAULT_SKILL_BASE_NAME, createdBase.name)
        assertEquals(createdBase.id, created.baseId)
        assertEquals(createdBase.id, next.chats.single().activeBaseId)
        assertEquals(createdBase.id, next.settings.lastActiveBaseId)
    }

    @Test
    fun memorySearch_noBase_givesClearRefusal() {
        assertEquals(NO_ACTIVE_BASE_MESSAGE, memorySearchReply(null, listOf("кофе")))
        val chat = Chat()
        val s = AppState(
            memoryBases = listOf(base("A", facts = listOf(MemoryFact(text = "кофе", fromAgent = false)))),
            chats = listOf(chat),
        )
        assertNull(activeBaseFor(s, chat.id))
    }

    @Test
    fun memorySearch_findsOnlyInGivenActiveBase() {
        val a = base("A", facts = listOf(MemoryFact(text = "Люблю кофе", fromAgent = false)))
        val b = base("B", facts = listOf(MemoryFact(text = "Кофе по утрам", fromAgent = false)))
        val replyA = memorySearchReply(a, listOf("кофе"))
        assertTrue(replyA.contains("[A] Люблю кофе"))
        assertFalse(replyA.contains("Кофе по утрам"))
        assertFalse(replyA.contains("[B]"))
        val replyB = memorySearchReply(b, listOf("кофе"))
        assertTrue(replyB.contains("[B] Кофе по утрам"))
        assertFalse(replyB.contains("Люблю кофе"))
    }

    @Test
    fun memorySearch_nothingFound_mentionsBaseName() {
        val a = base("A", facts = listOf(MemoryFact(text = "Привет", fromAgent = false)))
        val reply = memorySearchReply(a, listOf("кофе"))
        assertTrue(reply.contains("ничего не найдено"))
        assertTrue(reply.contains("A"))
    }

    @Test
    fun memorySearch_sqliteIndexFiltersFacts() {
        val f1 = MemoryFact(text = "Факт один", fromAgent = false)
        val f2 = MemoryFact(text = "Факт два", fromAgent = false)
        val b = base("S", facts = listOf(f1, f2), type = MemoryType.SQLITE)
        val reply = memorySearchReply(b, listOf("факт"), setOf(f2.id))
        assertTrue(reply.contains("Факт два"))
        assertFalse(reply.contains("Факт один"))
        // Индекс пуст, а факты есть — честный перебор.
        val fallback = memorySearchReply(b, listOf("факт"), emptySet())
        assertTrue(fallback.contains("Факт один"))
        assertTrue(fallback.contains("Факт два"))
        // Индекс недоступен — тоже перебор.
        val nullIndex = memorySearchReply(b, listOf("факт"), null)
        assertTrue(nullIndex.contains("Факт один"))
    }

    @Test
    fun projectSkills_countsOnlySkillsOfProjectBases() {
        val a = base("A")
        val pBase = base("P", projectId = "p")
        val other = base("O")
        val s = AppState(
            memoryBases = listOf(a, pBase, other),
            skills = listOf(skill("sa", a.id), skill("sp", pBase.id), skill("so", other.id), skill("none", null)),
        )
        val project = Project(name = "P", memoryBaseIds = listOf(pBase.id, a.id))
        assertEquals(listOf("sa", "sp"), projectSkills(s, project).map { it.name })
    }
}
