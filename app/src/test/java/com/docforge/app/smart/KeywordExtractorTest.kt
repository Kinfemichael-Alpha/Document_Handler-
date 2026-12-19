package com.docforge.app.smart

import org.junit.Assert.assertTrue
import org.junit.Test

class KeywordExtractorTest {
    @Test
    fun topKeywordsNonEmpty() {
        val idf = TfIdfEngine.computeIdf(listOf("machine learning is great", "deep learning is better"))
        val kw = KeywordExtractor.topKeywords("machine learning is great", idf, 3)
        assertTrue(kw.isNotEmpty())
    }
}