package com.jmcomiccu.comic

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Identifier of a comic source. Persisted values keep their historical names. */
@Serializable
enum class SourceId(val key: String) {
    @SerialName("copy")
    Copy("copy"),

    @SerialName("jm")
    Jm("jm"),

    @SerialName("local")
    Local("local");

    /** Composite key of an album, chapter list or any source-owned record. */
    fun albumKey(albumId: String): String = "$key:$albumId"

    fun chapterKey(chapterId: String): String = "$key:$chapterId"

    companion object {
        /** Network sources offered by the source switcher, in default order. */
        val network: List<SourceId> = listOf(Copy, Jm)

        fun fromKey(key: String?): SourceId? = entries.firstOrNull { it.key == key }

        /** Parses a stored or route value; unknown values fall back to the default CopyManga source. */
        fun parse(value: String?): SourceId = fromKey(value?.trim()) ?: Copy
    }
}
