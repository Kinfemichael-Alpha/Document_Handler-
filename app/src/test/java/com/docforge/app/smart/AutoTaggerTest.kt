package com.docforge.app.smart

import org.junit.Assert.assertTrue
import org.junit.Test

class AutoTaggerTest {
    @Test
    fun detectsInvoice() {
        val r = AutoTagger.analyze("Invoice total $100")
        assertTrue(r.tags.contains("invoice"))
        assertTrue(r.category == "Financial")
    }
}