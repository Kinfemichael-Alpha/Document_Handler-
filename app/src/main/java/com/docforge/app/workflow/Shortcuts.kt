package com.docforge.app.workflow

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.docforge.app.MainActivity

/**
 * Launcher shortcuts, so the four most common entries are one long-press away:
 * open the last document, scan, run a recipe and open the Inbox.
 */
object Shortcuts {

    const val EXTRA_ROUTE = "docforge_route"
    const val ROUTE_LAST = "last"
    const val ROUTE_SCAN = "scan"
    const val ROUTE_RECIPES = "recipes"
    const val ROUTE_INBOX = "inbox"

    fun refresh(context: Context) {
        runCatching {
            val shortcuts = listOf(
                shortcut(context, "last", "Open last document", ROUTE_LAST, android.R.drawable.ic_menu_recent_history),
                shortcut(context, "scan", "Scan a document", ROUTE_SCAN, android.R.drawable.ic_menu_camera),
                shortcut(context, "recipe", "Run a recipe…", ROUTE_RECIPES, android.R.drawable.ic_menu_manage),
                shortcut(context, "inbox", "Open the Inbox", ROUTE_INBOX, android.R.drawable.ic_menu_agenda)
            )
            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
        }
    }

    private fun shortcut(
        context: Context,
        id: String,
        label: String,
        route: String,
        icon: Int
    ): ShortcutInfoCompat {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            putExtra(EXTRA_ROUTE, route)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithResource(context, icon))
            .setIntent(intent)
            .build()
    }
}
