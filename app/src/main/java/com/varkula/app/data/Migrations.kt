package com.varkula.app.data

import com.varkula.app.model.AppState
import com.varkula.app.model.MemoryBase

/**
 * Идемпотентная миграция старых данных к модели «одна активная база на чат, навык принадлежит базе».
 * Вызывается один раз при загрузке состояния из БД (`Store.load`).
 */
fun migrateMemoryBases(s: AppState): AppState {
    var out = s
    // 1. Навыки без базы → первая личная база; если личной нет — создаётся «Мои навыки».
    if (out.skills.any { it.baseId == null }) {
        val existingPersonal = out.memoryBases.firstOrNull { it.projectId == null }
        val personal = existingPersonal ?: MemoryBase(name = DEFAULT_SKILL_BASE_NAME).also { base ->
            out = out.copy(memoryBases = out.memoryBases + base)
        }
        out = out.copy(skills = out.skills.map { if (it.baseId == null) it.copy(baseId = personal.id) else it })
    }
    // 2. Чаты: старые подключённые базы превращаются в одну активную; старый список очищается.
    if (out.chats.any { it.contextBaseIds.isNotEmpty() }) {
        val bases = out.memoryBases
        out = out.copy(chats = out.chats.map { c ->
            if (c.contextBaseIds.isEmpty()) {
                c
            } else {
                val active = c.activeBaseId ?: c.contextBaseIds.firstOrNull { id -> bases.any { it.id == id } }
                c.copy(activeBaseId = active, contextBaseIds = emptyList())
            }
        })
    }
    // 3. Последняя выбранная база: если не задана — первая личная база (если есть).
    if (out.settings.lastActiveBaseId == null) {
        val personal = out.memoryBases.firstOrNull { it.projectId == null }
        if (personal != null) out = out.copy(settings = out.settings.copy(lastActiveBaseId = personal.id))
    }
    return out
}
