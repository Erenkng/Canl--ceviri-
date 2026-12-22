package com.erenkng.canliceviri.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Phrase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface PhraseStore {
    /** En son eklenen başta. */
    suspend fun all(): List<Phrase>
    suspend fun add(text: String, from: Language)
    suspend fun keepTranslation(id: Long, to: Language, text: String)
    suspend fun delete(id: Long)
}

class SqlitePhraseStore(
    context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : PhraseStore {
    private val db = object : SQLiteOpenHelper(context, "cumleler.db", null, 1) {
        override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE phrases(id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, from_code TEXT NOT NULL, UNIQUE(text, from_code))")
            db.execSQL(
                """CREATE TABLE translations(
                    phrase INTEGER NOT NULL REFERENCES phrases(id) ON DELETE CASCADE,
                    to_code TEXT NOT NULL, text TEXT NOT NULL, PRIMARY KEY(phrase, to_code))""",
            )
            Starters.asReversed().forEach { insert(db, it, Language.Turkish) }
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private fun insert(db: SQLiteDatabase, text: String, from: Language) {
        val row = ContentValues().apply {
            put("text", text)
            put("from_code", from.code)
        }
        db.insertWithOnConflict("phrases", null, row, SQLiteDatabase.CONFLICT_IGNORE)
    }

    override suspend fun all(): List<Phrase> = withContext(io) {
        val translations = mutableMapOf<Long, MutableMap<Language, String>>()
        db.readableDatabase.query("translations", arrayOf("phrase", "to_code", "text"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) {
                val to = Language.of(c.getString(1)) ?: continue
                translations.getOrPut(c.getLong(0), ::mutableMapOf)[to] = c.getString(2)
            }
        }
        db.readableDatabase.query("phrases", arrayOf("id", "text", "from_code"), null, null, null, null, "id DESC").use { c ->
            buildList {
                while (c.moveToNext()) {
                    val from = Language.of(c.getString(2)) ?: continue
                    add(Phrase(c.getLong(0), c.getString(1), from, translations[c.getLong(0)].orEmpty()))
                }
            }
        }
    }

    override suspend fun add(text: String, from: Language): Unit = withContext(io) { insert(db.writableDatabase, text, from) }

    override suspend fun keepTranslation(id: Long, to: Language, text: String): Unit = withContext(io) {
        val row = ContentValues().apply {
            put("phrase", id)
            put("to_code", to.code)
            put("text", text)
        }
        // Cümle, çevrilirken silinmiş olabilir.
        val known = db.readableDatabase.query("phrases", arrayOf("id"), "id = ?", arrayOf(id.toString()), null, null, null).use { it.count > 0 }
        if (known) db.writableDatabase.insertWithOnConflict("translations", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override suspend fun delete(id: Long): Unit = withContext(io) {
        db.writableDatabase.delete("phrases", "id = ?", arrayOf(id.toString()))
    }

    private companion object {
        val Starters = listOf(
            "Merhaba, sizinle bu uygulamayla konuşabilir miyim?",
            "Biraz daha yavaş konuşur musunuz?",
            "Bu ne kadar?",
            "Hesabı alabilir miyim?",
            "Tuvalet nerede?",
            "Bana yardım eder misiniz?",
        )
    }
}
