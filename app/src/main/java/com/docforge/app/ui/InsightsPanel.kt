package com.docforge.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.docforge.app.smart.AutoTagger
import com.docforge.app.smart.KeywordExtractor
import com.docforge.app.smart.TfIdfEngine

@Composable
fun InsightsPanel(text: String) {
    val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
    val sentences = text.split(Regex("[.!?]+")).filter { it.isNotBlank() }
    val wordCount = words.size
    val readingMinutes = (wordCount / 200.0).coerceAtLeast(0.1)
    // Flesch-Kincaid grade level
    val syllables = words.sumOf { countSyllables(it) }
    val fk = if (sentences.isNotEmpty() && words.isNotEmpty()) {
        0.39 * (wordCount.toDouble() / sentences.size) + 11.8 * (syllables.toDouble() / wordCount) - 15.59
    } else 0.0
    val emails = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}").findAll(text).map { it.value }.distinct().toList()
    val phones = Regex("\\+?\\d[\\d\\s-]{7,}\\d").findAll(text).map { it.value }.distinct().take(5).toList()
    val urls = Regex("https?://[^\\s]+").findAll(text).map { it.value }.distinct().take(5).toList()
    val amounts = Regex("\\$\\s?\\d[\\d,.]*").findAll(text).map { it.value }.distinct().take(5).toList()

    Column {
        Text("Word count: $wordCount", style = MaterialTheme.typography.bodyMedium)
        Text("Reading time: ${"%.1f".format(readingMinutes)} min", style = MaterialTheme.typography.bodyMedium)
        Text("Reading difficulty (Flesch-Kincaid grade): ${"%.1f".format(fk)}", style = MaterialTheme.typography.bodyMedium)
        Text("Language: ${detectLanguage(text)}", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        val result = AutoTagger.analyze(text)
        Text("Category: ${result.category}", style = MaterialTheme.typography.bodyMedium)
        val tagsStr = result.tags.joinToString(", ")
        if (result.tags.isNotEmpty()) Text("Auto tags: $tagsStr", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        val emailsStr = emails.joinToString(", ")
        val phonesStr = phones.joinToString(", ")
        val urlsStr = urls.joinToString(", ")
        val amountsStr = amounts.joinToString(", ")
        if (emails.isNotEmpty()) Text("Emails: $emailsStr", style = MaterialTheme.typography.bodySmall)
        if (phones.isNotEmpty()) Text("Phones: $phonesStr", style = MaterialTheme.typography.bodySmall)
        if (urls.isNotEmpty()) Text("URLs: $urlsStr", style = MaterialTheme.typography.bodySmall)
        if (amounts.isNotEmpty()) Text("Amounts: $amountsStr", style = MaterialTheme.typography.bodySmall)
    }
}

private fun countSyllables(word: String): Int {
    val w = word.lowercase().trim { !it.isLetter() }
    if (w.length <= 3) return 1
    var count = 0
    var prevVowel = false
    for (c in w) {
        val vowel = c in "aeiouy"
        if (vowel && !prevVowel) count++
        prevVowel = vowel
    }
    if (w.endsWith("e") && count > 1) count--
    return count.coerceAtLeast(1)
}

private fun detectLanguage(text: String): String {
    val lower = text.lowercase()
    val common = listOf("the","and","of","to","in","a","is","that","for","it")
    val hits = common.count { lower.contains(Regex("\\b$it\\b")) }
    return if (hits >= 3) "English" else "Unknown"
}