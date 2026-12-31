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

    @SerialName("pica")
    Pica("pica"),

    @SerialName("baozimh")
    Baozimh("baozimh"),

    @SerialName("wnacg")
    Wnacg("wnacg"),

    @SerialName("hipmh")
    Hipmh("hipmh"),

    @SerialName("rouman")
    Rouman("rouman"),

    @SerialName("kmoe")
    Kmoe("kmoe"),

    @SerialName("kmh")
    Kmh("kmh"),

    @SerialName("mangacc")
    Mangacc("mangacc"),

    @SerialName("mmero")
    Mmero("mmero"),

    @SerialName("gmh")
    Gmh("gmh"),

    @SerialName("manga18")
    Manga18("manga18"),

    @SerialName("aedex")
    Aedex("aedex"),

    @SerialName("local")
    Local("local");

    /** Composite key of an album, chapter list or any source-owned record. */
    fun albumKey(albumId: String): String = "$key:$albumId"

    fun chapterKey(chapterId: String): String = "$key:$chapterId"

    companion object {
        /** Network sources offered by the source switcher, in default order. */
        val network: List<SourceId> = listOf(Copy, Jm, Pica, Baozimh, Wnacg, Hipmh, Rouman, Kmoe, Kmh, Mangacc, Mmero, Gmh, Manga18, Aedex)

        /** Scraper sources without account features. */
        val scraper: List<SourceId> = listOf(Baozimh, Wnacg, Hipmh, Rouman, Kmoe, Kmh, Mangacc, Mmero, Gmh, Manga18, Aedex)

        fun fromKey(key: String?): SourceId? = entries.firstOrNull { it.key == key }

        /** Parses a stored or route value; unknown values fall back to the default CopyManga source. */
        fun parse(value: String?): SourceId = fromKey(value?.trim()) ?: Copy
    }
}
