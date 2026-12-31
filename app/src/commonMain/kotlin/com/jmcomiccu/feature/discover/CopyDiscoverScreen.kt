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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.zeroui.kit.compat.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.CopyMangaFilters
import com.jmcomiccu.comic.ExploreSource
import com.jmcomiccu.comic.AedexBrowseTabs
import com.jmcomiccu.comic.BaozimhBrowseTabs
import com.jmcomiccu.comic.GmhBrowseTabs
import com.jmcomiccu.comic.KmhBrowseTabs
import com.jmcomiccu.comic.KmoeBrowseTabs
import com.jmcomiccu.comic.Manga18BrowseTabs
import com.jmcomiccu.comic.MangaccBrowseTabs
import com.jmcomiccu.comic.MmeroBrowseTabs
import com.jmcomiccu.comic.HipmhBrowseTabs
import com.jmcomiccu.comic.RoumanBrowseTabs
import com.jmcomiccu.comic.WnacgBrowseTabs
import com.jmcomiccu.comic.FilterOption
import com.jmcomiccu.comic.ListPager
import com.jmcomiccu.comic.ListState
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.Paged
import com.jmcomiccu.comic.SourceId
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.account.appSourceId
import com.jmcomiccu.feature.comic.SourceSwitcher
import com.jmcomiccu.feature.comic.CopyComicGridCard
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.TabRow
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.TopDownloads

/** CopyManga discover/ranking browser for both manga and light novels. */
class CopyBrowseViewModel(
    private val comics: ComicSource,
    private val explore: ExploreSource,
    private val novelMode: Boolean,
    initialOrdering: String,
) : ViewModel() {
    private val filtersState = MutableStateFlow(CopyMangaFilters())
    val filters: StateFlow<CopyMangaFilters> = filtersState.asStateFlow()

    private val topState = MutableStateFlow("")
    val top: StateFlow<String> = topState.asStateFlow()
    private val themeState = MutableStateFlow("")
    val theme: StateFlow<String> = themeState.asStateFlow()
    private val orderingState = MutableStateFlow(initialOrdering)
    val ordering: StateFlow<String> = orderingState.asStateFlow()

    private val pager = ListPager(viewModelScope, ComicCard::uid) { page ->
        if (novelMode) {
            when (val result = explore.browseNovels(themeState.value, topState.value, orderingState.value, page)) {
                is Outcome.Ok -> Outcome.Ok(Paged(result.value.items.map {
                    ComicCard(id = it.id, title = it.title, author = it.author, coverUrl = it.coverUrl.orEmpty())
                }, result.value.total))
                is Outcome.Err -> result
            }
        } else {
            when (val result = comics.browseFilters(themeState.value, topState.value, orderingState.value, page)) {
                is Outcome.Ok -> Outcome.Ok(Paged(result.value.comics, result.value.total))
                is Outcome.Err -> result
            }
        }
    }
    val list: StateFlow<ListState<ComicCard>> = pager.state

    init {
        viewModelScope.launch {
            val loaded = when (val result = if (novelMode) explore.novelFilters() else explore.copyFilters()) {
                is Outcome.Ok -> result.value
                is Outcome.Err -> CopyMangaFilters()
            }
            filtersState.value = loaded
            if (orderingState.value.isBlank()) {
                orderingState.value = loaded.ordering.firstOrNull()?.value ?: "datetime_updated"
            }
            pager.refresh(clear = true)
        }
    }

    fun selectTop(value: String) {
        if (topState.value == value) return
        topState.value = value
        pager.refresh(clear = true)
    }

    fun selectTheme(value: String) {
        if (themeState.value == value) return
        themeState.value = value
        pager.refresh(clear = true)
    }

    fun selectOrdering(value: String) {
        if (orderingState.value == value) return
        orderingState.value = value
        pager.refresh(clear = true)
    }

    fun loadMore() = pager.loadMore()
    fun retry() = pager.retry()
}

@Composable
private fun BrowsePane(
    novelMode: Boolean,
    initialOrdering: String,
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
) {
    val container = appContainer()
    val sourceId = appSourceId()
    val viewModel = appViewModel(key = "copybrowse:${sourceId.key}:${if (novelMode) "novel" else "comic"}:$initialOrdering") {
        CopyBrowseViewModel(container.serviceFor(sourceId), container.serviceFor(sourceId), novelMode, initialOrdering)
    }
    val filters by viewModel.filters.collectAsStateWithLifecycle()
    val selectedTop by viewModel.top.collectAsStateWithLifecycle()
    val selectedTheme by viewModel.theme.collectAsStateWithLifecycle()
    val selectedOrdering by viewModel.ordering.collectAsStateWithLifecycle()
    val list by viewModel.list.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()

    val topOptions = remember(filters.top) { listOf(FilterOption("全部", "")) + filters.top }
    val themeOptions = remember(filters.themes) { listOf(FilterOption("全部", "")) + filters.themes }
    val orderingOptions = remember(filters.ordering) {
        filters.ordering.ifEmpty {
            listOf(FilterOption("更新时间", "datetime_updated"), FilterOption("热度", "popular"))
        }
    }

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
            tabs = topOptions.map { it.name },
            selectedTabIndex = topOptions.indexOfFirst { it.value == selectedTop }.coerceAtLeast(0),
            onTabSelected = { viewModel.selectTop(topOptions[it].value) },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        )
        TabRow(
            tabs = themeOptions.map { it.name },
            selectedTabIndex = themeOptions.indexOfFirst { it.value == selectedTheme }.coerceAtLeast(0),
            onTabSelected = { viewModel.selectTheme(themeOptions[it].value) },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        )
        TabRow(
            tabs = orderingOptions.map { it.name },
            selectedTabIndex = orderingOptions.indexOfFirst { it.value == selectedOrdering }.coerceAtLeast(0),
            onTabSelected = { viewModel.selectOrdering(orderingOptions[it].value) },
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
                        onClick = {
                            if (novelMode) onNavigate(AppRoute.Novel(card.id))
                            else onNavigate(AppRoute.AlbumDetail(card.id, card.sourceId.key))
                        },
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

/** JMComic category/ranking pane with its own category and order tabs. */
@Composable
private fun JmBrowsePane(
    onNavigate: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
    initialCategory: String = "",
) {
    val container = appContainer()
    val sourceId = appSourceId()
    val initial = JmBrowseCategory.entries.firstOrNull { it.name == initialCategory } ?: JmBrowseCategory.All
    val viewModel = appViewModel(key = "jmbrowse:${sourceId.key}:${initial.name}") {
        JmBrowseViewModel(container.serviceFor(sourceId), initial)
    }
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val list by viewModel.list.collectAsStateWithLifecycle()
    val categories = JmBrowseCategory.entries.map { stringResource(it.labelRes) }
    val orders = JmBrowseOrder.entries.map { stringResource(it.labelRes) }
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
            tabs = categories,
            selectedTabIndex = filter.first.ordinal,
            onTabSelected = { viewModel.select(category = JmBrowseCategory.entries[it]) },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        )
        TabRow(
            tabs = orders,
            selectedTabIndex = filter.second.ordinal,
            onTabSelected = { viewModel.select(order = JmBrowseOrder.entries[it]) },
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

@Composable
fun CopyDiscoverScreen(
    titleRes: Int,
    initialOrdering: String = "datetime_updated",
    initialCategory: String = "",
    bottomPadding: Dp = 0.dp,
    onNavigate: (AppRoute) -> Unit,
    onBack: (() -> Unit)? = null,
    showCategoryKind: Boolean = true,
    showRankingAction: Boolean = true,
    showSettingsAction: Boolean = true,
) {
    var kind by rememberSaveable { mutableIntStateOf(0) }
    val sourceId = appSourceId()
    val scraperSource = sourceId in SourceId.scraper
    val novelMode = showCategoryKind && kind == 1 && sourceId != SourceId.Pica && !scraperSource

    ZeroPageFrame(
        title = stringResource(titleRes),
        onBack = onBack,
        bottomInset = bottomPadding,
        actions = {
            IconButton(onClick = { onNavigate(AppRoute.Search()) }) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Search.vector(),
                    contentDescription = stringResource(R.string.search),
                    tint = ZeroTheme.colors.content,
                )
            }
            if (showRankingAction && !scraperSource) {
                IconButton(onClick = { onNavigate(AppRoute.Ranking()) }) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.TopDownloads.vector(),
                        contentDescription = stringResource(R.string.ranking_title),
                        tint = ZeroTheme.colors.content,
                    )
                }
            }
            if (showSettingsAction) {
                IconButton(onClick = { onNavigate(AppRoute.AppSettings) }) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Settings.vector(),
                        contentDescription = stringResource(R.string.app_settings),
                        tint = ZeroTheme.colors.content,
                    )
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            SourceSwitcher(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            if (showCategoryKind && sourceId != SourceId.Pica && !scraperSource) {
                TabRow(
                    tabs = listOf("漫画", "轻小说"),
                    selectedTabIndex = kind,
                    onTabSelected = { kind = it },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }
            if (sourceId == SourceId.Pica) {
                PicaBrowsePane(
                    onNavigate = onNavigate,
                    modifier = Modifier.weight(1f),
                    bottomPadding = padding.calculateBottomPadding(),
                )
            } else if (scraperSource) {
                ExtraBrowsePane(
                    tabs = when (sourceId) {
                        SourceId.Baozimh -> BaozimhBrowseTabs
                        SourceId.Wnacg -> WnacgBrowseTabs
                        SourceId.Hipmh -> HipmhBrowseTabs
                        SourceId.Rouman -> RoumanBrowseTabs
                        SourceId.Kmoe -> KmoeBrowseTabs
                        SourceId.Kmh -> KmhBrowseTabs
                        SourceId.Mangacc -> MangaccBrowseTabs
                        SourceId.Mmero -> MmeroBrowseTabs
                        SourceId.Gmh -> GmhBrowseTabs
                        SourceId.Manga18 -> Manga18BrowseTabs
                        else -> AedexBrowseTabs
                    },
                    onNavigate = onNavigate,
                    modifier = Modifier.weight(1f),
                    bottomPadding = padding.calculateBottomPadding(),
                )
            } else if (sourceId == SourceId.Jm && !novelMode) {
                JmBrowsePane(
                    onNavigate = onNavigate,
                    modifier = Modifier.weight(1f),
                    bottomPadding = padding.calculateBottomPadding(),
                    initialCategory = initialCategory,
                )
            } else {
                BrowsePane(
                    novelMode = novelMode,
                    initialOrdering = if (sourceId == SourceId.Jm) "mr" else initialOrdering,
                    onNavigate = onNavigate,
                    modifier = Modifier.weight(1f),
                    bottomPadding = padding.calculateBottomPadding(),
                )
            }
        }
    }
}
