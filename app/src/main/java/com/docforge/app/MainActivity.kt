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

class MainActivity : FragmentActivity() {

    private var incomingUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incomingUri = extractPdfUri(intent)
        setContent { DocForgeRoot(incomingUri = incomingUri) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractPdfUri(intent)?.let { incomingUri = it }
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