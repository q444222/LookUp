package com.samsung.lookup.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

data class SavedWordItem(
    val word: String,
    val summary: String,
    val timestamp: Long
)

class LookUpDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "lookup_data.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cache (
                word_key TEXT PRIMARY KEY,
                payload TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS history (
                word TEXT PRIMARY KEY,
                summary TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS favorites (
                word TEXT PRIMARY KEY,
                summary TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    fun putCache(wordKey: String, result: LookUpResult) {
        val json = serializeResult(result)
        val cv = ContentValues().apply {
            put("word_key", wordKey.lowercase())
            put("payload", json.toString())
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("cache", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getCache(wordKey: String, maxAgeMs: Long = 14L * 24 * 3600 * 1000): LookUpResult? {
        readableDatabase.rawQuery(
            "SELECT payload, updated_at FROM cache WHERE word_key = ?",
            arrayOf(wordKey.lowercase())
        ).use { c ->
            if (!c.moveToFirst()) return null
            val updatedAt = c.getLong(1)
            if (System.currentTimeMillis() - updatedAt > maxAgeMs) return null
            return deserializeResult(JSONObject(c.getString(0)))
        }
    }

    fun addHistory(word: String, summary: String) {
        val cv = ContentValues().apply {
            put("word", word.trim())
            put("summary", summary.take(180))
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getHistory(limit: Int = 100): List<SavedWordItem> {
        val list = mutableListOf<SavedWordItem>()
        readableDatabase.rawQuery(
            "SELECT word, summary, updated_at FROM history ORDER BY updated_at DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(SavedWordItem(c.getString(0), c.getString(1), c.getLong(2)))
            }
        }
        return list
    }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
    }

    fun isFavorite(word: String): Boolean {
        readableDatabase.rawQuery(
            "SELECT 1 FROM favorites WHERE LOWER(word) = LOWER(?)",
            arrayOf(word.trim())
        ).use { c -> return c.moveToFirst() }
    }

    fun toggleFavorite(word: String, summary: String): Boolean {
        return if (isFavorite(word)) {
            writableDatabase.delete("favorites", "LOWER(word) = LOWER(?)", arrayOf(word.trim()))
            false
        } else {
            val cv = ContentValues().apply {
                put("word", word.trim())
                put("summary", summary.take(180))
                put("created_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("favorites", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            true
        }
    }

    fun getFavorites(): List<SavedWordItem> {
        val list = mutableListOf<SavedWordItem>()
        readableDatabase.rawQuery(
            "SELECT word, summary, created_at FROM favorites ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(SavedWordItem(c.getString(0), c.getString(1), c.getLong(2)))
            }
        }
        return list
    }

    fun clearCache() {
        writableDatabase.delete("cache", null, null)
    }

    private fun serializeResult(r: LookUpResult): JSONObject = JSONObject().apply {
        put("word", r.word)
        put("phonetic", r.phonetic)
        put("audioUrl", r.audioUrl)
        put("detectedLanguage", r.detectedLanguage)
        put("languageDisplayName", r.languageDisplayName)
        put("isOffline", true)
        put("sourceName", "${r.sourceName} (Cached)")
        put("origin", r.origin)
        put("rawSamsungText", r.rawSamsungText)
        put("relatedWords", JSONArray(r.relatedWords))
        put("meanings", JSONArray().apply {
            r.meanings.forEach { mg ->
                put(JSONObject().apply {
                    put("pos", mg.partOfSpeech)
                    put("defs", JSONArray().apply {
                        mg.definitions.forEach { d ->
                            put(JSONObject().apply {
                                put("d", d.definition)
                                put("ex", d.example)
                                put("syn", JSONArray(d.synonyms))
                                put("ant", JSONArray(d.antonyms))
                            })
                        }
                    })
                })
            }
        })
        r.wikiSummary?.let { w ->
            put("wiki", JSONObject().apply {
                put("title", w.title)
                put("desc", w.description)
                put("extract", w.extract)
                put("url", w.pageUrl)
            })
        }
    }

    private fun deserializeResult(o: JSONObject): LookUpResult {
        val meanings = mutableListOf<MeaningGroup>()
        val mArr = o.optJSONArray("meanings") ?: JSONArray()
        for (i in 0 until mArr.length()) {
            val mo = mArr.getJSONObject(i)
            val defs = mutableListOf<DefinitionEntry>()
            val dArr = mo.optJSONArray("defs") ?: JSONArray()
            for (j in 0 until dArr.length()) {
                val dobj = dArr.getJSONObject(j)
                defs.add(
                    DefinitionEntry(
                        definition = dobj.optString("d"),
                        example = dobj.optString("ex").takeIf { it.isNotBlank() && it != "null" },
                        synonyms = jsonArrayToList(dobj.optJSONArray("syn")),
                        antonyms = jsonArrayToList(dobj.optJSONArray("ant"))
                    )
                )
            }
            meanings.add(MeaningGroup(mo.optString("pos"), defs))
        }
        val wikiObj = o.optJSONObject("wiki")
        val wiki = wikiObj?.let {
            WikiSummary(
                title = it.optString("title"),
                description = it.optString("desc").takeIf { s -> s.isNotBlank() && s != "null" },
                extract = it.optString("extract"),
                pageUrl = it.optString("url").takeIf { s -> s.isNotBlank() && s != "null" }
            )
        }
        return LookUpResult(
            word = o.optString("word"),
            phonetic = o.optString("phonetic").takeIf { it.isNotBlank() && it != "null" },
            audioUrl = o.optString("audioUrl").takeIf { it.isNotBlank() && it != "null" },
            detectedLanguage = o.optString("detectedLanguage", "en"),
            languageDisplayName = o.optString("languageDisplayName", "English"),
            isOffline = true,
            sourceName = o.optString("sourceName", "Offline Cache"),
            origin = o.optString("origin").takeIf { it.isNotBlank() && it != "null" },
            meanings = meanings,
            relatedWords = jsonArrayToList(o.optJSONArray("relatedWords")),
            wikiSummary = wiki,
            rawSamsungText = o.optString("rawSamsungText").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
    }
}
