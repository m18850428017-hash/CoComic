package com.jmcomiccu.feature.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.ListPager
import com.jmcomiccu.comic.ListState
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.Paged
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.account.appSourceId
import com.jmcomiccu.feature.comic.CopyComicGridCard
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Simple categorized browser used by the HTML/API scraper sources. */
class ExtraBrowseViewModel(
    private val comics: ComicSource,
    private val tabs: List<Pair<String, String>>,
) : ViewModel() {
    private val mutableCategory = MutableStateFlow(tabs.firstOrNull()?.second.orEmpty())
    val category: StateFlow<String> = mutableCategory.asStateFlow()

    private val pager = ListPager(viewModelScope, ComicCard::uid) { page ->
        when (val result = comics.browse(mutableCategory.value, "", "", page)) {
            is Outcome.Ok -> Outcome.Ok(Paged(result.value.comics, result.value.total))
            is Outcome.Err -> result
        }
    }
    val list: StateFlow<ListState<ComicCard>> = pager.state

    init {
        pager.refresh(clear = true)
    }

    fun selectCategory(value: String) {
        if (mutableCategory.value == value) return
        mutableCategory.value = value
        pager.refresh(clear = true)
    }

    fun loadMore() = pager.loadMore()
    fun retry() = pager.retry()
}

@Composable
fun ExtraBrowsePane(
    tabs: List<Pair<String, String>>,
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
) {
    val container = appContainer()
    val sourceId = appSourceId()
    val viewModel = appViewModel(key = "extrabrowse:${sourceId.key}") {
        ExtraBrowseViewModel(container.serviceFor(sourceId), tabs)
    }
    val selected by viewModel.category.collectAsStateWithLifecycle()
    val list by viewModel.list.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember(gridState, list.items.size) {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            list.items.isNotEmpty() && last >= list.items.size - 7
        }
    }
    LaunchedEffect(shouldLoadMore, list.items.size) {
        if (shouldLoadMore) viewModel.loadMore()
    }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(
            tabs = tabs.map { it.first },
            selectedTabIndex = tabs.indexOfFirst { it.second == selected }.coerceAtLeast(0),
            onTabSelected = { viewModel.selectCategory(tabs[it].second) },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        )
        when {
            list.initial && list.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            list.error != null && list.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                TextButton(text = "重试", onClick = viewModel::retry)
            }
            list.items.isEmpty() && !list.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "暂无内容", color = ZeroTheme.colors.contentMuted)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 8.dp,
                    bottom = bottomPadding + 12.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(list.items, key = { it.uid }) { card ->
                    CopyComicGridCard(
                        card = card,
                        onClick = { onNavigate(AppRoute.AlbumDetail(card.id, card.sourceId.key)) },
                    )
                }
                if (list.loading || list.error != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            if (list.loading) LoadingIndicator()
                            else TextButton(text = "重试", onClick = viewModel::retry)
                        }
                    }
                }
            }
        }
    }
}
