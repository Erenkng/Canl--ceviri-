package com.erenkng.canliceviri.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Side
import com.erenkng.canliceviri.Turn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface HistoryStore {
    /** Kaydeder ve kaydın numarasıyla döner. */
    suspend fun add(turn: Turn): Turn
    suspend fun all(): List<Turn>
    suspend fun delete(id: Long)
    suspend fun clear()
}

class SqliteHistoryStore(
    context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : HistoryStore {
    private val db = object : SQLiteOpenHelper(context, "gecmis.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) = db.execSQL(
            """CREATE TABLE turns(
                id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER NOT NULL, speaker TEXT NOT NULL,
                from_code TEXT NOT NULL, to_code TEXT NOT NULL, source TEXT NOT NULL, translated TEXT NOT NULL)""",
        )

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    override suspend fun add(turn: Turn): Turn = withContext(io) {
        val id = db.writableDatabase.insertOrThrow(
            "turns", null,
            ContentValues().apply {
                put("at", turn.at)
                put("speaker", turn.speaker.name)
                put("from_code", turn.from.code)
                put("to_code", turn.to.code)
                put("source", turn.source)
                put("translated", turn.translated)
            },
        )
        turn.copy(id = id)
    }

    override suspend fun all(): List<Turn> = withContext(io) {
        val columns = arrayOf("id", "at", "speaker", "from_code", "to_code", "source", "translated")
        db.readableDatabase.query("turns", columns, null, null, null, null, "at DESC, id DESC").use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Turn(
                            id = c.getLong(0),
                            at = c.getLong(1),
                            speaker = Side.valueOf(c.getString(2)),
                            from = Language.of(c.getString(3)) ?: continue,
                            to = Language.of(c.getString(4)) ?: continue,
                            source = c.getString(5),
                            translated = c.getString(6),
                        ),
                    )
                }
            }
        }
    }

    override suspend fun delete(id: Long): Unit = withContext(io) {
        db.writableDatabase.delete("turns", "id = ?", arrayOf(id.toString()))
    }

    override suspend fun clear(): Unit = withContext(io) {
        db.writableDatabase.delete("turns", null, null)
    }
}
