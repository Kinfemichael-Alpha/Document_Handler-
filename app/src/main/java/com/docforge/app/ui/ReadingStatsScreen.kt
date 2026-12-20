package com.docforge.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.data.ReadingStatsStore

/** Offline reading statistics: pages, time and documents per day for the last 30 days. */
@Composable
fun ReadingStatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { ReadingStatsStore(context.applicationContext) }
    var refresh by remember { mutableIntStateOf(0) }
    val days = remember(refresh) { store.series(30) }
    val totals = remember(refresh) { store.totals() }
    val max = days.maxOfOrNull { it.pages }?.coerceAtLeast(1) ?: 1
    val barColor = MaterialTheme.colorScheme.primary

    ToolScaffold(title = "Reading stats", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("${totals.first} pages read · ${totals.second / 60} minutes · ${totals.third} documents opened", style = MaterialTheme.typography.titleSmall)
            Text(
                "Pages per day, last 30 days. Everything is stored on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Canvas(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                val gap = 2f
                val barWidth = (size.width - gap * (days.size - 1)) / days.size
                days.forEachIndexed { index, day ->
                    val height = size.height * (day.pages.toFloat() / max)
                    if (day.pages > 0) {
                        drawRect(
                            color = barColor,
                            topLeft = Offset(index * (barWidth + gap), size.height - height),
                            size = Size(barWidth, height)
                        )
                    }
                    drawRect(
                        color = Color.LightGray.copy(alpha = 0.25f),
                        topLeft = Offset(index * (barWidth + gap), size.height - 1f),
                        size = Size(barWidth, 1f)
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(days.firstOrNull()?.label.orEmpty(), style = MaterialTheme.typography.bodySmall)
                Text("peak $max page(s)/day", style = MaterialTheme.typography.bodySmall)
                Text(days.lastOrNull()?.label.orEmpty(), style = MaterialTheme.typography.bodySmall)
            }
            val active = days.count { it.pages > 0 }
            Text("$active day(s) with reading activity in this window.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = {
                store.reset()
                refresh++
            }) { Text("Reset stats") }
        }
    }
}
