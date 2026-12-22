package com.erenkng.canliceviri

import android.app.Application
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.erenkng.canliceviri.data.DataStoreSettings
import com.erenkng.canliceviri.data.SqliteHistoryStore
import com.erenkng.canliceviri.data.SqlitePhraseStore
import com.erenkng.canliceviri.engine.AndroidSpeechEngine
import com.erenkng.canliceviri.engine.AndroidVoice
import com.erenkng.canliceviri.engine.MlKitLanguageSpotter
import com.erenkng.canliceviri.engine.MlKitTranslator
import com.erenkng.canliceviri.ui.ConversationViewModel

class CeviriApp : Application() {
    private val history by lazy { SqliteHistoryStore(this) }
    private val phrases by lazy { SqlitePhraseStore(this) }
    private val settings by lazy { DataStoreSettings(this) }

    val viewModels = viewModelFactory {
        initializer {
            ConversationViewModel(
                MlKitTranslator(), MlKitLanguageSpotter(), AndroidSpeechEngine(this@CeviriApp), AndroidVoice(this@CeviriApp),
                history, phrases, settings,
            )
        }
    }
}
