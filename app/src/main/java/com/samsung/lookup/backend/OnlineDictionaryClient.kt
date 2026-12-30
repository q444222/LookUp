package com.samsung.lookup.backend

import com.samsung.lookup.data.DefinitionEntry
import com.samsung.lookup.data.LookUpResult
import com.samsung.lookup.data.MeaningGroup
import com.samsung.lookup.data.TranslationResult
import com.samsung.lookup.data.WikiSummary
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object OnlineDictionaryClient {

    fun fetchDictionary(word: String, langCode: String, langName: String): LookUpResult? {
        val encoded = URLEncoder.encode(word.trim(), "UTF-8")
        val supportedLang = if (langCode in setOf("en", "es", "fr", "de", "it", "pt", "ru", "ja", "ko", "ar", "hi", "tr")) langCode else "en"
        val url = "https://api.dictionaryapi.dev/api/v2/entries/$supportedLang/$encoded"
        val body = httpGet(url) ?: return null

        return try {
            val arr = JSONArray(body)
            if (arr.length() == 0) return null
            val entry = arr.getJSONObject(0)

            val headword = entry.optString("word", word)
            var phonetic = entry.optString("phonetic").takeIf { it.isNotBlank() && it != "null" }
            var audioUrl: String? = null

            val phoneticsArr = entry.optJSONArray("phonetics") ?: JSONArray()
            for (i in 0 until phoneticsArr.length()) {
                val p = phoneticsArr.getJSONObject(i)
                if (phonetic == null) {
                    phonetic = p.optString("text").takeIf { it.isNotBlank() && it != "null" }
                }
                val audio = p.optString("audio").takeIf { it.isNotBlank() && it != "null" }
                if (audio != null && audioUrl == null) {
                    audioUrl = if (audio.startsWith("//")) "https:$audio" else audio
                }
            }

            val origin = entry.optString("origin").takeIf { it.isNotBlank() && it != "null" }
            val meaningsList = mutableListOf<MeaningGroup>()
            val related = linkedSetOf<String>()

            val mArr = entry.optJSONArray("meanings") ?: JSONArray()
            for (i in 0 until mArr.length()) {
                val mObj = mArr.getJSONObject(i)
                val pos = mObj.optString("partOfSpeech", "Definition")
                val groupSyns = jsonArrayToList(mObj.optJSONArray("synonyms"))
                val groupAnts = jsonArrayToList(mObj.optJSONArray("antonyms"))
                related.addAll(groupSyns)

                val defs = mutableListOf<DefinitionEntry>()
                val dArr = mObj.optJSONArray("definitions") ?: JSONArray()
                for (j in 0 until dArr.length()) {
                    val dObj = dArr.getJSONObject(j)
                    val dSyns = (jsonArrayToList(dObj.optJSONArray("synonyms")) + groupSyns).distinct().take(8)
                    val dAnts = (jsonArrayToList(dObj.optJSONArray("antonyms")) + groupAnts).distinct().take(8)
                    related.addAll(dSyns)
                    defs.add(
                        DefinitionEntry(
                            definition = dObj.optString("definition"),
                            example = dObj.optString("example").takeIf { it.isNotBlank() && it != "null" },
                            synonyms = dSyns,
                            antonyms = dAnts
                        )
                    )
                }
                if (defs.isNotEmpty()) {
                    meaningsList.add(MeaningGroup(pos, defs))
                }
            }

            LookUpResult(
                word = headword,
                phonetic = phonetic,
                audioUrl = audioUrl,
                detectedLanguage = supportedLang,
                languageDisplayName = langName,
                isOffline = false,
                sourceName = "Dictionary",
                origin = origin,
                meanings = meaningsList,
                relatedWords = related.take(10)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun fetchWikipedia(query: String, langCode: String): WikiSummary? {
        val clean = query.trim().replace(" ", "_")
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val wikiLang = if (langCode.length == 2) langCode else "en"
        val url = "https://$wikiLang.wikipedia.org/api/rest_v1/page/summary/$encoded"
        val body = httpGet(url) ?: return null

        return try {
            val obj = JSONObject(body)
            val type = obj.optString("type")
            if (type == "https://mediawiki.org/wiki/HyperSwitch/errors/not_found") return null
            val extract = obj.optString("extract")
            if (extract.isBlank()) return null
            val title = obj.optString("title", query)
            val desc = obj.optString("description").takeIf { it.isNotBlank() && it != "null" }
            val pageUrl = obj.optJSONObject("content_urls")
                ?.optJSONObject("desktop")
                ?.optString("page")
                ?.takeIf { it.isNotBlank() }

            WikiSummary(title = title, description = desc, extract = extract, pageUrl = pageUrl)
        } catch (_: Throwable) {
            null
        }
    }

    fun fetchTranslation(text: String, sourceLang: String, targetLang: String): TranslationResult? {
        if (sourceLang == targetLang) return null
        val encoded = URLEncoder.encode(text.trim().take(400), "UTF-8")
        val url = "https://api.mymemory.translated.net/get?q=$encoded&langpair=$sourceLang|$targetLang"
        val body = httpGet(url) ?: return null

        return try {
            val obj = JSONObject(body)
            val translated = obj.optJSONObject("responseData")?.optString("translatedText")
            if (translated.isNullOrBlank() || translated.equals(text.trim(), ignoreCase = true)) {
                null
            } else {
                TranslationResult(translated, sourceLang, targetLang)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "LookUpOneUI/1.0 (Android)")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() && it != "null" }
    }
}
