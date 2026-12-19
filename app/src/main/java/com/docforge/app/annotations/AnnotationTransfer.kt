package com.docforge.app.annotations

/**
 * Annotation interchange: JSON/XML export, import with id-conflict handling, set merging and a
 * highlight-only text/CSV export.
 *
 * The JSON format is the existing sidecar envelope ([AnnotationCodec]), so a file exported here
 * opens in the viewer and a file the viewer exported imports here. XML carries the same fields
 * for tools that prefer it; [decodeXml] reads it back.
 */
object AnnotationTransfer {

    /** Plain JSON, exactly the sidecar format. */
    fun toJson(documentUri: String, annotations: List<Annotation>): String =
        AnnotationCodec.encode(documentUri, annotations)

    fun toXml(documentUri: String, annotations: List<Annotation>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<annotations schemaVersion=\"${AnnotationCodec.SCHEMA_VERSION}\" document=\"")
        append(escape(documentUri))
        append("\">\n")
        annotations.forEach { a ->
            append("  <annotation id=\"").append(escape(a.id))
            append("\" type=\"").append(a.type.key)
            append("\" page=\"").append(a.pageIndex + 1)
            append("\" x=\"").append(a.bounds.x)
            append("\" y=\"").append(a.bounds.y)
            append("\" w=\"").append(a.bounds.w)
            append("\" h=\"").append(a.bounds.h)
            append("\" color=\"").append(a.style.color)
            append("\" opacity=\"").append(a.style.opacity)
            append("\">")
            append("<content>").append(escape(a.content)).append("</content>")
            append("</annotation>\n")
        }
        append("</annotations>\n")
    }

    /** Reads an XML file written by [toXml]. Returns null when the file is not ours. */
    fun decodeXml(raw: String): AnnotationDocument? {
        val version = Regex("schemaVersion=\"(\\d+)\"").find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return null
        if (version > AnnotationCodec.SCHEMA_VERSION) return null
        val document = Regex("document=\"([^\"]*)\"").find(raw)?.groupValues?.getOrNull(1).orEmpty()
        val pattern = Regex("<annotation\\s([^>]*)/?>(?:\\s*<content>(.*?)</content>)?", RegexOption.DOT_MATCHES_ALL)
        val annotations = pattern.findAll(raw).mapNotNull { match ->
            val attrs = match.groupValues[1]
            val content = unescape(match.groupValues.getOrNull(2).orEmpty())
            fun attr(name: String): String =
                Regex("$name=\"([^\"]*)\"").find(attrs)?.groupValues?.getOrNull(1).orEmpty()
            val type = AnnotationType.fromKey(attr("type")) ?: return@mapNotNull null
            Annotation(
                id = attr("id").ifBlank { java.util.UUID.randomUUID().toString() },
                type = type,
                pageIndex = (attr("page").toIntOrNull() ?: 1) - 1,
                bounds = Bounds(
                    attr("x").toFloatOrNull() ?: 0f,
                    attr("y").toFloatOrNull() ?: 0f,
                    attr("w").toFloatOrNull() ?: 0f,
                    attr("h").toFloatOrNull() ?: 0f
                ),
                style = AnnotationStyle(
                    color = attr("color").ifBlank { "#FFFF00" },
                    opacity = attr("opacity").toFloatOrNull() ?: 1f
                ),
                content = content
            )
        }.toList()
        if (annotations.isEmpty() && !raw.contains("<annotation")) return null
        return AnnotationDocument(document, annotations)
    }

    /** Reads either format, detected from the first non-space character. */
    fun decodeAny(raw: String): AnnotationDocument? {
        val trimmed = raw.trimStart()
        return if (trimmed.startsWith("<")) decodeXml(raw) else AnnotationCodec.decode(raw)
    }

    /**
     * Merges two annotation sets. Ids that already exist get a new id, so nothing is lost and the
     * sidecar stays keyed by unique ids.
     */
    fun merge(primary: List<Annotation>, incoming: List<Annotation>): List<Annotation> {
        val used = primary.map { it.id }.toMutableSet()
        val additions = incoming.map { annotation ->
            if (used.add(annotation.id)) annotation else annotation.duplicate()
        }
        return primary + additions
    }

    fun encodeMerged(documentUri: String, annotations: List<Annotation>): String =
        AnnotationCodec.encode(documentUri, annotations)

    /**
     * Highlights as text or CSV. The highlighted text is looked up from the page text boxes; when
     * the page has no text layer the quad area is described instead.
     */
    fun highlightsText(annotations: List<Annotation>, pages: List<PageText>, csv: Boolean): String {
        val highlights = annotations.filter { it.type == AnnotationType.HIGHLIGHT }
        if (csv) {
            val out = StringBuilder("page,text,color\n")
            highlights.sortedWith(compareBy({ it.pageIndex }, { it.bounds.y })).forEach { a ->
                out.append(a.pageIndex + 1).append(',')
                out.append('"').append(csvEscape(textOf(a, pages))).append('"').append(',')
                out.append(a.style.color).append('\n')
            }
            return out.toString()
        }
        val out = StringBuilder()
        var page = -1
        highlights.sortedWith(compareBy({ it.pageIndex }, { it.bounds.y })).forEach { a ->
            if (a.pageIndex != page) {
                page = a.pageIndex
                out.append("\n== Page ${page + 1} ==\n")
            }
            out.append("- ").append(textOf(a, pages)).append('\n')
        }
        return out.toString().trimStart()
    }

    private fun textOf(a: Annotation, pages: List<PageText>): String {
        val page = pages.getOrNull(a.pageIndex) ?: return ""
        val words = page.boxes.filter { box ->
            a.quads().any { quad -> quad.toBounds().intersects(box.quad.toBounds(), 0.003f) }
        }.map { it.text }
        return words.joinToString(" ").ifBlank { "(no text layer on this page)" }
    }

    private fun csvEscape(value: String): String = value.replace("\"", "\"\"").replace("\n", " ")

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun unescape(value: String): String = value
        .replace("&quot;", "\"")
        .replace("&gt;", ">")
        .replace("&lt;", "<")
        .replace("&amp;", "&")
}
