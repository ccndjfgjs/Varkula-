package com.varkula.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Одна строка = одна сущность (провайдер, проект, чат, база памяти, навык, настройки).
 * payload — JSON самой сущности; kind/parentId/position нужны для выборок и порядка.
 * parentId: для чата и базы памяти — id проекта (null — обычный чат / личная база).
 */
@Entity(
    tableName = "records",
    primaryKeys = ["kind", "id"],
    indices = [Index(value = ["kind", "parentId"])],
)
data class RecordEntity(
    val kind: String,
    val id: String,
    val parentId: String?,
    val position: Int,
    val payload: String,
)

@Dao
abstract class RecordDao {
    @Query("SELECT * FROM records ORDER BY kind, position")
    abstract fun all(): List<RecordEntity>

    @Query("DELETE FROM records")
    abstract fun clear()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract fun insertAll(rows: List<RecordEntity>)

    /** Полная замена содержимого одной транзакцией: состояние всегда целое. */
    @Transaction
    open fun replaceAll(rows: List<RecordEntity>) {
        clear()
        insertAll(rows)
    }
}

@Database(entities = [RecordEntity::class], version = 1, exportSchema = false)
abstract class VarkulaDatabase : RoomDatabase() {
    abstract fun records(): RecordDao

    companion object {
        fun create(context: Context): VarkulaDatabase =
            Room.databaseBuilder(context, VarkulaDatabase::class.java, "varkula.db")
                .addCallback(MemoryIndexCallback())
                .build()
    }
}

/**
 * Вспомогательные таблицы памяти для баз типа SQLite с индексом.
 * Живут вне entities, чтобы не менять версию Room; создаются сырым SQL идемпотентно.
 */
class MemoryIndexCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) = ensureMemoryIndexTables(db)
    override fun onOpen(db: SupportSQLiteDatabase) = ensureMemoryIndexTables(db)
}

/** Создаёт таблицу фактов и FTS4-индекс, если их ещё нет. */
fun ensureMemoryIndexTables(db: SupportSQLiteDatabase) {
    db.execSQL(
        "CREATE TABLE IF NOT EXISTS memory_facts (" +
            "id TEXT PRIMARY KEY NOT NULL, " +
            "baseId TEXT NOT NULL, " +
            "position INTEGER NOT NULL, " +
            "text TEXT NOT NULL, " +
            "fromAgent INTEGER NOT NULL, " +
            "createdAt INTEGER NOT NULL)"
    )
    db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_facts_baseId ON memory_facts(baseId)")
    db.execSQL(
        "CREATE VIRTUAL TABLE IF NOT EXISTS memory_facts_fts USING FTS4(" +
            "factId, baseId, text, notindexed=factId, notindexed=baseId)"
    )
}
