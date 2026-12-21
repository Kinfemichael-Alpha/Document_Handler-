package com.docforge.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.docforge.app.ui.DocForgeRoot
import com.docforge.app.workflow.InboxSource
import com.docforge.app.workflow.Shortcuts

class MainActivity : FragmentActivity() {

    private var incomingUri by mutableStateOf<Uri?>(null)
    private var incomingSource by mutableStateOf(InboxSource.OPEN.key)
    private var startRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incomingUri = extractPdfUri(intent)
        incomingSource = sourceFor(intent).key
        startRoute = intent?.getStringExtra(Shortcuts.EXTRA_ROUTE)
        com.docforge.app.workflow.SessionStore(applicationContext).markForeground()
        setContent {
            DocForgeRoot(
                incomingUri = incomingUri,
                startRoute = startRoute,
                incomingSource = incomingSource
            )
        }
    }

    override fun onStop() {
        super.onStop()
        // A normal background step removes the crash marker; a crash leaves it in place.
        com.docforge.app.workflow.SessionStore(applicationContext).markBackground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractPdfUri(intent)?.let { incomingUri = it }
        incomingSource = sourceFor(intent).key
        intent.getStringExtra(Shortcuts.EXTRA_ROUTE)?.let { startRoute = it }
    }

    /** Where the incoming document came from, for the Inbox settings. */
    private fun sourceFor(intent: Intent?): InboxSource = when (intent?.action) {
        Intent.ACTION_SEND -> InboxSource.SHARE
        "android.intent.action.DROP" -> InboxSource.DROP
        Intent.ACTION_VIEW -> InboxSource.OPEN
        else -> InboxSource.OPEN
    }

    /**
     * Reads the PDF Uri from a VIEW (open with), SEND (share) or DROP (drag and drop) intent.
     *
     * A drop carries the file in the clip data, which is why it needs its own branch.
     */
    private fun extractPdfUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            "android.intent.action.DROP" -> {
                val clip = intent.clipData
                var found: Uri? = null
                if (clip != null && clip.itemCount > 0) {
                    val item = clip.getItemAt(0)
                    found = item.uri
                }
                found ?: intent.data
            }
            else -> null
        }
    }
}
