package com.docforge.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.docforge.app.data.AppSettings
import com.docforge.app.ui.design.Dimens
import com.docforge.app.ui.design.DocForgeButton
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.ui.design.DocForgeTheme
import kotlinx.coroutines.launch

private data class OnboardingPage(
    val icon: ImageVector,
    val title: String,
    val body: String
)

private val pages = listOf(
    OnboardingPage(
        icon = DocForgeIcons.offline,
        title = "Your offline document workspace",
        body = "Open, scan, edit and sign PDFs on this phone. One place for every document."
    ),
    OnboardingPage(
        icon = DocForgeIcons.encrypt,
        title = "Everything on your phone. Nothing online.",
        body = "The app has no internet permission. Your files never leave the device."
    ),
    OnboardingPage(
        icon = DocForgeIcons.tools,
        title = "100+ tools. One tap away.",
        body = "Tools are sorted by what they do. Search finds any of them in one word."
    )
)

/**
 * First-launch onboarding: three skippable pages, then the app.
 *
 * The flag lives in [AppSettings], and Settings has "Show tutorial again".
 */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val settings = AppSettings(LocalContext.current.applicationContext)
    val pager = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    fun finish() {
        settings.onboardingDone = true
        onDone()
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(Dimens.lg)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { finish() }) { Text("Skip") }
            }
            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f)
            ) { index ->
                val page = pages[index]
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        page.icon,
                        contentDescription = null,
                        modifier = Modifier.size(96.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(Dimens.lg))
                    Text(
                        page.title,
                        style = MaterialTheme.typography.headlineLarge,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(Dimens.sm))
                    Text(
                        page.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = DocForgeTheme.colors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = Dimens.md),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(pages.size) { index ->
                    Surface(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(if (pager.currentPage == index) 10.dp else 8.dp),
                        shape = com.docforge.app.ui.design.DocForgeShapes.pill,
                        color = if (pager.currentPage == index) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    ) {}
                }
            }
            DocForgeButton(
                text = if (pager.currentPage == pages.lastIndex) "Start using DocForge" else "Next",
                onClick = {
                    if (pager.currentPage == pages.lastIndex) {
                        finish()
                    } else {
                        scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
