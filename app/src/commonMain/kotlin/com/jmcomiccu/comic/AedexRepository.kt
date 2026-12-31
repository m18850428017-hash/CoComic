package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection
import kotlinx.serialization.json.JsonArray

/** Aedex browse tabs. */
val AedexBrowseTabs: List<Pair<String, String>> = listOf(
    "全部" to "/comics",
)

/** Aedex (aedexnox.com), a Spanish Next.js manhwa site. */
class AedexRepository(
    private val blockedWords: () -> List<String> = { emptyList() },
) : ScraperComicService() {
    val sourceId: SourceId = SourceId.Aedex
    private val base = "https://aedexnox.com"
    private val http get() = ScraperHttp
    private val detailCache = TimedLruCache<String, ComicDetail>(32, 5 * 60_000L)
    private val headers = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Referer" to "$base/",
        "Accept-Language" to "es-ES,es;q=0.9,zh-CN;q=0.8",
    )

    init {
        ExtraImageHosts.remember(SourceId.Aedex, "$base/assets/")
        ExtraImageHosts.rememberReferer(SourceId.Aedex, base)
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

    private fun absoluteAsset(url: String): String = when {
        url.isBlank() -> ""
        url.startsWith("http://") || url.startsWith("https://") -> url
        url.startsWith("/") -> "$base$url"
        else -> "$base/$url"
    }

    private fun parseCards(html: String): List<ComicCard> {
        val anchor = Regex("""(?is)<a\b[^>]*href="/comic/([0-9a-f-]{36})"[^>]*>(.*?)</a>""")
        val imgTag = Regex("""(?is)<img\b[^>]*>""")
        return anchor.findAll(html).mapNotNull { match ->
            val id = match.groupValues[1]
            val inner = match.groupValues[2]
            val img = imgTag.find(inner)?.value ?: return@mapNotNull null
            val rawCover = htmlAttr(img, "src") ?: htmlAttr(img, "data-src") ?: return@mapNotNull null
            val cover = absoluteAsset(rawCover)
            if (cover.isBlank()) return@mapNotNull null
            val alt = htmlAttr(img, "alt").orEmpty().trim()
            val text = htmlText(inner)
            val parsedTitle = alt.ifBlank { text.substringBefore("Capítulo").trim() }.ifBlank { id }
            // Exclude "Capítulo" links and related sections that share the comic href but only carry a cover/label.
            if (text.startsWith("Capítulo", ignoreCase = true) && text.length < 30) return@mapNotNull null
            ExtraImageHosts.remember(SourceId.Aedex, cover)
            ComicCard(id = id, title = parsedTitle, author = "", coverUrl = cover, sourceId = SourceId.Aedex)
        }.distinctBy { it.id }.filterNot(::blocked).toList()
    }

    override suspend fun homeSections(): Outcome<List<HomeSection>> = runCatchingSource {
        val cards = parseCards(fetch("/comics", "aedex-home"))
        listOf(HomeSection("all", "全部", cards, HomePromoteSection("all", "全部", "all", "aedex", null, emptyList(), emptyMap())))
    }

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val path = category.ifBlank { "/comics" }
        val withPage = if (page <= 1) path else if (path.contains("?")) "$path&page=$page" else "$path?page=$page"
        ComicPage(parseCards(fetch(withPage, "aedex-browse")), null)
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val q = query.trim()
        if (q.isEmpty()) return@runCatchingSource ComicPage(emptyList(), 0)
        val res = http.getResilient("$base/api/comics/search?q=${percentEncodeValue(q)}", headers = headers, tag = "aedex-search", attempts = 4)
        if (!res.ok) throw Exception("搜索请求失败（${res.status}）")
        val root = CopyMangaJson.parse(res.body).obj() ?: throw Exception("搜索返回格式错误")
        val cards = root.arr("data").orEmpty().mapNotNull { element ->
            val item = element.obj() ?: return@mapNotNull null
            val id = item.str("series_slug") ?: return@mapNotNull null
            val cover = absoluteAsset(item.str("thumbnail").orEmpty())
            ExtraImageHosts.remember(SourceId.Aedex, cover)
            ComicCard(id = id, title = item.str("title").orEmpty().ifBlank { id }, author = "", coverUrl = cover, sourceId = SourceId.Aedex)
        }.distinctBy { it.id }.filterNot(::blocked).toList()
        ComicPage(cards, null)
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = runCatchingSource {
        val slug = albumId.substringAfterLast('/')
        detailCache.get(slug)?.let { return@runCatchingSource it }
        val html = fetch("/comic/$slug", "aedex-detail")
        val rsc = decodeRscText(html)
        val title = Regex("""(?is)<meta[^>]+property="og:title"[^>]+content="([^"]*)"|(?is)<meta[^>]+content="([^"]*)"[^>]+property="og:title"""").find(html)
            ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()
            .ifBlank { htmlText(Regex("""(?is)<title>(.*?)</title>""").find(html)?.groupValues?.get(1)).substringBefore(" | ").trim() }
            .ifBlank { slug }
        val cover = Regex("""(?is)<meta[^>]+property="og:image"[^>]+content="([^"]*)"|(?is)<meta[^>]+content="([^"]*)"[^>]+property="og:image"""").find(html)
            ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty().let(::absoluteAsset)
        val description = Regex("""(?is)<meta[^>]+name="description"[^>]+content="([^"]*)"|(?is)<meta[^>]+content="([^"]*)"[^>]+name="description"""").find(html)
            ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()
        val authors = Regex(""""autor(?:es)?"\s*:\s*"([^"]+)"""").find(rsc)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
        val tags = Regex(""""nombre":"([^"]+)"""").findAll(rsc).map { it.groupValues[1] }.distinct().filterNot { it.length > 30 }.take(10).toList()
        val mangaId = Regex(""""mangaId":(\d+)"""").find(html)?.groupValues?.get(1).orEmpty()
        val packed = Regex("""[A-Za-z0-9+/=]{5000,}""").find(html)?.value
        val chapters = mutableListOf<Pair<Int, ComicChapter>>()
        if (packed != null && mangaId.isNotBlank()) {
            val json = runCatching { decodeAedexPacked(packed, slug, mangaId) }.getOrNull()
            val array = json?.let { runCatching { CopyMangaJson.parse(it) as? JsonArray }.getOrNull() }
            array.orEmpty().forEachIndexed { index, element ->
                val item = element.obj() ?: return@forEachIndexed
                val chapterSlug = item.str("chapter_slug") ?: return@forEachIndexed
                val number = item.int("chapter_number", "numero") ?: (index + 1)
                val name = item.str("chapter_name", "titulo").orEmpty().ifBlank { "Capítulo $number" }
                chapters.add(number to ComicChapter(id = "$slug|$chapterSlug", number = number, name = name))
            }
        }
        val sorted = chapters.sortedWith(compareBy<Pair<Int, ComicChapter>> { it.first }).map { it.second }
        ExtraImageHosts.remember(SourceId.Aedex, cover)
        val detail = ComicDetail(
            id = slug,
            title = title,
            authors = listOfNotNull(authors),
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
            sourceId = SourceId.Aedex,
        )
        detailCache.put(slug, detail)
        detail
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> =
        Outcome.Err("Aedex 章节受站内阅读保护，暂不支持在线阅读")

    override suspend fun lines(): Outcome<LineState> = runCatchingSource {
        fetch("/comics", "aedex-probe")
        simpleLines("aedexnox.com", { 0L })
    }
}
