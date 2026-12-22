package com.erenkng.canliceviri

/**
 * @param code ML Kit çeviri kodu
 * @param tag konuşma tanıma ve seslendirme için BCP 47 etiketi
 * @param name Türkçe adı
 * @param talk konuşma düğmesinin o dildeki yazısı; düğmeyi karşıdaki kişi de okuyor
 * @param hello tanıtımdaki selam
 */
enum class Language(
    val code: String,
    val tag: String,
    val title: String,
    val native: String,
    val talk: String,
    val hello: String,
) {
    Turkish("tr", "tr-TR", "Türkçe", "Türkçe", "Türkçe konuş", "Merhaba"),
    English("en", "en-US", "İngilizce", "English", "Speak English", "Hello"),
    German("de", "de-DE", "Almanca", "Deutsch", "Deutsch sprechen", "Hallo"),
    French("fr", "fr-FR", "Fransızca", "Français", "Parler français", "Bonjour"),
    Spanish("es", "es-ES", "İspanyolca", "Español", "Hablar español", "Hola"),
    Italian("it", "it-IT", "İtalyanca", "Italiano", "Parla italiano", "Ciao"),
    Arabic("ar", "ar-SA", "Arapça", "العربية", "تحدّث بالعربية", "مرحبًا"),
    Persian("fa", "fa-IR", "Farsça", "فارسی", "فارسی صحبت کنید", "سلام"),
    Russian("ru", "ru-RU", "Rusça", "Русский", "Говорить по-русски", "Привет"),
    Ukrainian("uk", "uk-UA", "Ukraynaca", "Українська", "Говорити українською", "Вітаю"),
    Japanese("ja", "ja-JP", "Japonca", "日本語", "日本語で話す", "こんにちは"),
    Korean("ko", "ko-KR", "Korece", "한국어", "한국어로 말하기", "안녕하세요"),
    Chinese("zh", "zh-CN", "Çince", "中文", "说中文", "你好"),
    Hindi("hi", "hi-IN", "Hintçe", "हिन्दी", "हिन्दी में बोलें", "नमस्ते"),
    ;

    /** ML Kit İngilizceyi hazır getirir ve bütün çevirileri onun üzerinden yapar. */
    val builtIn get() = this == English

    companion object {
        fun of(code: String?) = entries.firstOrNull { it.code == code }
    }
}
