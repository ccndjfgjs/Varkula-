package com.varkula.app.agent

import com.varkula.app.model.AppState
import com.varkula.app.model.Chat
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.MemoryBase
import com.varkula.app.model.MemoryFact
import com.varkula.app.model.Project
import com.varkula.app.model.Role
import com.varkula.app.model.Skill
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemPromptTest {

    private fun base(name: String, projectId: String? = null, facts: List<String> = emptyList()) =
        MemoryBase(name = name, projectId = projectId, facts = facts.map { MemoryFact(text = it, fromAgent = false) })

    private fun skill(name: String, baseId: String?, enabled: Boolean = true) =
        Skill(name = name, description = "desc-$name", instructions = "instr-$name", baseId = baseId, enabled = enabled)

    @Test
    fun prompt_containsOnlyFactsOfActiveBase() {
        val a = base("A", facts = listOf("FACT_ALPHA"))
        val b = base("B", facts = listOf("FACT_BETA"))
        val prompt = buildSystemPrompt(AppState(memoryBases = listOf(a, b)), null, Chat(activeBaseId = a.id))
        assertTrue(prompt.contains("Память:"))
        assertTrue(prompt.contains("[A]"))
        assertTrue(prompt.contains("FACT_ALPHA"))
        assertFalse(prompt.contains("FACT_BETA"))
        assertFalse(prompt.contains("[B]"))
    }

    @Test
    fun prompt_containsOnlyEnabledSkillsOfActiveBase() {
        val a = base("A")
        val b = base("B")
        val s = AppState(
            memoryBases = listOf(a, b),
            skills = listOf(
                skill("включён", a.id),
                skill("выключен", a.id, enabled = false),
                skill("чужой", b.id),
                skill("безбазы", null),
            ),
        )
        val prompt = buildSystemPrompt(s, null, Chat(activeBaseId = a.id))
        assertTrue(prompt.contains("Доступные навыки:"))
        assertTrue(prompt.contains("включён"))
        assertFalse(prompt.contains("выключен"))
        assertFalse(prompt.contains("чужой"))
        assertFalse(prompt.contains("безбазы"))
    }

    @Test
    fun prompt_noActiveBase_hasNoMemoryAndNoSkills() {
        val a = base("A", facts = listOf("FACT_ALPHA"))
        val s = AppState(memoryBases = listOf(a), skills = listOf(skill("SKILL_ALPHA", a.id)))
        val prompt = buildSystemPrompt(s, null, Chat(activeBaseId = null))
        assertFalse(prompt.contains("Память:"))
        assertFalse(prompt.contains("Доступные навыки:"))
        assertFalse(prompt.contains("FACT_ALPHA"))
        assertFalse(prompt.contains("SKILL_ALPHA"))
    }

    @Test
    fun prompt_projectDoesNotMixAllProjectBases() {
        val projectBase = base("Проект", projectId = "p", facts = listOf("факт проекта"))
        val active = base("Активная", facts = listOf("факт активной"))
        val p = Project(name = "P", memoryBaseIds = listOf(projectBase.id))
        val chat = Chat(projectId = p.id, activeBaseId = active.id)
        val prompt = buildSystemPrompt(AppState(memoryBases = listOf(projectBase, active), projects = listOf(p)), p, chat)
        assertTrue(prompt.contains("факт активной"))
        assertFalse(prompt.contains("факт проекта"))
        assertFalse(prompt.contains("[Проект]"))
    }

    @Test
    fun prompt_deletedActiveBase_hasNoMemory() {
        val a = base("A", facts = listOf("кофе"))
        val s = AppState(memoryBases = listOf(a), skills = listOf(skill("навык", a.id)))
        val prompt = buildSystemPrompt(s, null, Chat(activeBaseId = "deleted"))
        assertFalse(prompt.contains("Память:"))
        assertFalse(prompt.contains("Доступные навыки:"))
    }

    @Test
    fun prompt_explicitMentionedSkillWorksFromAnyBase() {
        val a = base("A")
        val b = base("B")
        val other = skill("явный", b.id)
        val chat = Chat(
            activeBaseId = a.id,
            messages = listOf(ChatMessage(role = Role.USER, text = "@явный", skillIds = listOf(other.id))),
        )
        val prompt = buildSystemPrompt(AppState(memoryBases = listOf(a, b), skills = listOf(other)), null, chat)
        assertTrue(prompt.contains("Пользователь явно вызвал навыки для этого сообщения:"))
        assertTrue(prompt.contains("instr-явный"))
    }
}
