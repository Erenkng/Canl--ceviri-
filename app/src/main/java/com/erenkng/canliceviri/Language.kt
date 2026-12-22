package com.erenkng.canliceviri

/**
 * @param code ML Kit çeviri kodu
 * @param tag konuşma tanıma ve seslendirme için BCP 47 etiketi
 * @param name Türkçe adı
 * @param talk konuşma düğmesinin o dildeki yazısı; düğmeyi karşıdaki kişi de okuyor
 */
enum class Language(
    val code: String,
    val tag: String,
    val title: String,
    val native: String,
    val talk: String,
) {
    Turkish("tr", "tr-TR", "Türkçe", "Türkçe", "Türkçe konuş"),
    English("en", "en-US", "İngilizce", "English", "Speak English"),
    German("de", "de-DE", "Almanca", "Deutsch", "Deutsch sprechen"),
    French("fr", "fr-FR", "Fransızca", "Français", "Parler français"),
    Spanish("es", "es-ES", "İspanyolca", "Español", "Hablar español"),
    Italian("it", "it-IT", "İtalyanca", "Italiano", "Parla italiano"),
    Arabic("ar", "ar-SA", "Arapça", "العربية", "تحدّث بالعربية"),
    Persian("fa", "fa-IR", "Farsça", "فارسی", "فارسی صحبت کنید"),
    Russian("ru", "ru-RU", "Rusça", "Русский", "Говорить по-русски"),
    Ukrainian("uk", "uk-UA", "Ukraynaca", "Українська", "Говорити українською"),
    Japanese("ja", "ja-JP", "Japonca", "日本語", "日本語で話す"),
    Korean("ko", "ko-KR", "Korece", "한국어", "한국어로 말하기"),
    Chinese("zh", "zh-CN", "Çince", "中文", "说中文"),
    Hindi("hi", "hi-IN", "Hintçe", "हिन्दी", "हिन्दी में बोलें"),
    ;

    /** ML Kit İngilizceyi hazır getirir ve bütün çevirileri onun üzerinden yapar. */
    val builtIn get() = this == English

    companion object {
        fun of(code: String?) = entries.firstOrNull { it.code == code }
    }
}
