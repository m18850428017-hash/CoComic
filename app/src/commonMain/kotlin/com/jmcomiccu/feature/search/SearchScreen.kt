package com.jmcomiccu.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.zeroui.kit.compat.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.core.vector
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.SourceId
import com.jmcomiccu.feature.comic.ComicCover
import com.jmcomiccu.feature.comic.SourceLoginRequired
import com.jmcomiccu.feature.comic.sourceNeedsLogin
import com.jmcomiccu.feature.comic.ListLoading
import com.jmcomiccu.feature.comic.GridEdge
import com.jmcomiccu.feature.comic.StateMessage
import com.jmcomiccu.feature.comic.errorText
import com.jmcomiccu.feature.comic.ComicGridCells
import com.jmcomiccu.feature.comic.LoadMoreEffect
import com.jmcomiccu.feature.comic.TagFlow
import com.jmcomiccu.feature.comic.pagedComics
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.observe
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.SearchField
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Search

/** Search page: query field; history, hot tags and a chart before the first search, a paged result grid after it. */
@Composable
fun SearchScreen(
    initialQuery: String,
    onBack: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
    sourceId: SourceId = SourceId.Copy,
) {
    val container = appContainer()
    val needsLogin = sourceNeedsLogin(sourceId)
    val service = container.serviceFor(sourceId)
    val viewModel = appViewModel(key = "search:${sourceId.key}:$initialQuery") {
        SearchViewModel(service, service, initialQuery)
    }
    val aggregateViewModel = appViewModel(key = "aggregate-search") {
        AggregateSearchViewModel(container)
    }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var activeQuery by rememberSaveable { mutableStateOf(initialQuery.trim()) }
    val currentSubmitted by viewModel.submitted.collectAsStateWithLifecycle()
    val currentResults by viewModel.results.collectAsStateWithLifecycle()
    val aggregateSubmitted by aggregateViewModel.submitted.collectAsStateWithLifecycle()
    val aggregateResults by aggregateViewModel.results.collectAsStateWithLifecycle()
    val partialFailed by aggregateViewModel.partialFailed.collectAsStateWithLifecycle()
    val chart by viewModel.chart.collectAsStateWithLifecycle()
    val hotTags by viewModel.hotTags.collectAsStateWithLifecycle()
    val submitted = if (mode == 1) aggregateSubmitted else currentSubmitted
    val results = if (mode == 1) aggregateResults else currentResults
    val controller = LocalAppController.current
    val taste = container.taste
    val history = controller.observe { it.searchHistory }
    val field = rememberTextFieldState(initialQuery)
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    val gridState = rememberLazyGridState()

    val submit: (String) -> Unit = { text ->
        val query = text.trim()
        if (query.isNotEmpty()) {
            activeQuery = query
            controller.addSearchHistory(query)
            taste.searched(query)
            if (mode == 1) aggregateViewModel.submit(query) else viewModel.submit(query)
            keyboard?.hide()
        }
    }
    val switchMode: (Int) -> Unit = { next ->
        if (next != mode) {
            val order = submitted.order
            mode = next
            val query = activeQuery
            if (query.isNotEmpty()) {
                if (next == 1) {
                    aggregateViewModel.setOrder(order)
                    aggregateViewModel.submit(query)
                } else {
                    viewModel.setOrder(order)
                    viewModel.submit(query)
                }
            }
        }
    }
    LaunchedEffect(Unit) { if (initialQuery.isBlank()) focus.requestFocus() }
    LoadMoreEffect(gridState, onLoadMore = {
        if (mode == 1) aggregateViewModel.loadMore() else viewModel.loadMore()
    })

    ZeroPageFrame(
        title = stringResource(R.string.search),
        onBack = onBack,
        topBarBottom = {
            Column {
                SearchField(
                    state = field,
                    placeholder = stringResource(R.string.search_hint),
                    onSearch = submit,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    focusRequester = focus,
                )
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SearchModePill(
                        text = stringResource(R.string.search_mode_current),
                        selected = mode == 0,
                        onClick = { switchMode(0) },
                    )
                    SearchModePill(
                        text = stringResource(R.string.search_mode_aggregate),
                        selected = mode == 1,
                        onClick = { switchMode(1) },
                    )
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (needsLogin && mode == 0) {
                Box(Modifier.fillMaxSize()) { SourceLoginRequired(sourceId, Modifier.fillMaxSize()) }
            } else if (submitted.query.isEmpty()) {
                val pick: (String) -> Unit = { query ->
                    field.edit { replace(0, length, query) }
                    submit(query)
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 16.dp),
                ) {
                    searchHistory(history = history, onPick = pick, onClear = controller::clearSearchHistory)
                    if (mode == 0) {
                        if (hotTags.isNotEmpty()) {
                            item(key = "hot-title") { SectionTitle(text = stringResource(R.string.hot_tags_title)) }
                            item(key = "hot") {
                                TagFlow(tags = hotTags.take(MaxHotTags), onClick = pick, modifier = Modifier.padding(horizontal = GridEdge))
                            }
                        }
                        searchChart(
                            chart = chart,
                            onPeriod = viewModel::loadChart,
                            onOpen = { onNavigate(AppRoute.AlbumDetail(it.id, sourceId.key)) },
                            onAll = { onNavigate(AppRoute.Ranking()) },
                        )
                    }
                }
            } else {
                TabRow(
                    tabs = SearchOrder.entries.map { stringResource(it.labelRes) },
                    selectedTabIndex = submitted.order.ordinal,
                    onTabSelected = {
                        val order = SearchOrder.entries[it]
                        if (mode == 1) aggregateViewModel.setOrder(order) else viewModel.setOrder(order)
                    },
                    modifier = Modifier.padding(vertical = 4.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                )
                LazyVerticalGrid(
                    columns = ComicGridCells,
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 8.dp,
                        bottom = padding.calculateBottomPadding() + 12.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (mode == 1 && partialFailed && results.items.isNotEmpty()) {
                        item(key = "aggregate-partial", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = stringResource(R.string.aggregate_partial_failed),
                                style = ZeroTheme.typography.caption,
                                color = ZeroTheme.colors.contentMuted,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                    pagedComics(
                        state = results,
                        onOpen = { onNavigate(AppRoute.AlbumDetail(it.id, it.sourceId.key)) },
                        onRetry = { if (mode == 1) aggregateViewModel.retry() else viewModel.retry() },
                        showSource = mode == 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchModePill(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) ZeroTheme.colors.accent else ZeroTheme.colors.content.copy(alpha = 0.07f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = ZeroTheme.typography.caption,
            color = if (selected) ZeroTheme.colors.onAccent else ZeroTheme.colors.content,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

private const val MaxHotTags = 24

private fun LazyListScope.searchHistory(history: List<String>, onPick: (String) -> Unit, onClear: () -> Unit) {
    if (history.isEmpty()) return
    item(key = "history-title") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SectionTitle(text = stringResource(R.string.search_history))
            IconButton(onClick = onClear) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Delete.vector(),
                    contentDescription = stringResource(R.string.clear),
                    tint = ZeroTheme.colors.contentMuted,
                )
            }
        }
    }
    item(key = "history") { TagFlow(tags = history, onClick = onPick, modifier = Modifier.padding(horizontal = GridEdge)) }
}

/** Most viewed albums of the selected period, with a link to the full ranking. */
private fun LazyListScope.searchChart(
    chart: SearchChart,
    onPeriod: (ChartPeriod) -> Unit,
    onOpen: (ComicCard) -> Unit,
    onAll: () -> Unit,
) {
    item(key = "chart-title") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(text = stringResource(R.string.ranking_title), modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .padding(end = 16.dp, top = 8.dp)
                    .clickable(onClick = onAll)
                    .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = stringResource(R.string.hub_see_all), style = ZeroTheme.typography.caption, color = ZeroTheme.colors.contentMuted)
                Icon(
                    imageVector = MiuixIcons.Symbol.ChevronForward.vector(),
                    contentDescription = null,
                    tint = ZeroTheme.colors.contentMuted,
                    modifier = Modifier.padding(start = 2.dp).size(12.dp),
                )
            }
        }
    }
    item(key = "chart-tabs") {
        TabRow(
            tabs = ChartPeriod.entries.map { stringResource(it.labelRes) },
            selectedTabIndex = chart.period.ordinal,
            onTabSelected = { onPeriod(ChartPeriod.entries[it]) },
            modifier = Modifier.padding(vertical = 4.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
        )
    }
    item(key = "chart") {
        when {
            chart.comics.isEmpty() && chart.loading -> ListLoading()
            chart.comics.isEmpty() -> StateMessage(errorText(chart.error), onRetry = { onPeriod(chart.period) })
            else -> Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                chart.comics.forEachIndexed { index, comic -> ChartRow(index + 1, comic) { onOpen(comic) } }
            }
        }
    }
}

@Composable
private fun ChartRow(rank: Int, comic: ComicCard, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "$rank",
            style = ZeroTheme.typography.body,
            fontWeight = FontWeight.Bold,
            color = if (rank <= 3) ZeroTheme.colors.accent else ZeroTheme.colors.contentMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp),
        )
        Box(Modifier.width(46.dp)) { ComicCover(comic.coverUrl, Modifier.fillMaxWidth()) }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = comic.title, style = ZeroTheme.typography.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (comic.author.isNotEmpty()) {
                Text(
                    text = comic.author,
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
