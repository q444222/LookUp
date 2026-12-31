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
    private const val DB_VERSION_TAG = "v111_206992"
    private const val MIN_DB_BYTES = 20_000_000L

    @Volatile
    private var dbInstance: SQLiteDatabase? = null

    private val CONTRACTIONS: Map<String, Pair<String, String>> = mapOf(
        "haven't" to ("have" to "Contraction of \"have not\""),
        "hasn't" to ("have" to "Contraction of \"has not\""),
        "hadn't" to ("have" to "Contraction of \"had not\""),
        "don't" to ("do" to "Contraction of \"do not\""),
        "doesn't" to ("do" to "Contraction of \"does not\""),
        "didn't" to ("do" to "Contraction of \"did not\""),
        "can't" to ("can" to "Contraction of \"cannot\""),
        "cannot" to ("can" to "Negative form of \"can\""),
        "won't" to ("will" to "Contraction of \"will not\""),
        "wouldn't" to ("would" to "Contraction of \"would not\""),
        "couldn't" to ("could" to "Contraction of \"could not\""),
        "shouldn't" to ("should" to "Contraction of \"should not\""),
        "mustn't" to ("must" to "Contraction of \"must not\""),
        "needn't" to ("need" to "Contraction of \"need not\""),
        "isn't" to ("be" to "Contraction of \"is not\""),
        "aren't" to ("be" to "Contraction of \"are not\""),
        "wasn't" to ("be" to "Contraction of \"was not\""),
        "weren't" to ("be" to "Contraction of \"were not\""),
        "ain't" to ("be" to "Informal contraction of \"am not / is not / are not\""),
        "i'm" to ("be" to "Contraction of \"I am\""),
        "you're" to ("be" to "Contraction of \"you are\""),
        "we're" to ("be" to "Contraction of \"we are\""),
        "they're" to ("be" to "Contraction of \"they are\""),
        "he's" to ("be" to "Contraction of \"he is\" or \"he has\""),
        "she's" to ("be" to "Contraction of \"she is\" or \"she has\""),
        "it's" to ("it" to "Contraction of \"it is\" or \"it has\""),
        "that's" to ("that" to "Contraction of \"that is\" or \"that has\""),
        "there's" to ("there" to "Contraction of \"there is\" or \"there has\""),
        "what's" to ("what" to "Contraction of \"what is\" or \"what has\""),
        "who's" to ("who" to "Contraction of \"who is\" or \"who has\""),
        "let's" to ("let" to "Contraction of \"let us\""),
        "i've" to ("have" to "Contraction of \"I have\""),
        "you've" to ("have" to "Contraction of \"you have\""),
        "we've" to ("have" to "Contraction of \"we have\""),
        "they've" to ("have" to "Contraction of \"they have\""),
        "i'll" to ("will" to "Contraction of \"I will\""),
        "you'll" to ("will" to "Contraction of \"you will\""),
        "he'll" to ("will" to "Contraction of \"he will\""),
        "she'll" to ("will" to "Contraction of \"she will\""),
        "we'll" to ("will" to "Contraction of \"we will\""),
        "they'll" to ("will" to "Contraction of \"they will\""),
        "i'd" to ("would" to "Contraction of \"I would\" or \"I had\""),
        "you'd" to ("would" to "Contraction of \"you would\" or \"you had\""),
        "he'd" to ("would" to "Contraction of \"he would\" or \"he had\""),
        "she'd" to ("would" to "Contraction of \"she would\" or \"she had\""),
        "we'd" to ("would" to "Contraction of \"we would\" or \"we had\""),
        "they'd" to ("would" to "Contraction of \"they would\" or \"they had\"")
    )

    private fun copyAssetDb(context: Context, outFile: File, verFile: File): Boolean {
        val tmpFile = File(outFile.parentFile, "$DB_NAME.tmp")
        return runCatching {
            if (tmpFile.exists()) tmpFile.delete()
            context.assets.open(DB_NAME).use { input ->
                FileOutputStream(tmpFile).use { output ->
                    input.copyTo(output, bufferSize = 32768)
                }
            }
            if (outFile.exists()) outFile.delete()
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
            verFile.writeText(DB_VERSION_TAG)
            true
        }.onFailure { e ->
            android.util.Log.e("OfflineWordNet", "Failed copying $DB_NAME from assets", e)
            runCatching { tmpFile.delete() }
        }.getOrDefault(false)
    }

    private fun openAndVerify(outFile: File): SQLiteDatabase? {
        return runCatching {
            val db = SQLiteDatabase.openDatabase(
                outFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            )
            db.rawQuery("SELECT 1 FROM entries LIMIT 1", null).use { c ->
                if (!c.moveToFirst()) error("Empty WordNet entries table")
            }
            db
        }.onFailure { e ->
            android.util.Log.e("OfflineWordNet", "Failed opening/verifying $DB_NAME", e)
        }.getOrNull()
    }

    private fun getDb(context: Context): SQLiteDatabase? {
        dbInstance?.let { if (it.isOpen) return it }
        synchronized(this) {
            dbInstance?.let { if (it.isOpen) return it }
            val dir = context.applicationContext.filesDir
            val outFile = File(dir, DB_NAME)
            val verFile = File(dir, "$DB_NAME.ver")
            val currentVer = runCatching { if (verFile.exists()) verFile.readText().trim() else "" }.getOrDefault("")
            if (!outFile.exists() || outFile.length() < MIN_DB_BYTES || currentVer != DB_VERSION_TAG) {
                if (!copyAssetDb(context, outFile, verFile)) return null
            }
            openAndVerify(outFile)?.let {
                dbInstance = it
                return it
            }
            // Corrupt/stale file fallback: delete and re-copy once
            runCatching { outFile.delete() }
            runCatching { verFile.delete() }
            if (!copyAssetDb(context, outFile, verFile)) return null
            return openAndVerify(outFile)?.also { dbInstance = it }
        }
    }

    fun lookup(context: Context, rawWord: String): LookUpResult? {
        val db = getDb(context) ?: return null
        val normalized = rawWord.trim()
            .replace('\u2019', '\'')
            .replace('\u2018', '\'')
            .replace('\u02BC', '\'')
            .replace('\u02BB', '\'')
            .replace('`', '\'')
            .trim { !it.isLetterOrDigit() && it != '-' && it != '\'' }
        if (normalized.isEmpty()) return null

        val lower = normalized.lowercase()
        val contractionInfo = CONTRACTIONS[lower]
        val queryWord = contractionInfo?.first ?: lower

        val candidates = buildCandidates(db, queryWord)
        for (candidate in candidates) {
            val grouped = queryEntries(db, candidate)
            if (grouped.isNotEmpty()) {
                val related = grouped.values.flatten()
                    .flatMap { it.synonyms }
                    .distinct()
                    .take(10)
                val meanings = grouped.map { (pos, defs) -> MeaningGroup(pos, defs) }.toMutableList()
                if (contractionInfo != null) {
                    meanings.add(
                        0,
                        MeaningGroup(
                            "contraction",
                            listOf(DefinitionEntry(definition = contractionInfo.second))
                        )
                    )
                }
                return LookUpResult(
                    word = if (contractionInfo != null) normalized else candidate,
                    detectedLanguage = "en",
                    languageDisplayName = "English",
                    isOffline = true,
                    sourceName = "WordNet 3.0",
                    meanings = meanings,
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
        if (lower.endsWith("'s") && lower.length > 2) list.add(lower.dropLast(2))
        if (lower.endsWith("'") && lower.length > 1) list.add(lower.dropLast(1))
        if (lower.contains('\'')) list.add(lower.replace("'", ""))

        db.rawQuery(
            "SELECT lemma FROM exceptions WHERE inflected = ?",
            arrayOf(lower)
        ).use { c ->
            while (c.moveToNext()) {
                list.add(c.getString(0))
            }
        }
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

    fun suggestWords(context: Context, rawWord: String, limit: Int = 5): List<String> {
        val db = getDb(context) ?: return emptyList()
        val clean = rawWord.trim().lowercase().filter { it.isLetter() }
        if (clean.length < 2 || clean.length > 32) return emptyList()

        val minLen = (clean.length - 2).coerceAtLeast(2)
        val maxLen = clean.length + 2
        val maxDist = if (clean.length <= 4) 2 else 3

        val candidates = linkedMapOf<String, Int>()
        val prefixes = buildList {
            if (clean.length >= 3) add(clean.substring(0, 3))
            add(clean.substring(0, 2))
            if (clean.length >= 3) {
                add("${clean[0]}${clean[2]}")
                add(clean.substring(1, 3))
            }
            if (clean.length <= 4) {
                add(clean.substring(0, 1))
            }
        }.distinct()

        for (prefix in prefixes) {
            db.rawQuery(
                "SELECT DISTINCT word FROM entries WHERE word >= ? AND word < ? AND LENGTH(word) BETWEEN ? AND ? LIMIT 6000",
                arrayOf(prefix, prefix + "\uffff", minLen.toString(), maxLen.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    val w = c.getString(0)
                    if (w == clean || w.contains(' ') || candidates.containsKey(w)) continue
                    val d = levenshtein(clean, w)
                    if (d in 1..maxDist) {
                        candidates[w] = d
                    }
                }
            }
            if (candidates.size >= limit && candidates.values.any { it == 1 }) break
        }

        return candidates.entries
            .sortedWith(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { kotlin.math.abs(it.key.length - clean.length) })
            .map { it.key }
            .take(limit)
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }
}
