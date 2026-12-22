package com.erenkng.canliceviri

enum class Side {
    Mine, Theirs;

    val other get() = if (this == Mine) Theirs else Mine
}

/** Çubuktaki sırayla; uygulama ilkinde açılır. [Sign] bütün ekranı değiştirir, çubukta ayrı bir düğmesi vardır. */
enum class Mode { Write, Face, Listen, Sign }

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

/** Kayıtlı cümle ve o güne kadar yapılmış çevirileri. */
data class Phrase(val id: Long, val text: String, val from: Language, val translations: Map<Language, String> = emptyMap())

/** Çevir bölümünün yönü. [spotted]: dili kullanıcı seçmedi, metinden tanındı. */
data class Direction(val from: Language, val to: Language, val spotted: Boolean = false)

enum class Pack { Missing, Downloading, Ready }

sealed interface Notice {
    data object MicDenied : Notice
    data object CameraDenied : Notice
    data object NoRecognizer : Notice
    data object SpeechNetwork : Notice
    data class SpeechLanguage(val language: Language) : Notice
    data object SpeechFailed : Notice
    data object NothingHeard : Notice
    data class NoVoice(val language: Language) : Notice
    data class DownloadFailed(val language: Language) : Notice
    data class PackFirst(val language: Language) : Notice
    data object TranslateFailed : Notice

    /** Konuşma paketi inerse telefon bu dili internetsiz ve daha hızlı tanır. */
    data class FasterSpeech(val language: Language) : Notice
}

data class Conversation(
    val mine: Language = Language.Turkish,
    val theirs: Language = Language.English,
    val mode: Mode = Mode.entries.first(),
    val turns: List<Turn> = emptyList(),
    val live: Live? = null,
    val listening: Side? = null,
    val packs: Map<Language, Pack> = emptyMap(),
    val draft: String = "",
    val draftTranslation: String = "",
    /** Boşsa Çevir bölümü konuşmanın dillerini kullanır. Ayrı durur ki yapıştırılan bir mesaj konuşmayı bozmasın. */
    val direction: Direction? = null,
    /** İşaret bölümünde konuşarak verilen cevap; bütün ekranda durur. Boşsa daha bir şey duyulmadı, null ise cevap ekranı kapalı. */
    val reply: String? = null,
    val notice: Notice? = null,
) {
    fun language(side: Side) = if (side == Side.Mine) mine else theirs
    fun pack(language: Language) = if (language.builtIn) Pack.Ready else packs[language] ?: Pack.Missing
    val writeFrom get() = direction?.from ?: mine
    val writeTo get() = direction?.to ?: theirs
    val missingPack get() = when (mode) {
        Mode.Write -> listOf(writeFrom, writeTo)
        // Cevap çevrilmez, söylendiği dilde yazılır.
        Mode.Sign -> emptyList()
        else -> listOf(mine, theirs)
    }.firstMissing()

    /** Hazır cümle karşındakinin dilinde gösterilir; zaten o dildeyse seninkinde. */
    fun phraseTarget(from: Language) = if (from == theirs) mine else theirs
    val missingPhrasePack get() = listOf(mine, theirs).firstMissing()

    private fun List<Language>.firstMissing() = firstOrNull { pack(it) != Pack.Ready }
}
