package com.jmcomiccu.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.feature.account.appAccount
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.comic.CopyComicGridCard
import com.jmcomiccu.feature.comic.SourceLoginRequired
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.theme.ZeroTheme

/** CopyCu home: 3-column grid built from the CopyManga featured home sections. */
@Composable
fun CopyHomeGrid(
    contentPadding: PaddingValues,
    onNavigate: (AppRoute) -> Unit,
    scrollToTopRequests: Int,
) {
    val container = appContainer()
    val sourceId by container.currentSource.collectAsStateWithLifecycle()
    val account = appAccount(sourceId)
    val needsLogin = container.capabilities(sourceId).loginRequired && account == null
    val comics = remember(sourceId) { container.serviceFor(sourceId) }
    var cards by remember { mutableStateOf<List<ComicCard>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(sourceId, refreshKey, needsLogin) {
        if (needsLogin) {
            loading = false
            error = null
            cards = emptyList()
            return@LaunchedEffect
        }
        loading = true
        error = null
        cards = emptyList()
        when (val outcome = comics.homeSections()) {
            is Outcome.Ok -> {
                cards = outcome.value.flatMap { it.comics }.distinctBy { it.uid }
                loading = false
            }
            is Outcome.Err -> {
                error = outcome.message
                loading = false
            }
        }
    }
    LaunchedEffect(scrollToTopRequests) {
        if (scrollToTopRequests > 0) {
            gridState.animateScrollToItem(0)
            refreshKey++
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            needsLogin -> SourceLoginRequired(sourceId, Modifier.fillMaxSize())
            loading && cards.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            error != null && cards.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                TextButton(text = "重试", onClick = { refreshKey++ })
            }
            cards.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "暂无内容", color = ZeroTheme.colors.contentMuted)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(cards, key = { it.uid }) { card ->
                    CopyComicGridCard(card = card, onClick = { onNavigate(AppRoute.AlbumDetail(card.id, card.sourceId.key)) })
                }
            }
        }
    }
}
