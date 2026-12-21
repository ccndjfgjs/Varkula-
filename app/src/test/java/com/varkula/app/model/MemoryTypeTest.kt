package com.varkula.app.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryTypeTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun oldBaseWithoutType_readsAsPlain() {
        val old = """{"id":"b1","name":"Старая база","facts":[{"id":"f1","text":"факт","fromAgent":false,"createdAt":1}]}"""
        val base = json.decodeFromString(MemoryBase.serializer(), old)
        assertEquals(MemoryType.PLAIN, base.type)
        assertEquals("Старая база", base.name)
        assertEquals(1, base.facts.size)
    }

    @Test
    fun baseWithSqliteType_readsAsSqlite() {
        val raw = """{"id":"b2","name":"Индекс","type":"SQLITE"}"""
        val base = json.decodeFromString(MemoryBase.serializer(), raw)
        assertEquals(MemoryType.SQLITE, base.type)
    }

    @Test
    fun encodeDefaults_writesPlainType() {
        val encoded = json.encodeToString(MemoryBase.serializer(), MemoryBase(name = "Новая"))
        assertTrue(encoded.contains("\"type\":\"PLAIN\""))
    }

    @Test
    fun encodeDecode_sqliteBaseRoundTrip() {
        val base = MemoryBase(
            name = "SQLite база",
            projectId = "p1",
            type = MemoryType.SQLITE,
            facts = listOf(MemoryFact(id = "f1", text = "важный факт", fromAgent = true, createdAt = 42)),
        )
        val encoded = json.encodeToString(MemoryBase.serializer(), base)
        assertTrue(encoded.contains("\"type\":\"SQLITE\""))
        val decoded = json.decodeFromString(MemoryBase.serializer(), encoded)
        assertEquals(base, decoded)
    }

    @Test
    fun labelsAndDescriptionsAreRussian() {
        assertEquals("Обычная", MemoryType.PLAIN.label)
        assertEquals("SQLite с индексом", MemoryType.SQLITE.label)
        assertTrue(MemoryType.PLAIN.description.isNotBlank())
        assertTrue(MemoryType.SQLITE.description.isNotBlank())
    }
}
