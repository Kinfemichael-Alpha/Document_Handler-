package com.docforge.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationStore
import com.docforge.app.annotations.AnnotationType
import com.docforge.app.annotations.AnnotationHistoryStore
import com.docforge.app.data.AppSettings

/** Tools available in annotate mode. The bottom toolbar shows one icon per tool. */
enum class AnnotateTool(val label: String, val type: AnnotationType?) {
    SELECT("Select", null),
    HIGHLIGHT("Highlight", AnnotationType.HIGHLIGHT),
    UNDERLINE("Underline", AnnotationType.UNDERLINE),
    STRIKETHROUGH("Strikethrough", AnnotationType.STRIKETHROUGH),
    STICKY_NOTE("Sticky note", AnnotationType.STICKY_NOTE),
    FREEHAND("Draw", AnnotationType.FREEHAND),
    ERASER("Eraser", null),
    TEXT_BOX("Text", AnnotationType.TEXT_BOX),
    RECTANGLE("Rectangle", AnnotationType.RECTANGLE),
    ELLIPSE("Ellipse", AnnotationType.ELLIPSE),
    LINE("Line", AnnotationType.LINE),
    ARROW("Arrow", AnnotationType.ARROW),
    SIGNATURE("Signature", AnnotationType.SIGNATURE),
    REDACTION("Redaction", AnnotationType.REDACTION),
    CALLOUT("Callout", AnnotationType.CALLOUT),
    STAMP("Stamp", AnnotationType.STAMP),
    DIMENSION("Dimension", AnnotationType.DIMENSION),
    MEASURE("Measure", AnnotationType.MEASURE);

    val isTextHugging: Boolean get() = type == AnnotationType.HIGHLIGHT || type == AnnotationType.UNDERLINE || type == AnnotationType.STRIKETHROUGH
    val isShape: Boolean get() = type == AnnotationType.RECTANGLE || type == AnnotationType.ELLIPSE ||
        type == AnnotationType.LINE || type == AnnotationType.ARROW ||
        type == AnnotationType.CALLOUT || type == AnnotationType.DIMENSION
    val isCallout: Boolean get() = type == AnnotationType.CALLOUT
    val isDimension: Boolean get() = type == AnnotationType.DIMENSION
    val isStamp: Boolean get() = type == AnnotationType.STAMP
    val isMeasure: Boolean get() = type == AnnotationType.MEASURE
    val isRedaction: Boolean get() = type == AnnotationType.REDACTION
    val isSignature: Boolean get() = type == AnnotationType.SIGNATURE
    val createsAnnotation: Boolean get() = type != null
    /** Tools that use the color/width option bar (signature comes from the library, redaction is always black). */
    val hasStyleOptions: Boolean get() = type != null && !isSignature && !isRedaction && !isMeasure
}

/**
 * Holds the annotation list of one opened document together with selection, undo/redo and
 * sidecar persistence. Every mutation is saved to the sidecar JSON; the PDF is never touched.
 */
class AnnotationEditorState(
    private val store: AnnotationStore,
    val documentUri: String,
    private val settings: AppSettings,
    /** When set, undo/redo survive a restart (last 50 steps per document). */
    private val history: AnnotationHistoryStore? = null
) {
    val items = mutableStateListOf<Annotation>()

    var selectedId by mutableStateOf<String?>(null)
    var hiddenTypes by mutableStateOf<Set<AnnotationType>>(emptySet())

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    private data class Snapshot(val items: List<Annotation>, val selectedId: String?)

    private val undoStack = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()
    private var pendingEdit: Snapshot? = null

    init {
        items.addAll(store.load(documentUri))
        // Restore the saved history. Snapshots are annotation lists only; the selection is not
        // restored because the ids may have changed.
        history?.load(documentUri)?.let { saved ->
            saved.undo.forEach { undoStack.addLast(Snapshot(it, null)) }
            saved.redo.forEach { redoStack.addLast(Snapshot(it, null)) }
            updateFlags()
        }
    }

    fun selected(): Annotation? = items.firstOrNull { it.id == selectedId }

    fun isVisible(a: Annotation): Boolean = a.type !in hiddenTypes

    fun toggleTypeVisibility(type: AnnotationType) {
        hiddenTypes = if (type in hiddenTypes) hiddenTypes - type else hiddenTypes + type
    }

    fun select(id: String?) {
        selectedId = id
    }

    /** One-shot change: pushes undo, applies, saves. */
    fun mutate(select: String? = selectedId, transform: (List<Annotation>) -> List<Annotation>) {
        val before = items.toList()
        val after = transform(before)
        if (after == before) return
        pushUndo(Snapshot(before, selectedId))
        items.clear()
        items.addAll(after)
        selectedId = select
        persist()
    }

    fun add(annotation: Annotation) {
        mutate(select = annotation.id) { it + annotation }
    }

    fun deleteSelected() {
        val id = selectedId ?: return
        mutate(select = null) { list -> list.filter { it.id != id } }
    }

    fun duplicateSelected() {
        val current = selected() ?: return
        val copy = current.duplicate()
        mutate(select = copy.id) { it + copy }
    }

    fun updateSelectedStyle(transform: (Annotation) -> Annotation) {
        val id = selectedId ?: return
        mutate(select = id) { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    /** Interactive edits (drag/resize/rotate/erase): capture snapshot once, update live, commit on end. */
    fun beginEdit() {
        pendingEdit = Snapshot(items.toList(), selectedId)
    }

    fun updateLive(updated: List<Annotation>) {
        items.clear()
        items.addAll(updated)
    }

    fun endEdit() {
        val before = pendingEdit ?: return
        pendingEdit = null
        if (before.items != items.toList()) {
            pushUndo(before)
            redoStack.clear()
            updateFlags()
            persist()
        }
    }

    fun cancelEdit() {
        val before = pendingEdit ?: return
        pendingEdit = null
        items.clear()
        items.addAll(before.items)
        selectedId = before.selectedId
    }

    fun undo() {
        val snap = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(Snapshot(items.toList(), selectedId))
        restore(snap)
    }

    fun redo() {
        val snap = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(Snapshot(items.toList(), selectedId))
        restore(snap)
    }

    private fun restore(snap: Snapshot) {
        items.clear()
        items.addAll(snap.items)
        selectedId = snap.selectedId?.takeIf { id -> snap.items.any { it.id == id } }
        updateFlags()
        persist()
        persistHistory()
    }

    fun saveNow() {
        persist()
    }

    private fun pushUndo(snap: Snapshot) {
        undoStack.addLast(snap)
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        updateFlags()
        persistHistory()
    }

    /** Writes both stacks to the sidecar, capped at [MAX_UNDO] snapshots each. */
    private fun persistHistory() {
        history?.save(
            documentUri,
            undoStack.map { it.items }.toList().takeLast(MAX_UNDO),
            redoStack.map { it.items }.toList().takeLast(MAX_UNDO)
        )
    }

    private fun updateFlags() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    private fun persist() {
        store.save(documentUri, items.toList())
    }

    fun rememberColor(hex: String) {
        settings.addRecentColor(hex)
    }

    private companion object {
        const val MAX_UNDO = 50
    }
}
