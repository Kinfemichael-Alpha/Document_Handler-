package com.docforge.app.smart

object AutoTagger {
    data class Result(val tags: List<String>, val category: String)

    fun analyze(text: String): Result {
        val t = text.lowercase()
        val tags = mutableListOf<String>()
        if ("invoice" in t && "total" in t && Regex("[$€£¥]").containsMatchIn(t)) tags.add("invoice")
        if ("receipt" in t && t.length < 2000) tags.add("receipt")
        if ("agreement" in t && "party" in t) tags.add("contract")
        if ("experience" in t && "education" in t && "skills" in t) tags.add("resume")
        if ("passport" in t || "license" in t || "id number" in t) tags.add("id-document")
        if ("dear" in t && "sincerely" in t) tags.add("letter")

        val category = when {
            tags.contains("invoice") || tags.contains("receipt") -> "Financial"
            tags.contains("contract") -> "Legal"
            tags.contains("resume") || tags.contains("letter") -> "Personal"
            t.contains("university") || t.contains("lecture") || t.contains("thesis") -> "Academic"
            t.contains("report") || t.contains("memo") -> "Business"
            else -> "Other"
        }
        return Result(tags, category)
    }
}