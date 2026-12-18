package com.varkula.app.data

import com.varkula.app.model.AppState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Хранилище состояния. Всё лежит в одном JSON-файле в приватной папке приложения.
 * Запись атомарная: сначала во временный файл, затем переименование.
 */
class Store(private val file: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val flow = MutableStateFlow(load())
    val state: StateFlow<AppState> = flow.asStateFlow()

    private fun load(): AppState {
        if (!file.exists()) return AppState()
        return try {
            json.decodeFromString(AppState.serializer(), file.readText())
        } catch (e: Exception) {
            // Не затираем повреждённый файл: сохраняем его копию и начинаем с чистого состояния.
            file.renameTo(File(file.parentFile, file.name + ".broken"))
            AppState()
        }
    }

    @Synchronized
    fun update(block: (AppState) -> AppState) {
        val next = block(flow.value)
        flow.value = next
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(AppState.serializer(), next))
        tmp.renameTo(file)
    }
}
