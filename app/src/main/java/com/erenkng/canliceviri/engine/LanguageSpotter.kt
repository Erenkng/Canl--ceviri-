package com.erenkng.canliceviri.engine

import com.erenkng.canliceviri.Language
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import kotlinx.coroutines.tasks.await

interface LanguageSpotter {
    /** Metnin olabileceği diller ve 0 ile 1 arasında güven. Desteklenmeyen diller listede olmaz. */
    suspend fun spot(text: String): Map<Language, Float>
    fun close()
}

/** Telefonun içinde çalışır, metin dışarı gitmez. */
class MlKitLanguageSpotter : LanguageSpotter {
    private val opened = lazy {
        LanguageIdentification.getClient(LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.1f).build())
    }

    override suspend fun spot(text: String): Map<Language, Float> =
        opened.value.identifyPossibleLanguages(text).await()
            // "ru-Latn" gibi Latin harfli yazımlar eşleşmez; çeviri modeli onları zaten okuyamaz.
            .mapNotNull { guess -> Language.of(guess.languageTag)?.let { it to guess.confidence } }
            .toMap()

    override fun close() {
        if (opened.isInitialized()) opened.value.close()
    }
}

/**
 * Emin olunan dili verir, değilse null. "Taksi" gibi iki dilde de geçerli kısa sözlerde
 * [current] makul bir adaysa onda kalır; dil kullanıcının elinden boşuna kaçmasın.
 */
fun Map<Language, Float>.confident(current: Language): Language? {
    val (best, sure) = maxByOrNull { it.value } ?: return null
    return best.takeIf { it == current || (sure >= 0.6f && (this[current] ?: 0f) < 0.25f) }
}
