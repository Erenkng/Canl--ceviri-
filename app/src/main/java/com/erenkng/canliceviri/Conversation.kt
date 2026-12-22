package com.erenkng.canliceviri

enum class Side {
    Mine, Theirs;

    val other get() = if (this == Mine) Theirs else Mine
}

enum class Mode { Face, Listen, Write }

/** Söylenmiş ve çevrilmiş tek bir söz. */
data class Turn(
    val id: Long,
    val at: Long,
    val speaker: Side,
    val from: Language,
    val to: Language,
    val source: String,
    val translated: String,
) {
    /** Sözün, ekranın bu yarısındaki kişinin okuyacağı hâli. */
    fun textFor(side: Side) = if (side == speaker) source else translated
    fun languageFor(side: Side) = if (side == speaker) from else to
}

/** Henüz bitmemiş söz. */
data class Live(val speaker: Side, val source: String = "", val translated: String = "") {
    fun textFor(side: Side) = if (side == speaker) source else translated
}

enum class Pack { Missing, Downloading, Ready }

sealed interface Notice {
    data object MicDenied : Notice
    data object NoRecognizer : Notice
    data object SpeechNetwork : Notice
    data class SpeechLanguage(val language: Language) : Notice
    data object SpeechFailed : Notice
    data object NothingHeard : Notice
    data class NoVoice(val language: Language) : Notice
    data class DownloadFailed(val language: Language) : Notice
    data class PackFirst(val language: Language) : Notice
    data object TranslateFailed : Notice
}

data class Conversation(
    val mine: Language = Language.Turkish,
    val theirs: Language = Language.English,
    val mode: Mode = Mode.Face,
    val turns: List<Turn> = emptyList(),
    val live: Live? = null,
    val listening: Side? = null,
    val packs: Map<Language, Pack> = emptyMap(),
    val draft: String = "",
    val draftTranslation: String = "",
    val notice: Notice? = null,
) {
    fun language(side: Side) = if (side == Side.Mine) mine else theirs
    fun pack(language: Language) = if (language.builtIn) Pack.Ready else packs[language] ?: Pack.Missing
    val missingPack get() = listOf(mine, theirs).firstOrNull { pack(it) != Pack.Ready }
}
