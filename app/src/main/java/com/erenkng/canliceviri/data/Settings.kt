package com.erenkng.canliceviri.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.ui.theme.Material
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeChoice { System, Light, Dark }

data class Settings(
    val mine: Language = Language.Turkish,
    val theirs: Language = Language.English,
    val material: Material = Material.Yosun,
    val theme: ThemeChoice = ThemeChoice.System,
    val autoSpeak: Boolean = true,
    val rotateOther: Boolean = true,
    /** Tanıtım bitti ya da atlandı. */
    val welcomed: Boolean = false,
    /** Hazır gelen Amerikan İşaret Dili kelimeleri tanınsın mı. */
    val signAsl: Boolean = true,
    /** İşaretler ön kamerayla mı okunuyor. */
    val signFront: Boolean = false,
    /** Konuşma paketi önerilmiş diller; öneri bir kez çıkar. */
    val speechOffered: Set<Language> = emptySet(),
)

interface SettingsStore {
    val settings: Flow<Settings>
    suspend fun update(change: (Settings) -> Settings)
}

private val Context.store by preferencesDataStore(
    name = "ayarlar",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class DataStoreSettings(private val context: Context) : SettingsStore {
    private object Keys {
        val mine = stringPreferencesKey("mine")
        val theirs = stringPreferencesKey("theirs")
        val material = stringPreferencesKey("material")
        val theme = stringPreferencesKey("theme")
        val autoSpeak = booleanPreferencesKey("auto_speak")
        val rotateOther = booleanPreferencesKey("rotate_other")
        val welcomed = booleanPreferencesKey("welcomed")
        val signAsl = booleanPreferencesKey("sign_asl")
        val signFront = booleanPreferencesKey("sign_front")
        val speechOffered = stringSetPreferencesKey("speech_offered")
    }

    override val settings: Flow<Settings> = context.store.data.map(::read)

    private fun read(p: Preferences): Settings {
        val base = Settings()
        return Settings(
            mine = Language.of(p[Keys.mine]) ?: base.mine,
            theirs = Language.of(p[Keys.theirs]) ?: base.theirs,
            material = Material.entries.firstOrNull { it.name == p[Keys.material] } ?: base.material,
            theme = ThemeChoice.entries.firstOrNull { it.name == p[Keys.theme] } ?: base.theme,
            autoSpeak = p[Keys.autoSpeak] ?: base.autoSpeak,
            rotateOther = p[Keys.rotateOther] ?: base.rotateOther,
            welcomed = p[Keys.welcomed] ?: base.welcomed,
            signAsl = p[Keys.signAsl] ?: base.signAsl,
            signFront = p[Keys.signFront] ?: base.signFront,
            speechOffered = p[Keys.speechOffered].orEmpty().mapNotNullTo(mutableSetOf(), Language::of),
        )
    }

    override suspend fun update(change: (Settings) -> Settings) {
        // Okuma da yazmayla aynı işlemde: art arda gelen iki değişiklik birbirini ezmez.
        context.store.edit { p ->
            val next = change(read(p))
            p[Keys.mine] = next.mine.code
            p[Keys.theirs] = next.theirs.code
            p[Keys.material] = next.material.name
            p[Keys.theme] = next.theme.name
            p[Keys.autoSpeak] = next.autoSpeak
            p[Keys.rotateOther] = next.rotateOther
            p[Keys.welcomed] = next.welcomed
            p[Keys.signAsl] = next.signAsl
            p[Keys.signFront] = next.signFront
            p[Keys.speechOffered] = next.speechOffered.mapTo(mutableSetOf()) { it.code }
        }
    }
}
