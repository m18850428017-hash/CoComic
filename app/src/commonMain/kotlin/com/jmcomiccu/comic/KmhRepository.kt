package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** K漫画 browse tabs. */
val KmhBrowseTabs: List<Pair<String, String>> = listOf(
    "首页" to "/home",
    "完结" to "/complete",
    "分类" to "/category",
    "周榜" to "/weekly",
)

/** K漫画 (kmh001.com), a Next.js SSR site whose flight payload carries chapter and page data. */
class KmhRepository(
    private val blockedWords: () -> List<String> = { emptyList() },
) : ScraperComicService() {
    val sourceId: SourceId = SourceId.Kmh
    private val base = "https://kmh001.com"
    private val http get() = ScraperHttp
    private val detailCache = TimedLruCache<String, ComicDetail>(32, 5 * 60_000L)
    private val chapterCache = TimedLruCache<String, ReaderChapter>(24, 3 * 60_000L)
    private val headers = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Referer" to "$base/",
        "Accept-Language" to "zh-CN,zh;q=0.9",
    )

    init {
        ExtraImageHosts.remember(SourceId.Kmh, "https://img.kmh.pics/")
        ExtraImageHosts.remember(SourceId.Kmh, "https://img.nnpic.xyz/")
        ExtraImageHosts.remember(SourceId.Kmh, "https://www.jjmhw5.top/")
        ExtraImageHosts.rememberReferer(SourceId.Kmh, base)
    }

    private fun blocked(card: ComicCard): Boolean {
        val words = blockedWords()
        return words.any { it.isNotBlank() && (card.title.contains(it, true) || card.author.contains(it, true)) }
    }

    private suspend fun fetch(path: String, tag: String): String {
        val res = http.getResilient("$base$path", headers = headers, tag = tag, attempts = 4)
        if (!res.ok) throw Exception("页面请求失败（${res.status}）")
        return res.body
    }

    private fun jsonString(value: String): String = try {
        (CopyMangaJson.parse("\"$value\"") as? JsonPrimitive)?.content ?: value
    } catch (_: Exception) {
        value
    }

    private fun parseCards(html: String): List<ComicCard> {
        val rsc = decodeRscText(html)
        val hrefRegex = Regex(""""href":"/comic/([0-9a-f]{24})"""")
        val matches = hrefRegex.findAll(rsc).toList()
        val cards = mutableListOf<ComicCard>()
        matches.forEachIndexed { index, match ->
            val id = match.groupValues[1]
            val end = if (index + 1 < matches.size) matches[index + 1].range.first else minOf(rsc.length, match.range.last + 4000)
            val segment = rsc.substring(match.range.first, end)
            val cover = Regex(""""src":"(https?://[^"]+)"""").find(segment)?.groupValues?.get(1) ?: return@forEachIndexed
            if (!cover.contains("img.kmh.pics") && !cover.contains("kmh")) return@forEachIndexed
            val title = Regex(""""h3"[^}]*?"children":"((?:[^"\\]|\\.)*)"""").find(segment)?.groupValues?.get(1)?.let(::jsonString).orEmpty().ifBlank { id }
            ExtraImageHosts.remember(SourceId.Kmh, cover)
            cards.add(ComicCard(id = id, title = title, author = "", coverUrl = cover, sourceId = SourceId.Kmh))
        }
        return cards.distinctBy { it.id }.filterNot(::blocked)
    }

    override suspend fun homeSections(): Outcome<List<HomeSection>> = runCatchingSource {
        val cards = parseCards(fetch("/home", "kmh-home"))
        listOf(HomeSection("home", "首页", cards, HomePromoteSection("home", "首页", "home", "kmh", null, emptyList(), emptyMap())))
    }

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val rawCategory = category.trim().takeUnless { it.isBlank() || it == "0" } ?: "/home"
        val path = rawCategory.let { if (it.startsWith("/")) it else "/$it" }
        val withPage = if (page <= 1) path else if (path.contains("?")) "$path&page=$page" else "$path?page=$page"
        ComicPage(parseCards(fetch(withPage, "kmh-browse")), null)
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val q = query.trim()
        if (q.isEmpty()) return@runCatchingSource ComicPage(emptyList(), 0)
        ComicPage(parseCards(fetch("/search?q=${percentEncodeValue(q)}", "kmh-search")), null)
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = runCatchingSource {
        val id = albumId.substringAfterLast('/')
        detailCache.get(id)?.let { return@runCatchingSource it }
        val html = fetch("/comic/$id", "kmh-detail")
        val rsc = decodeRscText(html)
        val pageTitle = Regex("""(?is)<title>(.*?)</title>""").find(html)?.groupValues?.get(1).let(::htmlText)
        val title = pageTitle.substringBefore(" | ").trim().ifBlank { id }
        val ogImage = Regex("""(?is)<meta[^>]+property="og:image"[^>]+content="([^"]+)"|(?is)<meta[^>]+content="([^"]+)"[^>]+property="og:image"""").find(html)
            ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()
        val cover = ogImage.ifBlank { Regex(""""src":"(https?://img\.kmh\.pics/[^"]+)"""").find(rsc)?.groupValues?.get(1).orEmpty() }
        ExtraImageHosts.remember(SourceId.Kmh, cover)
        val description = Regex(""""text-sm text-gray-600"[^}]*?"children":"((?:[^"\\]|\\.)*)"""").find(rsc)?.groupValues?.get(1)?.let(::jsonString).orEmpty()
        val author = Regex("""作者：([^"\\<]+)""").find(rsc)?.groupValues?.get(1)?.trim().orEmpty()
        val tags = Regex(""""href":"/tag\?value=([^"]+)"""").findAll(rsc).map { jsonString(it.groupValues[1]) }.distinct().take(10).toList()

        val dataMarker = Regex("\"comicID\":\"[0-9a-f]{24}\",\"data\":\\[").find(rsc)
        val chapters = mutableListOf<Pair<Int, ComicChapter>>()
        if (dataMarker != null) {
            val start = rsc.indexOf('[', dataMarker.range.first)
            val arrayText = balancedJsonArray(rsc, start)
            if (arrayText != null) {
                val array = CopyMangaJson.parse(arrayText) as? JsonArray
                array.orEmpty().forEachIndexed { index, element ->
                    val item = element.obj() ?: return@forEachIndexed
                    val cid = item.str("_id") ?: return@forEachIndexed
                    val ordinal = item.int("ordinal") ?: (index + 1)
                    val subtitle = item.str("subtitle").orEmpty()
                    val ctitle = item.str("title").orEmpty()
                    val name = listOf(subtitle, ctitle).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "第${ordinal}话" }
                    chapters.add(ordinal to ComicChapter(id = cid, number = ordinal, name = name))
                }
            }
        }
        val sorted = chapters.sortedWith(compareBy<Pair<Int, ComicChapter>> { it.first }).map { it.second }
        val detail = ComicDetail(
            id = id,
            title = title,
            authors = listOfNotNull(author.takeIf { it.isNotBlank() }),
            description = description,
            coverUrl = cover,
            pageCount = null,
            views = null,
            likes = null,
            commentCount = null,
            tags = tags,
            works = emptyList(),
            actors = emptyList(),
            chapters = sorted,
            related = emptyList(),
            favorite = false,
            liked = false,
            sourceId = SourceId.Kmh,
        )
        detailCache.put(id, detail)
        detail
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = runCatchingSource {
        chapterCache.get(chapterId)?.let { return@runCatchingSource it }
        val html = fetch("/chapter/$chapterId", "kmh-chapter")
        val rsc = decodeRscText(html)
        val marker = Regex(""""images":\[""").find(rsc) ?: throw Exception("章节图片数据为空")
        val start = rsc.indexOf('[', marker.range.first)
        val arrayText = balancedJsonArray(rsc, start) ?: throw Exception("章节图片数据为空")
        val array = CopyMangaJson.parse(arrayText) as? JsonArray ?: throw Exception("章节图片数据为空")
        val urls = array.mapNotNull { element ->
            val item = element.obj() ?: return@mapNotNull null
            val url = item.str("url") ?: return@mapNotNull null
            ExtraImageHosts.remember(SourceId.Kmh, url)
            (item.int("sortIndex") ?: 0) to url
        }.sortedBy { it.first }.distinctBy { it.first }.map { it.second }
        if (urls.isEmpty()) throw Exception("该章节没有可显示的页面")
        val pages = newSourcePages(urls, SourceId.Kmh)
        ReaderChapter(chapterId, pages, SourceId.Kmh).also { chapterCache.put(chapterId, it) }
    }

    override suspend fun lines(): Outcome<LineState> = runCatchingSource {
        fetch("/home", "kmh-probe")
        simpleLines("kmh001.com", { 0L })
    }
}
