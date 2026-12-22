package com.erenkng.canliceviri.engine

import com.erenkng.canliceviri.Language
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator as MlKitClient
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

interface Translator {
    suspend fun translate(text: String, from: Language, to: Language): String
    suspend fun downloaded(): Set<Language>
    suspend fun download(language: Language)
    suspend fun delete(language: Language)
    fun close()
}

/** Çeviriyi telefonun içinde yapar; internet yalnızca dil paketi inerken gerekir. */
class MlKitTranslator : Translator {
    private val models by lazy { RemoteModelManager.getInstance() }
    private val lock = Mutex()

    // Bir konuşmada iki yön kullanılır; ikisini de açık tutmak ilk sözün gecikmesini önler.
    private val clients = object : LinkedHashMap<Pair<Language, Language>, MlKitClient>(4, 1f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Pair<Language, Language>, MlKitClient>): Boolean {
            val full = size > 2
            if (full) eldest.value.close()
            return full
        }
    }

    override suspend fun translate(text: String, from: Language, to: Language): String {
        if (text.isBlank() || from == to) return text
        return lock.withLock {
            clients.getOrPut(from to to) {
                Translation.getClient(
                    TranslatorOptions.Builder().setSourceLanguage(from.code).setTargetLanguage(to.code).build(),
                )
            }.translate(text).await()
        }
    }

    override suspend fun downloaded(): Set<Language> =
        models.getDownloadedModels(TranslateRemoteModel::class.java).await()
            .mapNotNullTo(mutableSetOf()) { Language.of(it.language) }

    override suspend fun download(language: Language) {
        models.download(model(language), DownloadConditions.Builder().build()).await()
    }

    override suspend fun delete(language: Language) {
        models.deleteDownloadedModel(model(language)).await()
    }

    override fun close() {
        clients.values.forEach(MlKitClient::close)
        clients.clear()
    }

    private fun model(language: Language) = TranslateRemoteModel.Builder(language.code).build()
}
