package com.docforge.app.smart

import com.docforge.app.data.DocVector
import com.docforge.app.data.SearchIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ln
import kotlin.math.sqrt

object TfIdfEngine {

    private val STOPWORDS = setOf(
        "the","a","an","and","or","but","if","then","else","when","at","by","for","with","about","against","between","into","through","during","before","after","above","below","to","from","up","down","in","out","on","off","over","under","again","further","once","here","there","where","why","how","all","any","both","each","few","more","most","other","some","such","no","nor","not","only","own","same","so","than","too","very","can","will","just","don","should","now","i","me","my","myself","we","our","ours","ourselves","you","your","yours","yourself","yourselves","he","him","his","himself","she","her","hers","herself","it","its","itself","they","them","their","theirs","themselves","what","which","who","whom","this","that","these","those","am","is","are","was","were","be","been","being","have","has","had","having","do","does","did","doing","would","could","should","might","must","shall"
    )

    fun tokenize(text: String): List<String> =
        text.lowercase().replace(Regex("[^a-z0-9 ]"), " ").split(Regex("\\s+"))
            .filter { it.length >= 3 && it !in STOPWORDS }

    fun termFrequency(tokens: List<String>): Map<String, Double> {
        if (tokens.isEmpty()) return emptyMap()
        val counts = tokens.groupingBy { it }.eachCount()
        val max = counts.values.maxOrNull()?.toDouble() ?: 1.0
        return counts.mapValues { it.value.toDouble() / max }
    }

    fun computeIdf(docs: List<String>): Map<String, Double> {
        val n = docs.size.toDouble().coerceAtLeast(1.0)
        val df = mutableMapOf<String, Int>()
        for (d in docs) {
            tokenize(d).distinct().forEach { df[it] = (df[it] ?: 0) + 1 }
        }
        return df.mapValues { ln((n + 1.0) / (it.value + 1.0)) + 1.0 }
    }

    fun vector(text: String, idf: Map<String, Double>): Map<String, Double> {
        val tf = termFrequency(tokenize(text))
        return tf.mapValues { (it.value) * (idf[it.key] ?: 1.0) }
    }

    fun cosine(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        for ((k, v) in a) b[k]?.let { dot += v * it }
        val na = sqrt(a.values.sumOf { it * it })
        val nb = sqrt(b.values.sumOf { it * it })
        if (na == 0.0 || nb == 0.0) return 0.0
        return dot / (na * nb)
    }

    suspend fun buildVectors(context: android.content.Context, docs: List<com.docforge.app.data.IndexedDoc>) {
        withContext(Dispatchers.IO) {
            val idf = computeIdf(docs.map { it.text })
            val dao = SearchIndex.get(context).vectors()
            for (d in docs) {
                val v = vector(d.text, idf)
                val encoded = v.entries.joinToString(",") { "${it.key}:${it.value}" }
                dao.upsert(DocVector(uri = d.uri, vector = encoded, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    suspend fun loadVector(context: android.content.Context, uri: String): Map<String, Double> {
        return withContext(Dispatchers.IO) {
            val v = SearchIndex.get(context).vectors().get(uri)?.vector ?: ""
            if (v.isBlank()) emptyMap() else v.split(",").mapNotNull {
                val parts = it.split(":")
                if (parts.size == 2) parts[0] to (parts[1].toDoubleOrNull() ?: 0.0) else null
            }.toMap()
        }
    }
}