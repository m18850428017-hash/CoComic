package com.jmcomiccu.feature.reader

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.comic.ComicChapter
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.ReaderChapter
import com.jmcomiccu.comic.ReaderPage
import com.jmcomiccu.comic.SourceId
import com.jmcomiccu.data.feed.TasteRepository
import com.jmcomiccu.data.feed.readingEngagement
import com.jmcomiccu.data.ReadingHistoryRepository
import com.jmcomiccu.data.ReadingRecord
import com.jmcomiccu.data.download.DownloadStatus
import com.jmcomiccu.data.download.OfflineLibrary
import com.jmcomiccu.data.local.LocalComicRepository
import com.jmcomiccu.data.stats.AlbumRef
import com.jmcomiccu.data.stats.ReadingClock
import com.jmcomiccu.data.stats.ReadingTimeRepository
import com.jmcomiccu.data.together.ReadingSpot
import kotlinx.coroutines.delay
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One chapter of the continuous reader stream. */
@Immutable
data class ReaderSection(
    val chapterId: String,
    val pages: List<ReaderPage>,
)

/** State of the reader. */
@Immutable
data class ReaderUiState(
    val title: String = "",
    val chapters: List<ComicChapter> = emptyList(),
    /** Chapter explicitly opened by the user; the first section of the stream. */
    val chapterId: String,
    val pages: List<ReaderPage> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    /** Loaded sections, in reading order; contains at least the visible chapter and one preloaded chapter ahead. */
    val sections: List<ReaderSection> = emptyList(),
    /** Chapter currently visible on screen. */
    val visibleChapterId: String = chapterId,
    val continuousReading: Boolean = false,
    val nextLoading: Boolean = false,
    val nextError: String? = null,
) {
    val chapterIndex: Int get() = chapters.indexOfFirst { it.id == chapterId }

    /** Opened chapter; null for single-chapter albums. */
    val chapter: ComicChapter? get() = chapters.getOrNull(chapterIndex)?.takeIf { chapters.size > 1 }
    val visibleChapterIndex: Int get() = chapters.indexOfFirst { it.id == visibleChapterId }
    val visibleChapter: ComicChapter? get() = chapters.getOrNull(visibleChapterIndex)?.takeIf { chapters.size > 1 }
    val previous: ComicChapter? get() = visibleChapterIndex.takeIf { it > 0 }?.let { chapters[it - 1] }
    val next: ComicChapter? get() = visibleChapterIndex.takeIf { it >= 0 }?.let { chapters.getOrNull(it + 1) }
    val visibleSection: ReaderSection? get() = sections.firstOrNull { it.chapterId == visibleChapterId }
    val visiblePages: List<ReaderPage> get() = visibleSection?.pages ?: pages
}

/** Album fields used by the reader and the history. */
private data class AlbumInfo(
    val title: String,
    val coverUrl: String,
    val author: String,
    val chapters: List<ComicChapter>,
)

/**
 * Loads the pages of a chapter and the chapter list of its album, keeps the reading position and,
 * when continuous reading is enabled, appends the following chapters to one seamless stream.
 * Downloaded chapters are read from [offline]; the album falls back to its download record when offline.
 */
@OptIn(FlowPreview::class)
class ReaderViewModel(
    private val comics: ComicSource,
    private val history: ReadingHistoryRepository,
    private val offline: OfflineLibrary,
    private val albumId: String,
    chapterId: String,
    private val taste: TasteRepository? = null,
    private val readingTime: ReadingTimeRepository? = null,
    private val readingClock: ReadingClock = ReadingClock(),
    private val localComics: LocalComicRepository? = null,
    private val sourceId: SourceId = SourceId.Copy,
) : ViewModel() {
    private val state = MutableStateFlow(ReaderUiState(chapterId = chapterId))
    private val position = MutableStateFlow<ReadingSpot?>(
        history.progress(albumId, sourceId)
            ?.takeIf { it.chapterId == chapterId }
            ?.let { ReadingSpot(chapterId, it.page) },
    )
    private var album: AlbumInfo? = null
    private var pagesJob: Job? = null
    private var appendJob: Job? = null
    private var appendTarget: String? = null
    private var generation = 0
    private var pendingMillis = 0L
    private var pendingPages = 0
    private var sessionCounted = false
    private var readMillis = 0L
    private var furthest = 0.0
    private var reportedEngagement = 0.0

    val uiState: StateFlow<ReaderUiState> = state.asStateFlow()

    /** Visible page; null until one has been shown. */
    val spot: StateFlow<ReadingSpot?> = position.asStateFlow()

    init {
        viewModelScope.launch {
            val info = loadAlbum() ?: return@launch
            album = info
            state.update { it.copy(title = info.title, chapters = info.chapters) }
            position.value?.let(::save)
            appendNextFor(state.value.visibleChapterId)
        }
        viewModelScope.launch {
            position.filterNotNull().debounce(SaveDelayMillis).collect(::save)
        }
        if (readingTime != null || taste != null) {
            viewModelScope.launch {
                while (true) {
                    delay(TimeFlushMillis)
                    flushTime()
                }
            }
        }
        loadPages(chapterId)
    }

    /** Page to show first for [chapterId]: the last visible page of it, or the first page. */
    fun startPage(chapterId: String): Int = position.value?.takeIf { it.chapterId == chapterId }?.page ?: 0

    /** Enables or disables appending following chapters to the current stream. */
    fun setContinuousReading(enabled: Boolean) {
        val current = state.value
        if (current.continuousReading == enabled) {
            if (enabled) appendNextFor(current.visibleChapterId)
            return
        }
        state.update { it.copy(continuousReading = enabled, nextError = if (enabled) it.nextError else null) }
        if (enabled) appendNextFor(state.value.visibleChapterId)
    }

    /** Records the visible page of [chapterId] and lets the stream grow when a new chapter is reached. */
    fun onPageVisible(chapterId: String, page: Int) {
        val current = state.value
        if (current.sections.isNotEmpty()) {
            if (current.sections.none { it.chapterId == chapterId }) return
        } else if (chapterId != current.chapterId) {
            return
        }
        val previous = position.value
        if (previous != null && (previous.chapterId != chapterId || previous.page != page)) {
            pendingPages++
            readingClock.activity()
        }
        position.value = ReadingSpot(chapterId, page)
        if (current.visibleChapterId != chapterId) {
            val pages = current.sections.firstOrNull { it.chapterId == chapterId }?.pages ?: current.pages
            state.update { cur ->
                if (cur.visibleChapterId == chapterId) cur else cur.copy(visibleChapterId = chapterId, pages = pages)
            }
        }
        if (state.value.continuousReading) appendNextFor(chapterId)
    }

    /** Starts counting reading time while the reader is on screen. */
    fun onResume() = readingClock.resume()

    /** Stops counting reading time and stores what was counted. */
    fun onPause() {
        readingClock.pause()
        flushTime()
    }

    /** Keeps the reading time running after a touch or an automatic scroll step. */
    fun onActivity() = readingClock.activity()

    /** Switches to another chapter of the album. */
    fun openChapter(chapterId: String) {
        val snap = state.value
        if (chapterId == snap.chapterId && snap.visibleChapterId == chapterId && snap.sections.isNotEmpty()) return
        appendJob?.cancel()
        appendTarget = null
        state.update {
            it.copy(
                chapterId = chapterId,
                visibleChapterId = chapterId,
                pages = emptyList(),
                sections = emptyList(),
                loading = true,
                error = null,
                nextLoading = false,
                nextError = null,
            )
        }
        position.value = ReadingSpot(chapterId, 0)
        loadPages(chapterId)
    }

    /** Switches to the chapter of [spot] and shows its page first. */
    fun openAt(spot: ReadingSpot) {
        val snap = state.value
        if (spot.chapterId == snap.chapterId && snap.visibleChapterId == spot.chapterId) return
        openChapter(spot.chapterId)
        position.value = spot
    }

    /** Loads the current chapter again after an error. */
    fun retry() {
        val snap = state.value
        appendJob?.cancel()
        appendTarget = null
        state.update {
            it.copy(
                loading = true,
                error = null,
                sections = emptyList(),
                pages = emptyList(),
                nextLoading = false,
                nextError = null,
            )
        }
        loadPages(snap.chapterId)
    }

    /** Retries loading the following chapter after a continuation error. */
    fun retryContinuation() {
        state.update { it.copy(nextError = null) }
        appendNextFor(state.value.visibleChapterId)
    }

    override fun onCleared() {
        position.value?.let(::save)
        readingClock.pause()
        flushTime()
    }

    private fun flushTime() {
        val drained = readingClock.drain()
        pendingMillis += drained
        readMillis += drained
        reportEngagement()
        val repository = readingTime ?: return
        val album = album ?: return
        if (pendingMillis < MinFlushMillis && pendingPages == 0) return
        repository.add(
            album = AlbumRef(statsAlbumKey(), album.title, album.coverUrl, album.author),
            millis = pendingMillis,
            pages = pendingPages,
            newSession = !sessionCounted,
        )
        sessionCounted = true
        pendingMillis = 0L
        pendingPages = 0
    }

    /** Sends the growth of [readingEngagement] since the last report to the taste profile. */
    private fun reportEngagement() {
        val taste = taste ?: return
        val current = state.value
        val spot = position.value
        val section = spot?.let { s -> current.sections.firstOrNull { it.chapterId == s.chapterId } }
        val pageCount = section?.pages?.size ?: current.pages.size
        val page = spot?.takeIf { it.chapterId == (section?.chapterId ?: current.chapterId) }?.page ?: 0
        if (pageCount > 0) furthest = maxOf(furthest, (page + 1).toDouble() / pageCount)
        val target = readingEngagement(readMillis, furthest)
        if (target - reportedEngagement < MinEngagementStep) return
        taste.engaged(albumId, target - reportedEngagement)
        reportedEngagement = target
    }

    private fun save(at: ReadingSpot) {
        val album = album ?: return
        val chapters = album.chapters
        val chapter = chapters.firstOrNull { it.id == at.chapterId }
        val current = state.value
        val pageCount = current.sections.firstOrNull { it.chapterId == at.chapterId }?.pages?.size
            ?: current.pages.takeIf { current.visibleChapterId == at.chapterId || current.chapterId == at.chapterId }?.size
            ?: 0
        history.record(
            ReadingRecord(
                albumId = albumId,
                title = album.title,
                coverUrl = album.coverUrl,
                author = album.author,
                chapterId = at.chapterId,
                chapterNumber = chapter?.number?.takeIf { chapters.size > 1 },
                chapterName = chapter?.name?.takeIf { chapters.size > 1 },
                page = at.page,
                pageCount = pageCount,
                sourceId = sourceId,
            ),
        )
    }

    private suspend fun fetchChapter(chapterId: String): Outcome<ReaderChapter> {
        if (chapterId.startsWith("local:")) {
            val chapter = localComics?.readerChapter(chapterId)
            return if (chapter != null) Outcome.Ok(chapter) else Outcome.Err("本地漫画不存在或已被删除")
        }
        return offline.offlineChapter(chapterId, sourceId)?.let { Outcome.Ok(it) } ?: comics.chapter(chapterId)
    }

    private fun loadPages(chapterId: String) {
        pagesJob?.cancel()
        appendJob?.cancel()
        appendTarget = null
        val gen = ++generation
        pagesJob = viewModelScope.launch {
            val outcome = fetchChapter(chapterId)
            if (gen != generation) return@launch
            state.update { current ->
                if (current.chapterId != chapterId) return@update current
                when (outcome) {
                    is Outcome.Ok -> {
                        val pages = outcome.value.pages
                        current.copy(
                            pages = pages,
                            loading = false,
                            error = null,
                            sections = listOf(ReaderSection(chapterId, pages)),
                            visibleChapterId = chapterId,
                            nextLoading = false,
                            nextError = null,
                        )
                    }
                    is Outcome.Err -> current.copy(
                        pages = emptyList(),
                        sections = emptyList(),
                        loading = false,
                        error = outcome.message,
                        nextLoading = false,
                    )
                }
            }
            if (gen == generation && state.value.continuousReading) {
                appendNextFor(state.value.visibleChapterId)
            }
        }
    }

    /** Appends the chapter after the last loaded section while the visible chapter is that last section. */
    private fun appendNextFor(visibleChapterId: String) {
        val snap = state.value
        if (!snap.continuousReading || snap.loading) return
        val sections = snap.sections
        val lastSection = sections.lastOrNull() ?: return
        val chapters = snap.chapters
        if (chapters.size <= 1) return
        val lastIndex = chapters.indexOfFirst { it.id == lastSection.chapterId }
        val visibleIndex = chapters.indexOfFirst { it.id == visibleChapterId }
        if (lastIndex < 0 || visibleIndex < 0) return
        // Already at least one full chapter ahead of the visible chapter.
        if (lastIndex > visibleIndex) return
        val nextChapter = chapters.getOrNull(lastIndex + 1) ?: return
        if (sections.any { it.chapterId == nextChapter.id }) return
        if (appendJob?.isActive == true && appendTarget == nextChapter.id) return
        appendJob?.cancel()
        appendTarget = nextChapter.id
        val gen = generation
        state.update { it.copy(nextLoading = true, nextError = null) }
        appendJob = viewModelScope.launch {
            val outcome = fetchChapter(nextChapter.id)
            if (gen != generation) return@launch
            when (outcome) {
                is Outcome.Ok -> state.update { cur ->
                    if (gen != generation || !cur.continuousReading) {
                        cur.copy(nextLoading = false)
                    } else if (cur.sections.any { it.chapterId == nextChapter.id }) {
                        cur.copy(nextLoading = false, nextError = null)
                    } else {
                        cur.copy(
                            sections = cur.sections + ReaderSection(nextChapter.id, outcome.value.pages),
                            nextLoading = false,
                            nextError = null,
                        )
                    }
                }
                is Outcome.Err -> state.update { cur ->
                    if (gen != generation) cur else cur.copy(nextLoading = false, nextError = outcome.message)
                }
            }
            if (appendTarget == nextChapter.id) appendTarget = null
        }
    }

    private suspend fun loadAlbum(): AlbumInfo? {
        if (albumId.startsWith("local:")) {
            val comic = localComics?.comic(albumId.removePrefix("local:"))
            if (comic != null) return AlbumInfo(comic.title, "", "", emptyList())
        }
        val online = comics.detail(albumId) as? Outcome.Ok
        if (online != null) {
            val detail = online.value
            return AlbumInfo(detail.title, detail.coverUrl, detail.authors.firstOrNull().orEmpty(), detail.chapters)
        }
        val stored = offline.album(albumId, sourceId) ?: return null
        val chapters = if (stored.multiChapter) {
            stored.chapters
                .filter { it.status == DownloadStatus.Done }
                .map { ComicChapter(it.chapterId, it.number, it.name) }
        } else {
            emptyList()
        }
        return AlbumInfo(stored.title, stored.coverUrl, stored.author, chapters)
    }

    /** CopyManga keeps historical album keys so older reading time stays attached; other sources are prefixed. */
    private fun statsAlbumKey(): String =
        if (sourceId == SourceId.Copy || sourceId == SourceId.Local) albumId else sourceId.albumKey(albumId)

    private companion object {
        const val SaveDelayMillis = 600L
        const val TimeFlushMillis = 15_000L
        const val MinFlushMillis = 1_000L
        const val MinEngagementStep = 0.1
    }
}
