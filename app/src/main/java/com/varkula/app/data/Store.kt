package com.varkula.app.data

import androidx.sqlite.db.SupportSQLiteDatabase
import com.varkula.app.model.AppState
import com.varkula.app.model.Chat
import com.varkula.app.model.MemoryBase
import com.varkula.app.model.MemoryFact
import com.varkula.app.model.MemoryType
import com.varkula.app.model.ProviderConfig
import com.varkula.app.model.Project
import com.varkula.app.model.Settings
import com.varkula.app.model.Skill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors

private const val KIND_PROVIDER = "provider"
private const val KIND_PROJECT = "project"
private const val KIND_CHAT = "chat"
private const val KIND_MEMORY = "memory_base"
private const val KIND_SKILL = "skill"
private const val KIND_SETTINGS = "settings"

/**
 * Хранилище состояния поверх Room (SQLite).
 * Чтение — при создании; запись — одной транзакцией в фоновом потоке, по порядку.
 * Если в базе пусто, а рядом лежит старый state.json, он переносится и переименовывается.
 *
 * Базы памяти типа SQLITE хранят факты в таблицах memory_facts / memory_facts_fts
 * (см. MemoryIndexCallback); в JSON-записи records у них остаются только метаданные.
 */
class Store(private val db: VarkulaDatabase, private val legacyJson: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val writer = Executors.newSingleThreadExecutor()

    /** false, если данные не удалось прочитать: тогда не перезаписываем базу пустым состоянием. */
    private var writable = true

    private val flow = MutableStateFlow(runBlocking(Dispatchers.IO) { load() })
    val state: StateFlow<AppState> = flow.asStateFlow()

    private val sql: SupportSQLiteDatabase
        get() = db.openHelper.writableDatabase

    private fun load(): AppState {
        val rows = db.records().all()
        val loaded = if (rows.isEmpty()) {
            importLegacy()
        } else {
            try {
                hydrate(decode(rows))
            } catch (e: Exception) {
                writable = false
                AppState()
            }
        }
        val migrated = migrateMemoryBases(loaded)
        if (migrated != loaded && writable) persistState(migrated)
        return migrated
    }

    /** Сохраняет состояние в БД при загрузке (например, после миграции старых данных). */
    private fun persistState(s: AppState) {
        try {
            db.runInTransaction(Runnable {
                db.records().replaceAll(toRows(s))
                rewriteMemoryIndex(indexedFacts(s))
            })
        } catch (e: Exception) {
            // Индекс не записался — основные данные сохраняются, факты SQLITE-баз остаются в JSON.
            runCatching { db.records().replaceAll(toRows(s, keepSqliteFacts = true)) }
        }
    }

    private fun importLegacy(): AppState {
        if (!legacyJson.exists()) return AppState()
        return try {
            val old = json.decodeFromString(AppState.serializer(), legacyJson.readText())
            val rows = toRows(old)
            val indexed = indexedFacts(old)
            try {
                db.runInTransaction(Runnable {
                    db.records().replaceAll(rows)
                    rewriteMemoryIndex(indexed)
                })
            } catch (e: Exception) {
                // Индекс не записался — состояние всё равно переносим, а факты SQLITE-баз оставляем в JSON.
                db.records().replaceAll(toRows(old, keepSqliteFacts = true))
            }
            legacyJson.renameTo(File(legacyJson.parentFile, legacyJson.name + ".migrated"))
            old
        } catch (e: Exception) {
            writable = false
            AppState()
        }
    }

    /** Меняет состояние только в памяти (потоковый вывод ответа); на диск пишется при следующем [update]. */
    fun preview(block: (AppState) -> AppState) {
        flow.value = block(flow.value)
    }

    @Synchronized
    fun update(block: (AppState) -> AppState) {
        val next = block(flow.value)
        flow.value = next
        if (!writable) return
        val rows = toRows(next)
        val indexed = indexedFacts(next)
        writer.execute {
            try {
                db.runInTransaction(Runnable {
                    db.records().replaceAll(rows)
                    rewriteMemoryIndex(indexed)
                })
            } catch (e: Exception) {
                // Если индекс упал — основные данные сохраняются, а факты SQLITE-баз остаются в JSON, чтобы не потерялись.
                runCatching { db.records().replaceAll(toRows(next, keepSqliteFacts = true)) }
            }
        }
    }

    /**
     * Поиск фактов по FTS4-индексу среди баз указанных id.
     * Возвращает null, если индекс недоступен (ошибка) — тогда вызывающий ищет перебором.
     */
    fun searchIndexedFactIds(baseIds: Set<String>, words: List<String>): Set<String>? {
        if (baseIds.isEmpty() || words.isEmpty()) return emptySet()
        val match = memoryMatchExpression(words)
        return try {
            val rdb = db.openHelper.readableDatabase
            val found = mutableSetOf<String>()
            baseIds.forEach { baseId ->
                rdb.query(
                    "SELECT factId FROM memory_facts_fts WHERE memory_facts_fts MATCH ? AND baseId = ?",
                    arrayOf<Any?>(match, baseId),
                ).use { c ->
                    while (c.moveToNext()) found.add(c.getString(0))
                }
            }
            found
        } catch (e: Exception) {
            null
        }
    }

    private fun hydrate(s: AppState): AppState {
        if (s.memoryBases.none { it.type == MemoryType.SQLITE && it.facts.isEmpty() }) return s
        val grouped = runCatching { readIndexedFacts() }.getOrElse { return s }
        return s.copy(
            memoryBases = s.memoryBases.map { b ->
                if (b.type == MemoryType.SQLITE && b.facts.isEmpty()) {
                    // Непустые факты в JSON бывают только после сбоя индекса — тогда они свежее таблиц.
                    val rows = grouped[b.id]
                    if (!rows.isNullOrEmpty()) b.copy(facts = rows) else b
                } else {
                    b
                }
            },
        )
    }

    private fun readIndexedFacts(): Map<String, List<MemoryFact>> {
        val result = linkedMapOf<String, MutableList<MemoryFact>>()
        sql.query("SELECT id, baseId, position, text, fromAgent, createdAt FROM memory_facts ORDER BY baseId, position").use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val baseId = c.getString(1)
                val text = c.getString(3)
                val fromAgent = c.getInt(4) != 0
                val createdAt = c.getLong(5)
                result.getOrPut(baseId) { mutableListOf() }
                    .add(MemoryFact(id = id, text = text, fromAgent = fromAgent, createdAt = createdAt))
            }
        }
        return result
    }

    private data class IndexedFact(val baseId: String, val position: Int, val fact: MemoryFact)

    private fun indexedFacts(s: AppState): List<IndexedFact> =
        s.memoryBases.filter { it.type == MemoryType.SQLITE }.flatMap { b ->
            b.facts.mapIndexed { i, f -> IndexedFact(b.id, i, f) }
        }

    /** Полная перезапись таблиц индекса в текущей транзакции: чистит удалённые и сконвертированные базы. */
    private fun rewriteMemoryIndex(facts: List<IndexedFact>) {
        val db = sql
        db.execSQL("DELETE FROM memory_facts")
        db.execSQL("DELETE FROM memory_facts_fts")
        facts.forEach { item ->
            val f = item.fact
            db.execSQL(
                "INSERT OR REPLACE INTO memory_facts (id, baseId, position, text, fromAgent, createdAt) VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(f.id, item.baseId, item.position.toLong(), f.text, if (f.fromAgent) 1L else 0L, f.createdAt),
            )
            db.execSQL(
                "INSERT INTO memory_facts_fts (factId, baseId, text) VALUES (?, ?, ?)",
                arrayOf<Any?>(f.id, item.baseId, f.text.lowercase()),
            )
        }
    }

    private fun decode(rows: List<RecordEntity>): AppState {
        fun <T> kind(name: String, ser: KSerializer<T>): List<T> =
            rows.filter { it.kind == name }.sortedBy { it.position }.map { json.decodeFromString(ser, it.payload) }

        val settings = rows.firstOrNull { it.kind == KIND_SETTINGS }
            ?.let { json.decodeFromString(Settings.serializer(), it.payload) }
            ?: Settings()

        return AppState(
            providers = kind(KIND_PROVIDER, ProviderConfig.serializer()),
            projects = kind(KIND_PROJECT, Project.serializer()),
            chats = kind(KIND_CHAT, Chat.serializer()),
            memoryBases = kind(KIND_MEMORY, MemoryBase.serializer()),
            skills = kind(KIND_SKILL, Skill.serializer()),
            settings = settings,
        )
    }

    private fun toRows(s: AppState, keepSqliteFacts: Boolean = false): List<RecordEntity> {
        fun <T> rowsOf(
            kind: String,
            items: List<T>,
            ser: KSerializer<T>,
            id: (T) -> String,
            parent: (T) -> String?,
        ): List<RecordEntity> = items.mapIndexed { i, item ->
            RecordEntity(kind, id(item), parent(item), i, json.encodeToString(ser, item))
        }

        // Факты SQLITE-баз живут в таблицах индекса, поэтому в JSON-записи они пустые.
        val memoryRows = s.memoryBases.mapIndexed { i, b ->
            val stored = if (b.type == MemoryType.SQLITE && !keepSqliteFacts) b.copy(facts = emptyList()) else b
            RecordEntity(KIND_MEMORY, b.id, b.projectId, i, json.encodeToString(MemoryBase.serializer(), stored))
        }

        return rowsOf(KIND_PROVIDER, s.providers, ProviderConfig.serializer(), { it.id }, { null }) +
            rowsOf(KIND_PROJECT, s.projects, Project.serializer(), { it.id }, { null }) +
            rowsOf(KIND_CHAT, s.chats, Chat.serializer(), { it.id }, { it.projectId }) +
            memoryRows +
            rowsOf(KIND_SKILL, s.skills, Skill.serializer(), { it.id }, { null }) +
            listOf(RecordEntity(KIND_SETTINGS, "settings", null, 0, json.encodeToString(Settings.serializer(), s.settings)))
    }
}
