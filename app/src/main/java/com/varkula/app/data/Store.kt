package com.varkula.app.data

import com.varkula.app.model.AppState
import com.varkula.app.model.Chat
import com.varkula.app.model.MemoryBase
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

    private fun load(): AppState {
        val rows = db.records().all()
        if (rows.isEmpty()) return importLegacy()
        return try {
            decode(rows)
        } catch (e: Exception) {
            writable = false
            AppState()
        }
    }

    private fun importLegacy(): AppState {
        if (!legacyJson.exists()) return AppState()
        return try {
            val old = json.decodeFromString(AppState.serializer(), legacyJson.readText())
            db.records().replaceAll(toRows(old))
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
        writer.execute { db.records().replaceAll(rows) }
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

    private fun toRows(s: AppState): List<RecordEntity> {
        fun <T> rowsOf(
            kind: String,
            items: List<T>,
            ser: KSerializer<T>,
            id: (T) -> String,
            parent: (T) -> String?,
        ): List<RecordEntity> = items.mapIndexed { i, item ->
            RecordEntity(kind, id(item), parent(item), i, json.encodeToString(ser, item))
        }

        return rowsOf(KIND_PROVIDER, s.providers, ProviderConfig.serializer(), { it.id }, { null }) +
            rowsOf(KIND_PROJECT, s.projects, Project.serializer(), { it.id }, { null }) +
            rowsOf(KIND_CHAT, s.chats, Chat.serializer(), { it.id }, { it.projectId }) +
            rowsOf(KIND_MEMORY, s.memoryBases, MemoryBase.serializer(), { it.id }, { it.projectId }) +
            rowsOf(KIND_SKILL, s.skills, Skill.serializer(), { it.id }, { null }) +
            listOf(RecordEntity(KIND_SETTINGS, "settings", null, 0, json.encodeToString(Settings.serializer(), s.settings)))
    }
}
