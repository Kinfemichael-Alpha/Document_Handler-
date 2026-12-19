package com.docforge.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.docforge.app.data.DocumentRepository
import com.docforge.app.data.RecentDoc
import com.docforge.app.data.RecentStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DocumentViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = DocumentRepository(application)
    private val store = RecentStore(application)

    private val _recents = MutableStateFlow<List<RecentDoc>>(store.load())
    val recents: StateFlow<List<RecentDoc>> = _recents.asStateFlow()

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    fun open(uri: Uri, onReady: (String) -> Unit = {}) {
        viewModelScope.launch {
            val name = repo.displayName(uri)
            store.add(uri, name)
            _recents.value = store.load()
            // Index the document in the background (incremental).
            launch {
                com.docforge.app.data.DocumentIndexer.index(getApplication(), uri, name)
            }
            onReady(name)
        }
    }

    fun setStatus(message: String) {
        _status.value = message
    }

    /** Clears the persisted recent documents list. */
    fun clearRecents() {
        store.clear()
        _recents.value = emptyList()
    }

    fun merge(inputs: List<Uri>, output: Uri) {
        perform("Merging…", { "Merged successfully" }) { repo.merge(inputs, output) }
    }

    fun split(input: Uri, folder: Uri) {
        perform<Int>("Splitting…", { "Saved $it file(s)" }) {
            repo.split(input, 1, folder, repo.displayName(input).removeSuffix(".pdf"))
        }
    }

    private fun <T> perform(busy: String, success: (T) -> String, block: suspend () -> T) {
        viewModelScope.launch {
            _status.value = busy
            _status.value = runCatching { block() }.fold(
                onSuccess = success,
                onFailure = { "Failed: ${it.message}" }
            )
        }
    }
}
