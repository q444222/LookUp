package com.samsung.lookup.backend

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.samsung.lookup.data.DefinitionEntry
import com.samsung.lookup.data.LookUpResult
import com.samsung.lookup.data.MeaningGroup
import java.io.File
import java.io.FileOutputStream

object OfflineWordNetDictionary {

    private const val DB_NAME = "wordnet_en.db"

    @Volatile
    private var dbInstance: SQLiteDatabase? = null

    private fun getDb(context: Context): SQLiteDatabase? {
        dbInstance?.let { if (it.isOpen) return it }
        synchronized(this) {
            dbInstance?.let { if (it.isOpen) return it }
            val outFile = File(context.applicationContext.filesDir, DB_NAME)
            if (!outFile.exists() || outFile.length() < 1024L) {
                runCatching {
                    context.assets.open(DB_NAME).use { input ->
                        FileOutputStream(outFile).use { output ->
                            input.copyTo(output, bufferSize = 32768)
                        }
                    }
                }.onFailure {
                    return null
                }
            }
            return runCatching {
                SQLiteDatabase.openDatabase(
                    outFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY
                ).also { dbInstance = it }
            }.getOrNull()
        }
    }

    fun lookup(context: Context, rawWord: String): LookUpResult? {
        val db = getDb(context) ?: return null
        val clean = rawWord.trim().trim { !it.isLetterOrDigit() && it != '-' && it != '\'' }
        if (clean.isEmpty()) return null

        val candidates = buildCandidates(db, clean.lowercase())
        for (candidate in candidates) {
            val grouped = queryEntries(db, candidate)
            if (grouped.isNotEmpty()) {
                val related = grouped.values.flatten()
                    .flatMap { it.synonyms }
                    .distinct()
                    .take(10)
                return LookUpResult(
                    word = candidate,
                    detectedLanguage = "en",
                    languageDisplayName = "English",
                    isOffline = true,
                    sourceName = "WordNet 3.0",
                    meanings = grouped.map { (pos, defs) -> MeaningGroup(pos, defs) },
                    relatedWords = related
                )
            }
        }
        return null
    }

    private fun queryEntries(db: SQLiteDatabase, word: String): Map<String, List<DefinitionEntry>> {
        val map = linkedMapOf<String, MutableList<DefinitionEntry>>()
        db.rawQuery(
            "SELECT pos, def, example, synonyms FROM entries WHERE word = ? LIMIT 24",
            arrayOf(word)
        ).use { c ->
            while (c.moveToNext()) {
                val pos = c.getString(0)
                val def = c.getString(1)
                val ex = c.getString(2)?.takeIf { it.isNotBlank() }
                val syns = c.getString(3)
                    ?.split(",")
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?: emptyList()
                map.getOrPut(pos) { mutableListOf() }.add(
                    DefinitionEntry(definition = def, example = ex, synonyms = syns)
                )
            }
        }
        return map
    }

    private fun buildCandidates(db: SQLiteDatabase, lower: String): List<String> {
        val list = linkedSetOf(lower)
        // Check WordNet exception table first (irregulars like geese->goose, running->run)
        db.rawQuery(
            "SELECT lemma FROM exceptions WHERE inflected = ?",
            arrayOf(lower)
        ).use { c ->
            while (c.moveToNext()) {
                list.add(c.getString(0))
            }
        }
        // Simple English morphological stemming
        if (lower.endsWith("ies") && lower.length > 4) list.add(lower.dropLast(3) + "y")
        if (lower.endsWith("es") && lower.length > 3) list.add(lower.dropLast(2))
        if (lower.endsWith("s") && lower.length > 2) list.add(lower.dropLast(1))
        if (lower.endsWith("ied") && lower.length > 4) list.add(lower.dropLast(3) + "y")
        if (lower.endsWith("ed") && lower.length > 3) {
            list.add(lower.dropLast(2))
            list.add(lower.dropLast(1))
        }
        if (lower.endsWith("ing") && lower.length > 4) {
            val stem = lower.dropLast(3)
            list.add(stem)
            list.add(stem + "e")
            if (stem.length >= 2 && stem[stem.length - 1] == stem[stem.length - 2]) {
                list.add(stem.dropLast(1))
            }
        }
        if (lower.endsWith("ly") && lower.length > 3) list.add(lower.dropLast(2))
        return list.toList()
    }
}
