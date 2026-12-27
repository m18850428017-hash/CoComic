package com.jmcomiccu.data.shelf

import androidx.compose.runtime.Immutable
import com.jmcomiccu.comic.NovelInfo
import com.jmcomiccu.data.TextStore
import com.jmcomiccu.platform.platformCurrentTimeMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Immutable
@Serializable
data class ShelfNovel(
    val id: String,
    val title: String,
    val author: String = "",
    val coverUrl: String? = null,
    val lastChapterId: String = "",
    val lastChapterTitle: String = "",
    val addedAt: Long = 0L,
)

@Immutable
@Serializable
data class NovelBookshelf(
    val novels: List<ShelfNovel> = emptyList(),
)

/** Local light-novel bookshelf stored on this device. */
class NovelShelfRepository(
    private val store: TextStore,
    private val clock: () -> Long = { platformCurrentTimeMillis() },
) {
    private val format = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(decode(store.read()))

    val shelf: StateFlow<NovelBookshelf> = state.asStateFlow()

    fun contains(id: String): Boolean = state.value.novels.any { it.id == id }

    fun add(novel: NovelInfo) {
        val current = state.value
        val firstChapter = novel.chapters.firstOrNull()
        val existing = current.novels.firstOrNull { it.id == novel.id }
        val entry = ShelfNovel(
            id = novel.id,
            title = novel.title,
            author = novel.author,
            coverUrl = novel.coverUrl,
            lastChapterId = existing?.lastChapterId?.takeIf { it.isNotBlank() } ?: firstChapter?.id.orEmpty(),
            lastChapterTitle = existing?.lastChapterTitle?.takeIf { it.isNotBlank() } ?: firstChapter?.title.orEmpty(),
            addedAt = existing?.addedAt ?: clock(),
        )
        val next = if (existing != null) current.novels.map { if (it.id == novel.id) entry else it } else current.novels + entry
        update(NovelBookshelf(next))
    }

    fun remove(id: String) {
        val next = state.value.novels.filterNot { it.id == id }
        if (next.size != state.value.novels.size) update(NovelBookshelf(next))
    }

    fun updateProgress(novelId: String, chapterId: String, chapterTitle: String) {
        val current = state.value
        if (current.novels.none { it.id == novelId }) return
        update(NovelBookshelf(current.novels.map {
            if (it.id == novelId) it.copy(lastChapterId = chapterId, lastChapterTitle = chapterTitle) else it
        }))
    }

    private fun update(value: NovelBookshelf) {
        state.value = value
        store.write(if (value.novels.isEmpty()) null else runCatching { format.encodeToString(value) }.getOrNull())
    }

    private fun decode(text: String?): NovelBookshelf =
        text?.let { runCatching { format.decodeFromString<NovelBookshelf>(it) }.getOrNull() } ?: NovelBookshelf()
}
