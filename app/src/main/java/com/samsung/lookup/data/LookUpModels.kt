package com.samsung.lookup.data

data class DefinitionEntry(
    val definition: String,
    val example: String? = null,
    val synonyms: List<String> = emptyList(),
    val antonyms: List<String> = emptyList()
)

data class MeaningGroup(
    val partOfSpeech: String,
    val definitions: List<DefinitionEntry>
)

data class WikiSummary(
    val title: String,
    val description: String? = null,
    val extract: String,
    val pageUrl: String? = null
)

data class TranslationResult(
    val translatedText: String,
    val sourceLanguage: String,
    val targetLanguage: String
)

data class LookUpResult(
    val word: String,
    val phonetic: String? = null,
    val audioUrl: String? = null,
    val detectedLanguage: String = "en",
    val languageDisplayName: String = "English",
    val isOffline: Boolean = false,
    val sourceName: String = "",
    val origin: String? = null,
    val meanings: List<MeaningGroup> = emptyList(),
    val relatedWords: List<String> = emptyList(),
    val wikiSummary: WikiSummary? = null,
    val translation: TranslationResult? = null,
    val rawSamsungText: String? = null,
    val suggestions: List<String> = emptyList()
) {
    val hasDictionaryContent: Boolean
        get() = meanings.isNotEmpty() || !rawSamsungText.isNullOrBlank()
}
