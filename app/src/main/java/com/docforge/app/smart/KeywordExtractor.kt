package com.docforge.app.smart

object KeywordExtractor {
    fun topKeywords(text: String, idf: Map<String, Double>, n: Int = 10): List<String> {
        val tf = TfIdfEngine.termFrequency(TfIdfEngine.tokenize(text))
        return tf.map { it.key to (it.value * (idf[it.key] ?: 1.0)) }
            .sortedByDescending { it.second }
            .take(n)
            .map { it.first }
    }
}