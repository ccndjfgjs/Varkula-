package com.varkula.app.data

import com.varkula.app.model.AppState
import com.varkula.app.model.MemoryBase
import com.varkula.app.model.MemoryFact
import com.varkula.app.model.MemoryType
import com.varkula.app.model.Project
import com.varkula.app.model.Skill

/** Имя личной базы, которая создаётся автоматически, когда агенту некуда записать факт или навык. */
const val DEFAULT_SKILL_BASE_NAME = "Мои навыки"

/** Ответ инструмента memory_search, если у чата нет активной базы памяти. */
const val NO_ACTIVE_BASE_MESSAGE = "База памяти не выбрана: выберите базу в чате («+» → «База памяти»)."

/**
 * Чистые правила работы с активной базой памяти чата.
 * Не зависят от Android — покрыты юнит-тестами (`MemoryRulesTest`), ViewModel и инструменты их вызывают.
 */

/** База по умолчанию для нового чата: в проекте — первая существующая из баз проекта; без проекта — последняя выбранная. */
fun defaultBaseIdForNewChat(s: AppState, projectId: String?): String? {
    if (projectId != null) {
        val project = s.projects.firstOrNull { it.id == projectId } ?: return null
        return project.memoryBaseIds.firstOrNull { id -> s.memoryBases.any { it.id == id } }
    }
    return s.settings.lastActiveBaseId?.takeIf { id -> s.memoryBases.any { it.id == id } }
}

/** Какая база сейчас активна у чата: состояние чата главнее запасного id из снимка хода. */
private fun activeBaseIdOf(s: AppState, chatId: String?, fallbackBaseId: String?): String? {
    val chat = chatId?.let { id -> s.chats.firstOrNull { it.id == id } }
    return if (chat != null) chat.activeBaseId else fallbackBaseId
}

/** Активная база памяти чата или null, если база не выбрана (или уже удалена). */
fun activeBaseFor(s: AppState, chatId: String?, fallbackBaseId: String? = null): MemoryBase? {
    val id = activeBaseIdOf(s, chatId, fallbackBaseId) ?: return null
    return s.memoryBases.firstOrNull { it.id == id }
}

/** Выбор базы для текущего чата: непустой выбор запоминается как последний для новых чатов; null («Без базы») его не трогает. */
fun selectActiveBase(s: AppState, chatId: String, baseId: String?): AppState {
    if (s.chats.none { it.id == chatId }) return s
    return s.copy(
        chats = s.chats.map { if (it.id == chatId) it.copy(activeBaseId = baseId) else it },
        settings = if (baseId != null) s.settings.copy(lastActiveBaseId = baseId) else s.settings,
    )
}

/**
 * Гарантирует чату активную базу для записи факта или навыка: если базы нет, берётся первая личная база
 * или создаётся «Мои навыки»; она становится активной у чата и последней выбранной.
 */
fun ensureActiveBase(s: AppState, chatId: String?, fallbackBaseId: String? = null): AppState {
    val chat = chatId?.let { id -> s.chats.firstOrNull { it.id == id } }
    val existingId = activeBaseIdOf(s, chatId, fallbackBaseId)?.takeIf { id -> s.memoryBases.any { it.id == id } }
    if (existingId != null) {
        // База из снимка хода ещё жива, а в чате она не записана — закрепляем.
        if (chat != null && chat.activeBaseId != existingId) {
            return s.copy(chats = s.chats.map { if (it.id == chat.id) it.copy(activeBaseId = existingId) else it })
        }
        return s
    }
    val personal = s.memoryBases.firstOrNull { it.projectId == null }
    val base = personal ?: MemoryBase(name = DEFAULT_SKILL_BASE_NAME)
    return s.copy(
        memoryBases = if (personal == null) s.memoryBases + base else s.memoryBases,
        chats = if (chat != null) s.chats.map { if (it.id == chat.id) it.copy(activeBaseId = base.id) else it } else s.chats,
        settings = s.settings.copy(lastActiveBaseId = base.id),
    )
}

/** Записывает факт в активную базу чата (при отсутствии базы — через [ensureActiveBase]). Возвращает новое состояние и базу. */
fun addFactToActiveBase(
    s: AppState,
    chatId: String?,
    fallbackBaseId: String?,
    fact: MemoryFact,
): Pair<AppState, MemoryBase> {
    val ensured = ensureActiveBase(s, chatId, fallbackBaseId)
    val base = activeBaseFor(ensured, chatId, fallbackBaseId)
        ?: error("Не удалось выбрать базу памяти")
    val updated = base.copy(facts = base.facts + fact)
    return ensured.copy(memoryBases = ensured.memoryBases.map { if (it.id == base.id) updated else it }) to updated
}

/** Создаёт навык в активной базе чата (при отсутствии базы — через [ensureActiveBase]); project.skillIds не трогает. */
fun createSkillInActiveBase(
    s: AppState,
    chatId: String?,
    fallbackBaseId: String?,
    draft: Skill,
): Pair<AppState, Skill> {
    val ensured = ensureActiveBase(s, chatId, fallbackBaseId)
    val base = activeBaseFor(ensured, chatId, fallbackBaseId)
        ?: error("Не удалось выбрать базу памяти")
    val skill = draft.copy(baseId = base.id)
    return ensured.copy(skills = ensured.skills + skill) to skill
}

/** Удаляет базу памяти и все ссылки на неё: навыки базы, активную базу чатов, последнюю выбранную и списки проектов. */
fun deleteMemoryBaseAndRefs(s: AppState, id: String): AppState {
    val removedSkills = s.skills.filter { it.baseId == id }.map { it.id }.toSet()
    return s.copy(
        memoryBases = s.memoryBases.filterNot { it.id == id },
        skills = s.skills.filterNot { it.baseId == id },
        chats = s.chats.map { if (it.activeBaseId == id) it.copy(activeBaseId = null) else it },
        projects = s.projects.map { p ->
            val bases = p.memoryBaseIds - id
            val skills = if (removedSkills.isEmpty()) p.skillIds else p.skillIds.filterNot { it in removedSkills }
            if (bases == p.memoryBaseIds && skills == p.skillIds) p else p.copy(memoryBaseIds = bases, skillIds = skills)
        },
        settings = if (s.settings.lastActiveBaseId == id) s.settings.copy(lastActiveBaseId = null) else s.settings,
    )
}

/** Навыки, принадлежащие базам проекта (для счётчика на карточке проекта). */
fun projectSkills(s: AppState, p: Project): List<Skill> =
    s.skills.filter { it.baseId != null && it.baseId in p.memoryBaseIds }

/**
 * Поиск по словам в одной базе памяти. [indexedIds] — кандидаты из FTS4-индекса (для SQLITE-баз),
 * null — индекса нет или он пуст, ищем перебором. Возвращает строки с пометкой [имя базы] или отказ.
 */
fun memorySearchReply(base: MemoryBase?, words: List<String>, indexedIds: Set<String>? = null): String {
    if (base == null) return NO_ACTIVE_BASE_MESSAGE
    val allowed: Set<String>? = when {
        base.type != MemoryType.SQLITE -> null
        indexedIds == null -> null
        // Индекс пуст, а факты в памяти есть — он мог не собраться: честнее искать перебором.
        indexedIds.isEmpty() && base.facts.isNotEmpty() -> null
        else -> indexedIds
    }
    val hits = base.facts.mapNotNull { f ->
        val text = f.text.lowercase()
        val score = words.count { it in text }
        if (allowed != null) {
            if (f.id !in allowed) return@mapNotNull null
            // Индекс мог найти факт по префиксу слова, даже если подстрока не совпала.
            score.coerceAtLeast(1) to f.text
        } else if (score > 0) {
            score to f.text
        } else {
            null
        }
    }.sortedByDescending { it.first }.map { it.second }
    return if (hits.isEmpty()) {
        "По запросу «${words.joinToString(" ")}» ничего не найдено в базе «${base.name}»"
    } else {
        hits.take(50).joinToString("\n") { "[${base.name}] $it" }
    }
}
