package com.erenkng.canliceviri.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.erenkng.canliceviri.engine.sign.SignShape
import com.erenkng.canliceviri.engine.sign.TaughtSign
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kullanıcının öğrettiği işaretler. Görüntü değil, yalnız el ve gövde noktalarının özeti durur. */
interface SignStore {
    /** En son öğretilen başta. */
    suspend fun all(): List<TaughtSign>

    /** Aynı anlam yeniden öğretilirse eski örneklerin yerini yenileri alır. */
    suspend fun teach(sign: TaughtSign)
    suspend fun forget(meaning: String)
}

class SqliteSignStore(
    context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SignStore {
    private val db = object : SQLiteOpenHelper(context, "isaretler.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) =
            db.execSQL("CREATE TABLE samples(id INTEGER PRIMARY KEY AUTOINCREMENT, meaning TEXT NOT NULL, shape BLOB NOT NULL)")

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    override suspend fun all(): List<TaughtSign> = withContext(io) {
        val signs = LinkedHashMap<String, MutableList<SignShape>>()
        db.readableDatabase.query("samples", arrayOf("meaning", "shape"), null, null, null, null, "id DESC").use { c ->
            while (c.moveToNext()) signs.getOrPut(c.getString(0), ::mutableListOf) += shape(c.getBlob(1))
        }
        signs.map { (meaning, samples) -> TaughtSign(meaning, samples) }
    }

    override suspend fun teach(sign: TaughtSign): Unit = withContext(io) {
        val db = db.writableDatabase
        db.beginTransaction()
        try {
            db.delete("samples", "meaning = ?", arrayOf(sign.meaning))
            sign.samples.forEach { sample ->
                val row = ContentValues().apply {
                    put("meaning", sign.meaning)
                    put("shape", bytes(sample))
                }
                db.insertOrThrow("samples", null, row)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun forget(meaning: String): Unit = withContext(io) {
        db.writableDatabase.delete("samples", "meaning = ?", arrayOf(meaning))
    }

    private fun bytes(shape: SignShape): ByteArray =
        ByteBuffer.allocate(shape.values.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { asFloatBuffer().put(shape.values) }.array()

    private fun shape(bytes: ByteArray): SignShape {
        val floats = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return SignShape(FloatArray(floats.remaining()).also(floats::get))
    }
}
