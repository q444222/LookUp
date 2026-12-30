package com.samsung.lookup.backend

object LanguageDetector {

    data class DetectedLanguage(val code: String, val displayName: String)

    fun detect(text: String): DetectedLanguage {
        val sample = text.trim()
        if (sample.isEmpty()) return DetectedLanguage("en", "English")

        var hangul = 0
        var cjk = 0
        var hiraganaKatakana = 0
        var arabic = 0
        var cyrillic = 0
        var devanagari = 0
        var greek = 0
        var thai = 0
        var hebrew = 0

        for (ch in sample) {
            val code = ch.code
            when {
                code in 0xAC00..0xD7AF || code in 0x1100..0x11FF -> hangul++
                code in 0x3040..0x30FF -> hiraganaKatakana++
                code in 0x4E00..0x9FFF -> cjk++
                code in 0x0600..0x06FF -> arabic++
                code in 0x0400..0x04FF -> cyrillic++
                code in 0x0900..0x097F -> devanagari++
                code in 0x0370..0x03FF -> greek++
                code in 0x0E00..0x0E7F -> thai++
                code in 0x0590..0x05FF -> hebrew++
            }
        }

        return when {
            hangul > 0 -> DetectedLanguage("ko", "Korean")
            hiraganaKatakana > 0 -> DetectedLanguage("ja", "Japanese")
            cjk > 0 -> DetectedLanguage("zh", "Chinese")
            arabic > 0 -> DetectedLanguage("ar", "Arabic")
            cyrillic > 0 -> DetectedLanguage("ru", "Russian")
            devanagari > 0 -> DetectedLanguage("hi", "Hindi")
            greek > 0 -> DetectedLanguage("el", "Greek")
            thai > 0 -> DetectedLanguage("th", "Thai")
            hebrew > 0 -> DetectedLanguage("he", "Hebrew")
            else -> detectLatinLanguage(sample)
        }
    }

    private fun detectLatinLanguage(text: String): DetectedLanguage {
        val lower = text.lowercase()
        return when {
            lower.any { it in "ñ¿¡" } -> DetectedLanguage("es", "Spanish")
            lower.any { it in "ßäöü" } -> DetectedLanguage("de", "German")
            lower.any { it in "çœàèùêîôû" } -> DetectedLanguage("fr", "French")
            lower.any { it in "ãõ" } -> DetectedLanguage("pt", "Portuguese")
            else -> DetectedLanguage("en", "English")
        }
    }
}
