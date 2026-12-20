package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationStyle
import com.docforge.app.annotations.AnnotationTransforms
import com.docforge.app.annotations.AnnotationType
import com.docforge.app.annotations.Bounds
import com.docforge.app.annotations.PageText
import com.docforge.app.annotations.PdfTextLayout
import com.docforge.app.annotations.Quad
import org.json.JSONArray
import org.json.JSONObject

/** One sensitive-data pattern: id, readable name, regex and a sample value. */
data class RedactionPattern(
    val id: String,
    val name: String,
    val regex: String,
    val example: String,
    val custom: Boolean = false
) {
    fun compiled(): Regex? = runCatching { Regex(regex, RegexOption.IGNORE_CASE) }.getOrNull()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("regex", regex)
        .put("example", example)

    companion object {
        fun fromJson(o: JSONObject): RedactionPattern = RedactionPattern(
            id = o.optString("id"),
            name = o.optString("name"),
            regex = o.optString("regex"),
            example = o.optString("example", ""),
            custom = true
        )
    }
}

/** One detected value in a document. */
data class SensitiveFinding(
    val patternId: String,
    val patternName: String,
    val pageIndex: Int,
    val text: String,
    val bounds: Bounds,
    val quads: List<Quad> = emptyList()
) {
    val preview: String get() = if (text.length <= 40) text else text.take(40) + "…"
}

/**
 * Smart redaction: run a set of regex patterns over the text layer, turn every hit into a
 * redaction box, and hand the boxes to the existing [RedactionTools] pipeline.
 *
 * Positions come from [PdfTextLayout], which reports word rectangles in normalized display
 * coordinates. The page text is rebuilt from those boxes with single spaces, so a character
 * offset in the rebuilt string maps back to the boxes it covers. That gives a tight box around
 * the matched value instead of a guessed line.
 */
object SmartRedaction {

    /** Reads the bundled pattern library from assets. */
    fun bundledPatterns(context: Context): List<RedactionPattern> = runCatching {
        val raw = context.assets.open("redaction_patterns.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val root = JSONObject(raw)
        val array = root.optJSONArray("patterns") ?: JSONArray()
        (0 until array.length()).mapNotNull { index ->
            val o = array.optJSONObject(index) ?: return@mapNotNull null
            RedactionPattern(
                id = o.optString("id"),
                name = o.optString("name"),
                regex = o.optString("regex"),
                example = o.optString("example", "")
            )
        }
    }.getOrDefault(emptyList())

    /** Finds every match of every enabled pattern, page by page. */
    fun detect(
        context: Context,
        uri: Uri,
        patterns: List<RedactionPattern>,
        enabledIds: Set<String>,
        limitPerPattern: Int = 400
    ): List<SensitiveFinding> {
        val active = patterns.filter { it.id in enabledIds }.mapNotNull { pattern ->
            pattern.compiled()?.let { pattern to it }
        }
        if (active.isEmpty()) return emptyList()
        val pages: List<PageText> = PdfTextLayout.extract(context, uri)
        val out = ArrayList<SensitiveFinding>()
        pages.forEach { page ->
            if (page.boxes.isEmpty()) return@forEach
            val builder = StringBuilder()
            data class Span(val start: Int, val end: Int, val quad: Quad)
            val spans = ArrayList<Span>()
            page.boxes.forEach { box ->
                if (builder.isNotEmpty()) builder.append(' ')
                val start = builder.length
                builder.append(box.text)
                spans += Span(start, builder.length, box.quad)
            }
            val text = builder.toString()
            active.forEach { (pattern, regex) ->
                var count = 0
                regex.findAll(text).forEach { match ->
                    if (count >= limitPerPattern || match.value.isBlank()) return@forEach
                    val start = match.range.first
                    val end = match.range.last + 1
                    val covered = spans.filter { it.start < end && it.end > start }
                    if (covered.isEmpty()) return@forEach
                    val quads = covered.map { it.quad }
                    out += SensitiveFinding(
                        patternId = pattern.id,
                        patternName = pattern.name,
                        pageIndex = page.pageIndex,
                        text = match.value,
                        bounds = AnnotationTransforms.boundsOfQuads(quads),
                        quads = quads
                    )
                    count++
                }
            }
        }
        return out.sortedWith(compareBy({ it.pageIndex }, { it.bounds.y }, { it.bounds.x }))
    }

    /** Summary line: "3 credit card, 2 SSN". */
    fun summary(findings: List<SensitiveFinding>): String {
        if (findings.isEmpty()) return "No sensitive data found."
        return findings.groupingBy { it.patternName }.eachCount()
            .entries.joinToString(", ") { "${it.value} ${it.key}" }
    }

    /** Turns findings into redaction annotations for [RedactionTools.apply]. */
    fun toRedactions(findings: List<SensitiveFinding>): List<Annotation> = findings.map { finding ->
        Annotation(
            type = AnnotationType.REDACTION,
            pageIndex = finding.pageIndex,
            bounds = finding.bounds,
            style = AnnotationStyle(color = "#000000"),
            content = finding.patternName
        ).withQuads(finding.quads)
    }

    /** Runs the existing redaction pipeline over the findings. */
    fun redact(
        context: Context,
        source: Uri,
        findings: List<SensitiveFinding>,
        output: Uri
    ): RedactionTools.Result = RedactionTools.apply(context, source, toRedactions(findings), output)

    /** Pattern ids that should be recorded on the document as a tag. */
    fun tagValue(findings: List<SensitiveFinding>): String =
        findings.map { it.patternId }.distinct().sorted().joinToString(",")
}
