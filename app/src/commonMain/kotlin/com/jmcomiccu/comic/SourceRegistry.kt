package com.jmcomiccu.comic

import androidx.compose.runtime.Immutable

/** Features a source supports; pages can hide or disable entries that a source does not offer. */
@Immutable
data class SourceCapabilities(
    val login: Boolean = true,
    val favorites: Boolean = true,
    val favoriteFolders: Boolean = true,
    val comments: Boolean = true,
    val checkIn: Boolean = true,
    val notifications: Boolean = true,
    val tracking: Boolean = true,
    val officialArchive: Boolean = true,
    val copyFilters: Boolean = true,
    val novels: Boolean = true,
    val articles: Boolean = true,
    val creators: Boolean = true,
    /** True when the source rejects browsing without a signed-in session. */
    val loginRequired: Boolean = false,
    /** True when the source keeps a watch history on the server. */
    val cloudHistory: Boolean = true,
)

/** One registered source with its service and declared capabilities. */
class SourceEntry(
    val id: SourceId,
    val service: ComicService,
    val capabilities: SourceCapabilities,
)

/** Registry of the network sources; local comics are kept separately by LocalComicRepository. */
class SourceRegistry(entries: List<SourceEntry>) {
    private val byId: Map<SourceId, SourceEntry> = entries.associateBy { it.id }

    val sources: List<SourceEntry> = entries

    fun entry(id: SourceId): SourceEntry? = byId[id]

    fun service(id: SourceId): ComicService? = byId[id]?.service

    fun capabilities(id: SourceId): SourceCapabilities = byId[id]?.capabilities ?: SourceCapabilities()

    fun contains(id: SourceId): Boolean = id in byId
}
