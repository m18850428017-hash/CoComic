package com.jmcomiccu.data

import androidx.compose.runtime.Immutable
import com.jmcomiccu.comic.SourceId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Last read position of one album. */
@Immutable
@Serializable
data class ReadingRecord(
    val albumId: String,
    val title: String,
    val coverUrl: String,
    val author: String = "",
    val chapterId: String,
    /** Chapter number; null for single-chapter albums. */
    val chapterNumber: Int? = null,
    val chapterName: String? = null,
    /** Zero-based page index. */
    val page: Int = 0,
    val pageCount: Int = 0,
    val updatedAt: Long = 0L,
    val sourceId: SourceId = SourceId.Copy,
) {
    /** Composite key across sources. */
    val uid: String get() = sourceId.albumKey(albumId)
}

/** Reading history on this device, newest first. */
class ReadingHistoryRepository(
    private val store: TextStore,
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
    private val limit: Int = DefaultLimit,
) {
    private val mutable = MutableStateFlow(decode(store.read()))

    val records: StateFlow<List<ReadingRecord>> = mutable.asStateFlow()

    /** Last position in [albumId] of [sourceId], if any. */
    fun progress(albumId: String, sourceId: SourceId = SourceId.Copy): ReadingRecord? =
        mutable.value.firstOrNull { it.albumId == albumId && it.sourceId == sourceId }

    /** Stores [record] as the newest entry, replacing the older entry of the same album of the same source. */
    fun record(record: ReadingRecord) = write { records ->
        (listOf(record.copy(updatedAt = clock())) + records.filterNot { it.uid == record.uid }).take(limit)
    }

    /**
     * Adds [incoming] records: an album keeps the newer of its two records.
     * Returns the number of albums that were not in the history before.
     */
    fun merge(incoming: List<ReadingRecord>): Int {
        var added = 0
        write { records ->
            val known = records.map { it.uid }.toSet()
            added = incoming.map { it.uid }.distinct().count { uid ->
                val record = incoming.first { it.uid == uid }
                record.albumId.isNotBlank() && uid !in known
            }
            (records + incoming.filter { it.albumId.isNotBlank() })
                .groupBy { it.uid }
                .map { (_, entries) -> entries.maxBy { it.updatedAt } }
                .sortedByDescending { it.updatedAt }
                .take(limit)
        }
        return added
    }

    fun remove(albumId: String, sourceId: SourceId = SourceId.Copy) =
        write { records -> records.filterNot { it.albumId == albumId && it.sourceId == sourceId } }

    fun clear() = write { emptyList() }

    private fun write(transform: (List<ReadingRecord>) -> List<ReadingRecord>) {
        mutable.update(transform)
        store.write(JsonFormat.encodeToString(Serializer, mutable.value))
    }

    private fun decode(text: String?): List<ReadingRecord> =
        text?.let { runCatching { JsonFormat.decodeFromString(Serializer, it) }.getOrNull() }
            .orEmpty()
            .map { record ->
                // Local comics used the CopyManga default before sources existed; migrate them to Local.
                if (record.albumId.startsWith("local:")) record.copy(sourceId = SourceId.Local) else record
            }

    private companion object {
        const val DefaultLimit = 300
        val Serializer = ListSerializer(ReadingRecord.serializer())
        val JsonFormat = Json { ignoreUnknownKeys = true }
    }
}
