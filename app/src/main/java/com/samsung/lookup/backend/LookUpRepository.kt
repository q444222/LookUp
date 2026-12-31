package com.samsung.lookup.backend

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.samsung.lookup.data.LookUpConfig
import com.samsung.lookup.data.LookUpDatabase
import com.samsung.lookup.data.LookUpResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

class LookUpRepository(private val context: Context) {

    private val db = LookUpDatabase(context)

    suspend fun lookup(rawQuery: String, config: LookUpConfig): LookUpResult = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        val detected = if (config.enableAutoLangDetect) {
            LanguageDetector.detect(query)
        } else {
            LanguageDetector.DetectedLanguage("en", "English")
        }

        val allowOnline = config.onlineLookupEnabled && config.preferredBackend != "offline"
        val isOnline = allowOnline && isNetworkAvailable()
        val cacheKey = "${detected.code}:${query.lowercase()}"
        val cached = if (config.enableOfflineDefinitions) db.getCache(cacheKey) else null

        var baseResult: LookUpResult? = null

        when (config.preferredBackend) {
            "online" -> {
                baseResult = (if (isOnline) OnlineDictionaryClient.fetchDictionary(query, detected.code, detected.displayName) else null)
                    ?: cached
                    ?: if (detected.code == "en" && config.enableOfflineDefinitions) OfflineWordNetDictionary.lookup(context, query) else null
            }
            "offline" -> {
                baseResult = cached
                    ?: if (detected.code == "en" && config.enableOfflineDefinitions) OfflineWordNetDictionary.lookup(context, query) else null
            }
            else -> { // "auto"
                if (isOnline) {
                    baseResult = OnlineDictionaryClient.fetchDictionary(query, detected.code, detected.displayName)
                }
                if (baseResult == null) {
                    baseResult = cached
                }
                if (baseResult == null && detected.code == "en" && config.enableOfflineDefinitions) {
                    baseResult = OfflineWordNetDictionary.lookup(context, query)
                }
            }
        }

        // A cached or online hit without definitions must not block the offline dictionary
        if (baseResult?.hasDictionaryContent != true && detected.code == "en" && config.enableOfflineDefinitions) {
            val offline = OfflineWordNetDictionary.lookup(context, query)
            if (offline != null) baseResult = offline.copy(wikiSummary = baseResult?.wikiSummary)
        }

        // Fetch Wikipedia & Translation concurrently only when online lookup is enabled & connected
        val (wiki, translation) = if (isOnline) {
            coroutineScope {
                val wikiDeferred = async {
                    if (baseResult?.wikiSummary != null) baseResult.wikiSummary
                    else OnlineDictionaryClient.fetchWikipedia(query, detected.code)
                }
                val transDeferred = async {
                    if (config.enableTranslation && detected.code != config.targetLanguage) {
                        OnlineDictionaryClient.fetchTranslation(query, detected.code, config.targetLanguage)
                    } else null
                }
                wikiDeferred.await() to transDeferred.await()
            }
        } else {
            (baseResult?.wikiSummary) to null
        }

        var finalResult = (baseResult ?: LookUpResult(
            word = query,
            detectedLanguage = detected.code,
            languageDisplayName = detected.displayName,
            isOffline = !isOnline,
            sourceName = if (isOnline) "Online" else "Offline"
        )).copy(
            wikiSummary = wiki ?: baseResult?.wikiSummary,
            translation = translation
        )

        if (!finalResult.hasDictionaryContent && detected.code == "en") {
            val suggestions = OfflineWordNetDictionary.suggestWords(context, query)
            if (suggestions.isNotEmpty()) {
                finalResult = finalResult.copy(suggestions = suggestions)
            }
        }

        if (finalResult.hasDictionaryContent || finalResult.wikiSummary != null) {
            if (config.enableOfflineDefinitions && !finalResult.isOffline) {
                db.putCache(cacheKey, finalResult)
            }
            if (config.enableSearchHistory) {
                val summary = finalResult.meanings.firstOrNull()?.definitions?.firstOrNull()?.definition
                    ?: finalResult.wikiSummary?.extract
                    ?: finalResult.translation?.translatedText
                    ?: ""
                db.addHistory(query, summary)
            }
        }

        finalResult
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
