package com.docforge.app.pdf

import kotlin.math.abs
import kotlin.math.min

/** How the search box reads the typed text. */
enum class SearchMode(val label: String, val hint: String) {
    LITERAL("Text", "Plain words, case does not matter"),
    REGEX("Regex", "Example: \\d{4}-\\d{2}-\\d{2}"),
    BOOLEAN("Boolean", "AND, OR, NOT and \"exact phrase\""),
    FUZZY("Fuzzy", "Finds words 1–2 letters away from the query")
}

/**
 * Regex, boolean and fuzzy search over page text.
 *
 * All three modes work on the same input as the plain search: a `List<String>` of page texts.
 * The viewer passes the text of the open document (PDF text or OCR text), and the Library passes
 * the page snippets from the Room index. No new index is needed, so the modes also work on
 * documents that were never indexed.
 */
object AdvancedSearch {

    /** Returns an error message for an invalid pattern, or null when the query is usable. */
    fun validate(query: String, mode: SearchMode): String? {
        val text = query.trim()
        if (text.length < 2) return "Type at least two letters."
        return when (mode) {
            SearchMode.REGEX -> runCatching { Regex(text) }.exceptionOrNull()?.let { error ->
                "This regex is not valid: ${error.message ?: "syntax error"}"
            }
            SearchMode.BOOLEAN -> if (booleanTokens(text).isEmpty()) "Type at least one word." else null
            SearchMode.FUZZY -> if (text.length < 3) "Fuzzy search needs at least three letters." else null
            SearchMode.LITERAL -> null
        }
    }

    fun search(pages: List<String>, query: String, mode: SearchMode, limit: Int = 150): List<SearchHit> {
        val problem = validate(query, mode)
        if (problem != null) return emptyList()
        return when (mode) {
            SearchMode.LITERAL -> SearchTools.search(pages, query, limit)
            SearchMode.REGEX -> regexHits(pages, query.trim(), limit)
            SearchMode.BOOLEAN -> booleanHits(pages, query.trim(), limit)
            SearchMode.FUZZY -> fuzzyHits(pages, query.trim(), limit)
        }
    }

    // ---------------------------------------------------------------- regex

    private fun regexHits(pages: List<String>, pattern: String, limit: Int): List<SearchHit> {
        val regex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull() ?: return emptyList()
        val out = ArrayList<SearchHit>()
        pages.forEachIndexed { pageIndex, text ->
            if (out.size >= limit || text.isBlank()) return@forEachIndexed
            for (match in regex.findAll(text)) {
                if (out.size >= limit) break
                if (match.range.isEmpty()) continue
                out += SearchHit(pageIndex, match.range.first, snippet(text, match.range.first, match.range.last + 1))
            }
        }
        return out
    }

    // ---------------------------------------------------------------- boolean

    private fun booleanTokens(query: String): List<String> {
        val tokens = ArrayList<String>()
        val current = StringBuilder()
        var quoted = false
        query.forEach { ch ->
            when {
                ch == '"' -> quoted = !quoted
                ch.isWhitespace() && !quoted -> {
                    if (current.isNotEmpty()) {
                        tokens += current.toString()
                        current.setLength(0)
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) tokens += current.toString()
        return tokens
    }

    private fun booleanHits(pages: List<String>, query: String, limit: Int): List<SearchHit> {
        val tokens = booleanTokens(query)
        if (tokens.isEmpty()) return emptyList()
        // Split into OR groups. Every group is a list of positive terms and negative terms.
        val groups = ArrayList<MutableList<String>>()
        groups.add(mutableListOf())
        tokens.forEach { token ->
            if (token.equals("OR", ignoreCase = true) || token == "|") {
                groups.add(mutableListOf())
            } else {
                groups.last().add(token)
            }
        }
        val out = ArrayList<SearchHit>()
        pages.forEachIndexed { pageIndex, text ->
            if (out.size >= limit || text.isBlank()) return@forEachIndexed
            val lower = text.lowercase()
            val matchedGroup = groups.firstOrNull { group ->
                val negatives = group.filter { it.startsWith("-") || it.startsWith("!") }
                    .map { it.drop(1).trim('"').lowercase() }
                    .filter { it.isNotEmpty() }
                val positives = group.filterNot { it.startsWith("-") || it.startsWith("!") }
                    .filterNot { it.equals("AND", ignoreCase = true) || it == "&" }
                    .map { it.trim('"').lowercase() }
                    .filter { it.isNotEmpty() }
                if (positives.isEmpty()) return@firstOrNull false
                val allPositive = positives.all { lower.contains(it) }
                val noneNegative = negatives.none { lower.contains(it) }
                allPositive && noneNegative
            } ?: return@forEachIndexed
            val anchor = matchedGroup.firstOrNull { !it.startsWith("-") && !it.startsWith("!") } ?: matchedGroup.first()
            val needle = anchor.trim('"').lowercase()
            val at = lower.indexOf(needle).coerceAtLeast(0)
            out += SearchHit(pageIndex, at, snippet(text, at, at + needle.length))
        }
        return out
    }

    // ---------------------------------------------------------------- fuzzy

    private fun fuzzyHits(pages: List<String>, query: String, limit: Int): List<SearchHit> {
        val needle = query.lowercase().trim()
        val allowed = if (needle.length <= 4) 1 else 2
        val wordRegex = Regex("[\\p{L}\\p{N}]+")
        val out = ArrayList<SearchHit>()
        pages.forEachIndexed { pageIndex, text ->
            if (out.size >= limit || text.isBlank()) return@forEachIndexed
            val lower = text.lowercase()
            for (match in wordRegex.findAll(lower)) {
                if (out.size >= limit) break
                val word = match.value
                if (abs(word.length - needle.length) > allowed) continue
                if (editDistance(word, needle, allowed) <= allowed) {
                    out += SearchHit(pageIndex, match.range.first, snippet(text, match.range.first, match.range.last + 1))
                }
            }
        }
        return out
    }

    /** Levenshtein distance with early exit when the distance passes [max]. */
    internal fun editDistance(a: String, b: String, max: Int = Int.MAX_VALUE): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var rowMin = current[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = min(min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost)
                if (current[j] < rowMin) rowMin = current[j]
            }
            if (rowMin > max) return rowMin
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    private fun snippet(text: String, start: Int, end: Int): String {
        val from = (start - 40).coerceAtLeast(0)
        val to = (end + 60).coerceAtMost(text.length)
        val body = text.substring(from, to).replace(Regex("\\s+"), " ").trim()
        return (if (from > 0) "…" else "") + body + (if (to < text.length) "…" else "")
    }
}
