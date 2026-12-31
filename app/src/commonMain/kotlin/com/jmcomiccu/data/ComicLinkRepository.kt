package com.jmcomiccu.data

import androidx.compose.runtime.Immutable
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.comic.SourceId
import com.jmcomiccu.platform.platformCurrentTimeMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A manual link from one album to a same-title album in another source. */
@Immutable
@Serializable
data class ComicLink(
    val sourceId: SourceId,
    val albumId: String,
    val title: String,
    val targetSourceId: SourceId,
    val targetAlbumId: String,
    val targetTitle: String,
    val targetAuthor: String = "",
    val targetCover: String = "",
    val createdAt: Long = 0L,
) {
    val uid: String get() = sourceId.albumKey(albumId)
    val targetUid: String get() = targetSourceId.albumKey(targetAlbumId)
}

/** Local persistent map of related comics, keyed by the current album uid. */
class ComicLinkRepository(
    private val store: TextStore,
    private val clock: () -> Long = { platformCurrentTimeMillis() },
) {
    private val mutable = MutableStateFlow(decode(store.read()))
    val links: StateFlow<List<ComicLink>> = mutable.asStateFlow()

    fun find(sourceId: SourceId, albumId: String): ComicLink? =
        mutable.value.firstOrNull { it.sourceId == sourceId && it.albumId == albumId }

    fun link(
        sourceId: SourceId,
        albumId: String,
        title: String,
        target: ComicCard,
        targetAuthor: String = target.author,
        targetCover: String = target.coverUrl,
    ) {
        if (target.sourceId == sourceId && target.id == albumId) return
        val item = ComicLink(
            sourceId = sourceId,
            albumId = albumId,
            title = title,
            targetSourceId = target.sourceId,
            targetAlbumId = target.id,
            targetTitle = target.title,
            targetAuthor = targetAuthor.ifBlank { target.author },
            targetCover = targetCover.ifBlank { target.coverUrl },
            createdAt = clock(),
        )
        write { listOf(item) + it.filterNot { link -> link.uid == item.uid } }
    }

    fun unlink(sourceId: SourceId, albumId: String) {
        write { links -> links.filterNot { it.sourceId == sourceId && it.albumId == albumId } }
    }

    private fun write(transform: (List<ComicLink>) -> List<ComicLink>) {
        val next = transform(mutable.value)
        mutable.value = next
        store.write(JsonFormat.encodeToString(Serializer, next))
    }

    private fun decode(text: String?): List<ComicLink> =
        text?.let { runCatching { JsonFormat.decodeFromString(Serializer, it) }.getOrNull() }.orEmpty()

    private companion object {
        val Serializer = ListSerializer(ComicLink.serializer())
        val JsonFormat = Json { ignoreUnknownKeys = true }
    }
}
