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
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.ListPager
import com.jmcomiccu.comic.ListState
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.Paged
import com.jmcomiccu.comic.PicaCategories
import com.jmcomiccu.comic.SourceId
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.account.appSourceId
import com.jmcomiccu.feature.comic.CopyComicGridCard
import com.jmcomiccu.feature.comic.SourceLoginRequired
import com.jmcomiccu.feature.comic.sourceNeedsLogin
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.compat.stringResource
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Browse state of the PicACG source: category comics, search sorting or leaderboards. */
class PicaBrowseViewModel(private val comics: ComicSource) : ViewModel() {
    private val mutableRanking = MutableStateFlow(false)
    private val mutableRankTime = MutableStateFlow("H24")
    private val mutableCategory = MutableStateFlow("")
    private val mutableSort = MutableStateFlow("dd")

    val ranking: StateFlow<Boolean> = mutableRanking.asStateFlow()
    val rankTime: StateFlow<String> = mutableRankTime.asStateFlow()
    val category: StateFlow<String> = mutableCategory.asStateFlow()
    val sort: StateFlow<String> = mutableSort.asStateFlow()

    private val pager = ListPager(viewModelScope, ComicCard::uid) { page ->
        when (val result = if (mutableRanking.value) {
            comics.browse("rank:${mutableRankTime.value}", "dd", "", page)
        } else {
            comics.browse(mutableCategory.value, mutableSort.value, "", page)
        }) {
            is Outcome.Ok -> Outcome.Ok(Paged(result.value.comics, result.value.total))
            is Outcome.Err -> result
        }
    }
    val list: StateFlow<ListState<ComicCard>> = pager.state

    init {
        pager.refresh(clear = true)
    }

    fun selectRanking(value: Boolean) {
        if (mutableRanking.value == value) return
        mutableRanking.value = value
        pager.refresh(clear = true)
    }

    fun selectRankTime(value: String) {
        if (mutableRankTime.value == value) return
        mutableRankTime.value = value
        pager.refresh(clear = true)
    }

    fun selectCategory(value: String) {
        if (mutableCategory.value == value) return
        mutableCategory.value = value
        pager.refresh(clear = true)
    }

    fun selectSort(value: String) {
        if (mutableSort.value == value) return
        mutableSort.value = value
        pager.refresh(clear = true)
    }

    fun loadMore() = pager.loadMore()
    fun retry() = pager.retry()
}

private data class PicaSortOption(val labelRes: Int, val value: String)

private val PicaSortOptions = listOf(
    PicaSortOption(R.string.order_latest, "dd"),
    PicaSortOption(R.string.pica_old_to_new, "da"),
    PicaSortOption(R.string.order_likes, "ld"),
    PicaSortOption(R.string.pica_most_named, "vd"),
)

private data class PicaRankOption(val labelRes: Int, val value: String)

private val PicaRankOptions = listOf(
    PicaRankOption(R.string.pica_rank_day, "H24"),
    PicaRankOption(R.string.pica_rank_week, "D7"),
    PicaRankOption(R.string.pica_rank_month, "D30"),
)

/** PicACG category, sorting and leaderboard pane. */
@Composable
fun PicaBrowsePane(
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
) {
    val container = appContainer()
    val sourceId = appSourceId()
    if (sourceNeedsLogin(sourceId)) {
        SourceLoginRequired(sourceId, modifier)
        return
    }
    val viewModel = appViewModel(key = "picabrowse:${sourceId.key}") {
        PicaBrowseViewModel(container.serviceFor(sourceId))
    }
    val ranking by viewModel.ranking.collectAsStateWithLifecycle()
    val rankTime by viewModel.rankTime.collectAsStateWithLifecycle()
    val category by viewModel.category.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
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
            tabs = listOf(stringResource(R.string.category_section), stringResource(R.string.ranking_title)),
            selectedTabIndex = if (ranking) 1 else 0,
            onTabSelected = { viewModel.selectRanking(it == 1) },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        )
        if (ranking) {
            val rankIndex = PicaRankOptions.indexOfFirst { it.value == rankTime }.coerceAtLeast(0)
            TabRow(
                tabs = PicaRankOptions.map { stringResource(it.labelRes) },
                selectedTabIndex = rankIndex,
                onTabSelected = { viewModel.selectRankTime(PicaRankOptions[it].value) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        } else {
            val categoryIndex = PicaCategories.indexOfFirst { it.second == category }.coerceAtLeast(0)
            TabRow(
                tabs = PicaCategories.map { it.first },
                selectedTabIndex = categoryIndex,
                onTabSelected = { viewModel.selectCategory(PicaCategories[it].second) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
            val sortIndex = PicaSortOptions.indexOfFirst { it.value == sort }.coerceAtLeast(0)
            TabRow(
                tabs = PicaSortOptions.map { stringResource(it.labelRes) },
                selectedTabIndex = sortIndex,
                onTabSelected = { viewModel.selectSort(PicaSortOptions[it].value) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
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
