package com.docforge.app.smart

import org.junit.Assert.assertTrue
import org.junit.Test

class TfIdfEngineTest {
    @Test
    fun cosineAndDuplicateThreshold() {
        val idf = TfIdfEngine.computeIdf(listOf("the quick brown fox", "the lazy dog"))
        val v1 = TfIdfEngine.vector("quick brown fox", idf)
        val v2 = TfIdfEngine.vector("quick brown fox", idf)
        val sim = TfIdfEngine.cosine(v1, v2)
        assertTrue(sim > 0.99)
    }
}