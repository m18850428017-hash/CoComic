package com.jmcomiccu.feature.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.ComicDetail
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.HanText
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.SourceId
import com.jmcomiccu.core.AppContainer
import com.jmcomiccu.data.ReadingRecord
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.comic.sourceDisplayName
import com.jmcomiccu.navigation.AppRoute
import com.zeroui.kit.compat.stringResource
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Search other sources for the same title and manage the linked album, shelf replacement and progress sync. */
@Composable
internal fun RelatedComicSheet(
    sourceId: SourceId,
    albumId: String,
    title: String,
    currentDetail: ComicDetail?,
    onDismiss: () -> Unit,
    onNavigate: (String, String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val container = appContainer()
    val scope = rememberCoroutineScope()
    val links by container.comicLinks.links.collectAsStateWithLifecycle()
    val shelf by container.bookshelf.shelf.collectAsStateWithLifecycle()
    val binding = links.firstOrNull { it.sourceId == sourceId && it.albumId == albumId }
    var showSearch by remember { mutableStateOf(binding == null) }
    var searchKey by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<ComicCard>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }

    val hint = stringResource(R.string.related_comic_hint)
    val searchingText = stringResource(R.string.related_comic_searching)
    val emptyText = stringResource(R.string.related_comic_empty)
    val failedText = stringResource(R.string.related_comic_failed)
    val linkedText = stringResource(R.string.related_comic_bound)
    val currentText = stringResource(R.string.related_comic_current)
    val targetText = stringResource(R.string.related_comic_target)
    val viewText = stringResource(R.string.related_comic_view_source)
    val replaceText = stringResource(R.string.related_comic_replace_shelf)
    val changeText = stringResource(R.string.related_comic_change)
    val unbindText = stringResource(R.string.related_comic_unbind)
    val missingText = stringResource(R.string.related_comic_shelf_missing)
    val replacedText = stringResource(R.string.related_comic_replaced_success)

    LaunchedEffect(showSearch, searchKey) {
        if (!showSearch) return@LaunchedEffect
        searching = true
        searchError = null
        candidates = emptyList()
        try {
            candidates = searchSameTitle(container, sourceId, albumId, title)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            searchError = error.message
        }
        searching = false
    }

    ManagedBottomSheet(onDismiss = onDismiss, title = stringResource(R.string.related_comic)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
        ) {
            ListSection(title = currentText) {
                ListRow(
                    title = title,
                    summary = sourceDisplayName(sourceId),
                )
            }
            binding?.let { link ->
                ListSection(title = targetText) {
                    ListRow(
                        title = link.targetTitle,
                        summary = buildString {
                            append(sourceDisplayName(link.targetSourceId))
                            if (link.targetAuthor.isNotBlank()) append(" · ").append(link.targetAuthor)
                            append(" · ").append(linkedText)
                        },
                        onClick = { onNavigate(link.targetAlbumId, link.targetSourceId.key) },
                    )
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        TextButton(
                            text = viewText,
                            onClick = { onNavigate(link.targetAlbumId, link.targetSourceId.key) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val onShelf = shelf.album(link.targetAlbumId, link.targetSourceId) != null
                        if (onShelf) {
                            ListRow(
                                title = stringResource(R.string.related_comic_replaced),
                                summary = stringResource(R.string.related_comic_replaced_success),
                                enabled = false,
                                onClick = {},
                            )
                        } else {
                            ListRow(
                                title = replaceText,
                                summary = if (shelf.album(albumId, sourceId) == null) missingText else null,
                                enabled = !busy && shelf.album(albumId, sourceId) != null,
                                onClick = {
                                    if (!busy) {
                                        busy = true
                                        scope.launch {
                                            val replaced = replaceShelfAndSyncProgress(container, sourceId, albumId, currentDetail, link)
                                            busy = false
                                            if (replaced) onMessage(replacedText) else onMessage(missingText)
                                        }
                                    }
                                },
                            )
                        }
                        ListRow(
                            title = changeText,
                            enabled = !busy,
                            onClick = {
                                showSearch = true
                                searchKey++
                            },
                        )
                        ListRow(
                            title = unbindText,
                            enabled = !busy,
                            onClick = {
                                container.comicLinks.unlink(sourceId, albumId)
                                showSearch = true
                                searchKey++
                            },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (showSearch) {
                Text(
                    text = hint,
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
                when {
                    searching -> LoadingIndicator(modifier = Modifier.padding(24.dp))
                    searchError != null || candidates.isEmpty() -> {
                        Text(
                            text = searchError ?: emptyText,
                            style = ZeroTheme.typography.body,
                            color = ZeroTheme.colors.contentMuted,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp),
                        )
                        if (searchError != null) {
                            TextButton(text = failedText, onClick = { searchKey++ })
                        }
                    }
                    else -> ListSection(title = stringResource(R.string.related_comic_title)) {
                        candidates.take(40).forEach { candidate ->
                            ListRow(
                                title = candidate.title,
                                summary = buildString {
                                    append(sourceDisplayName(candidate.sourceId))
                                    if (candidate.author.isNotBlank()) append(" · ").append(candidate.author)
                                },
                                onClick = {
                                    container.comicLinks.link(sourceId, albumId, title, candidate)
                                    showSearch = false
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

private suspend fun searchSameTitle(
    container: AppContainer,
    sourceId: SourceId,
    albumId: String,
    title: String,
): List<ComicCard> = coroutineScope {
    val normalized = HanText.normalizeTitle(title)
    if (normalized.isEmpty()) return@coroutineScope emptyList()
    val queries = listOf(title.trim(), HanText.toSimplified(title.trim())).filter { it.isNotBlank() }.distinct()
    val tasks = SourceId.network.filter { it != sourceId }.mapNotNull { id ->
        val entry = container.registry.entry(id) ?: return@mapNotNull null
        if (entry.capabilities.loginRequired && container.accountFor(id).account.value == null) return@mapNotNull null
        val service = entry.service as? ComicSource ?: return@mapNotNull null
        async {
            val found = linkedMapOf<String, ComicCard>()
            for (query in queries) {
                val outcome = try {
                    service.search(query, "", 1)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Outcome.Err(error.message.orEmpty())
                }
                if (outcome is Outcome.Ok) {
                    outcome.value.comics.forEach { card ->
                        if (HanText.normalizeTitle(card.title) == normalized && !(id == sourceId && card.id == albumId)) {
                            val fixed = if (card.sourceId == id) card else card.copy(sourceId = id)
                            found[fixed.uid] = fixed
                        }
                    }
                }
                if (found.isNotEmpty()) break
            }
            found.values.toList()
        }
    }
    tasks.awaitAll().flatten().distinctBy { it.uid }.sortedBy { SourceId.network.indexOf(it.sourceId) }
}

private suspend fun replaceShelfAndSyncProgress(
    container: AppContainer,
    sourceId: SourceId,
    albumId: String,
    currentDetail: ComicDetail?,
    link: com.jmcomiccu.data.ComicLink,
): Boolean {
    val currentShelf = container.bookshelf.shelf.value.album(albumId, sourceId) ?: return false
    val targetDetail = when (val outcome = container.serviceFor(link.targetSourceId).detail(link.targetAlbumId)) {
        is Outcome.Ok -> outcome.value
        is Outcome.Err -> return false
    }
    container.bookshelf.add(targetDetail, currentShelf.group)
    container.bookshelf.remove(albumId, sourceId)
    val progress = container.history.progress(albumId, sourceId)
    if (progress != null) {
        val currentChapters = currentDetail?.chapters.orEmpty()
        val index = currentChapters.indexOfFirst { it.id == progress.chapterId }
        val chapter = targetDetail.chapters.getOrNull(index)
            ?: targetDetail.chapters.firstOrNull { it.number == progress.chapterNumber }
            ?: targetDetail.chapters.firstOrNull()
        if (chapter != null) {
            container.history.record(
                ReadingRecord(
                    albumId = targetDetail.id,
                    title = targetDetail.title,
                    coverUrl = targetDetail.coverUrl,
                    author = targetDetail.authors.firstOrNull().orEmpty(),
                    chapterId = chapter.id,
                    chapterNumber = chapter.number,
                    chapterName = chapter.name,
                    page = progress.page,
                    pageCount = progress.pageCount,
                    sourceId = targetDetail.sourceId,
                ),
            )
        }
    }
    return true
}
