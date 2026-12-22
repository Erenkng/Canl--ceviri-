package com.erenkng.canliceviri.engine.sign

import com.erenkng.canliceviri.Language

/** @param chance 0 ile 1 arası */
data class Guess(val word: SignWord, val chance: Float)

/**
 * Bir işaretin karşılığı. Hazır işaretlerin iki dilde yazılı karşılığı vardır,
 * kullanıcının öğrettiği işaretin ise yalnız onun yazdığı anlamı.
 */
data class SignWord(val key: String, val turkish: String, val english: String? = null) {
    /** Düğmelerde görünen adı. Öğretilen işaretin anlamı zaten kullanıcının dilindedir. */
    fun title(language: Language) = if (language == Language.Turkish || english == null) turkish else english
}

/** Kesilmiş tek bir işareti okur. */
interface SignReader {
    /** Hazır bildiği işaret sayısı; okuyucunun modeli yoksa sıfır. */
    val size: Int get() = 0

    /** Modeli önceden açar, ilk işaret beklemesin. */
    suspend fun warm() = Unit

    /** En olası anlamdan başlayarak tahminler; hiçbir şeye benzemiyorsa boş. */
    suspend fun read(sign: List<SignFrame>): List<Guess>
    fun close() = Unit
}

/** Hazır işaret modeli yokken. */
object NoSigns : SignReader {
    override suspend fun read(sign: List<SignFrame>) = emptyList<Guess>()
}
