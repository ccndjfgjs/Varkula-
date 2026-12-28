package com.varkula.app.data

import com.varkula.app.model.AppState
import com.varkula.app.model.Chat
import com.varkula.app.model.MemoryBase
import com.varkula.app.model.Settings
import com.varkula.app.model.Skill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MigrationsTest {

    private fun base(name: String, projectId: String? = null) = MemoryBase(name = name, projectId = projectId)

    @Test
    fun skillsWithoutBase_attachToExistingPersonalBase() {
        val personal = base("Личное")
        val projectBase = base("Проект", projectId = "p1")
        val s = AppState(
            memoryBases = listOf(projectBase, personal),
            skills = listOf(Skill(name = "A", description = "d", instructions = "i")),
        )
        val m = migrateMemoryBases(s)
        assertEquals(personal.id, m.skills.single().baseId)
        assertEquals(2, m.memoryBases.size)
    }

    @Test
    fun skillsWithoutBase_noPersonalBase_createsDefaultAndPicksItAsLast() {
        val s = AppState(
            memoryBases = listOf(base("Проект", projectId = "p1")),
            skills = listOf(Skill(name = "A", description = "d", instructions = "i")),
        )
        val m = migrateMemoryBases(s)
        assertEquals(2, m.memoryBases.size)
        val created = m.memoryBases.first { it.projectId == null }
        assertEquals(DEFAULT_SKILL_BASE_NAME, created.name)
        assertEquals(created.id, m.skills.single().baseId)
        assertEquals(created.id, m.settings.lastActiveBaseId)
    }

    @Test
    fun existingSkillBase_isNotTouched() {
        val b1 = base("A")
        val b2 = base("B")
        val skill = Skill(name = "S", description = "d", instructions = "i", baseId = b2.id)
        val m = migrateMemoryBases(AppState(memoryBases = listOf(b1, b2), skills = listOf(skill)))
        assertEquals(b2.id, m.skills.single().baseId)
    }

    @Test
    fun chats_contextBaseIds_becomeSingleExistingActiveBase() {
        val b1 = base("A")
        val b2 = base("B")
        val chat = Chat(contextBaseIds = listOf("missing", b2.id, b1.id))
        val m = migrateMemoryBases(AppState(memoryBases = listOf(b1, b2), chats = listOf(chat)))
        assertEquals(b2.id, m.chats.single().activeBaseId)
        assertTrue(m.chats.single().contextBaseIds.isEmpty())
    }

    @Test
    fun chats_contextBaseIds_noneExisting_givesNullActive() {
        val chat = Chat(contextBaseIds = listOf("x"))
        val m = migrateMemoryBases(AppState(chats = listOf(chat)))
        assertNull(m.chats.single().activeBaseId)
        assertTrue(m.chats.single().contextBaseIds.isEmpty())
    }

    @Test
    fun chats_existingActiveBase_keptAndOldFieldCleared() {
        val b1 = base("A")
        val b2 = base("B")
        val chat = Chat(activeBaseId = b1.id, contextBaseIds = listOf(b2.id))
        val m = migrateMemoryBases(AppState(memoryBases = listOf(b1, b2), chats = listOf(chat)))
        assertEquals(b1.id, m.chats.single().activeBaseId)
        assertTrue(m.chats.single().contextBaseIds.isEmpty())
    }

    @Test
    fun lastActiveBase_filledFromFirstPersonalBase() {
        val projectBase = base("Проект", projectId = "p")
        val personal = base("Личное")
        val s = AppState(memoryBases = listOf(projectBase, personal), settings = Settings())
        assertEquals(personal.id, migrateMemoryBases(s).settings.lastActiveBaseId)
    }

    @Test
    fun lastActiveBase_existingValuePreserved_noPersonalStaysNull() {
        val b = base("A")
        val p = base("P", projectId = "x")
        val s = AppState(memoryBases = listOf(b, p), settings = Settings(lastActiveBaseId = b.id))
        assertEquals(b.id, migrateMemoryBases(s).settings.lastActiveBaseId)
        assertNull(migrateMemoryBases(AppState(memoryBases = listOf(p), settings = Settings())).settings.lastActiveBaseId)
    }

    @Test
    fun emptyState_unchanged() {
        val s = AppState()
        assertEquals(s, migrateMemoryBases(s))
    }

    @Test
    fun secondRun_changesNothing() {
        val personal = base("Личное")
        val s = AppState(
            memoryBases = listOf(personal),
            skills = listOf(Skill(name = "A", description = "d", instructions = "i")),
            chats = listOf(Chat(contextBaseIds = listOf(personal.id))),
            settings = Settings(),
        )
        val once = migrateMemoryBases(s)
        val twice = migrateMemoryBases(once)
        assertEquals(once, twice)
    }
}
