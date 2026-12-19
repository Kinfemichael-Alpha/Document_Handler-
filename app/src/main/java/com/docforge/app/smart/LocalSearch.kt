package com.docforge.app.smart

import com.docforge.app.data.IndexedDoc
import com.docforge.app.data.SearchIndex

object LocalSearch {
    data class Result(val exact: List<IndexedDoc>, val similar: List<Pair<IndexedDoc, Double>>)

    suspend fun search(context: android.content.Context, query: String): Result {
        val dao = SearchIndex.get(context).dao()
        val exact = if (query.isBlank()) emptyList() else dao.search("%$query%")
        // similar docs via TF-IDF cosine to a pseudo-doc built from query
        val all = dao.all()
        val idf = TfIdfEngine.computeIdf(all.map { it.text })
        val qVec = TfIdfEngine.vector(query, idf)
        val similar = all.map { d ->
            val v = runCatching { TfIdfEngine.loadVector(context, d.uri) }.getOrDefault(emptyMap())
            d to TfIdfEngine.cosine(qVec, v)
        }.filter { it.second >= 0.1 }.sortedByDescending { it.second }.take(10)
        return Result(exact, similar)
    }
}