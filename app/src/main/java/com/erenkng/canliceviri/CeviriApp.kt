package com.erenkng.canliceviri

import android.app.Application
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.erenkng.canliceviri.data.DataStoreSettings
import com.erenkng.canliceviri.data.SqliteHistoryStore
import com.erenkng.canliceviri.data.SqlitePhraseStore
import com.erenkng.canliceviri.data.SqliteSignStore
import com.erenkng.canliceviri.engine.AndroidSpeechEngine
import com.erenkng.canliceviri.engine.AndroidVoice
import com.erenkng.canliceviri.engine.MlKitLanguageSpotter
import com.erenkng.canliceviri.engine.MlKitTranslator
import com.erenkng.canliceviri.engine.sign.AslReader
import com.erenkng.canliceviri.engine.sign.SignEye
import com.erenkng.canliceviri.ui.ConversationViewModel
import com.erenkng.canliceviri.ui.sign.SignViewModel

class CeviriApp : Application() {
    private val history by lazy { SqliteHistoryStore(this) }
    private val phrases by lazy { SqlitePhraseStore(this) }
    private val signs by lazy { SqliteSignStore(this) }
    private val settings by lazy { DataStoreSettings(this) }
    val eye by lazy { SignEye(this) }

    val viewModels = viewModelFactory {
        initializer {
            ConversationViewModel(
                MlKitTranslator(), MlKitLanguageSpotter(), AndroidSpeechEngine(this@CeviriApp), AndroidVoice(this@CeviriApp),
                history, phrases, settings,
            )
        }
        initializer { SignViewModel(eye.frames, AslReader(this@CeviriApp), signs, MlKitTranslator(), settings) }
    }
}
