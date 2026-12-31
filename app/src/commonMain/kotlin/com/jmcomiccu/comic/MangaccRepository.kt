package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** Categories of 看不完的漫画. */
val MangaccBrowseTabs: List<Pair<String, String>> = listOf(
    "最新" to "latest",
)

/** 看不完的漫画 (manga.cc.cd), backed by its public JSON API. */
class MangaccRepository(
    private val blockedWords: () -> List<String> = { emptyList() },
) : ScraperComicService() {
    val sourceId: SourceId = SourceId.Mangacc
    private val siteBase = "https://manga.cc.cd"
    private val apiBase = "https://api.manga.cc.cd/api"
    private val http get() = ScraperHttp
    private val detailCache = TimedLruCache<String, ComicDetail>(32, 5 * 60_000L)
    private val chapterCache = TimedLruCache<String, ReaderChapter>(24, 3 * 60_000L)
    private val headers = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Referer" to "$siteBase/",
        "Accept" to "application/json, text/html, */*",
    )

    init {
        ExtraImageHosts.remember(SourceId.Mangacc, "https://img.ozv.me/")
        ExtraImageHosts.rememberReferer(SourceId.Mangacc, siteBase)
    }

    private fun blocked(card: ComicCard): Boolean {
        val words = blockedWords()
        return words.any { it.isNotBlank() && (card.title.contains(it, true) || card.author.contains(it, true)) }
    }

    private suspend fun api(path: String, tag: String = "mangacc-api"): JsonObject {
        val res = http.getResilient("$apiBase$path", headers = headers, tag = tag, attempts = 4)
        if (!res.ok) throw Exception("接口请求失败（${res.status}）")
        return CopyMangaJson.parse(res.body).obj() ?: throw Exception("接口返回格式错误")
    }

    private suspend fun page(path: String, tag: String = "mangacc-page"): String {
        val res = http.getResilient("$siteBase$path", headers = headers, tag = tag, attempts = 4)
        if (!res.ok) throw Exception("页面请求失败（${res.status}）")
        return res.body
    }

    private fun parseItems(array: JsonArray?): List<ComicCard> {
        val cards = array.orEmpty().mapNotNull { element ->
            val item = element.obj() ?: return@mapNotNull null
            val slug = item.str("slug") ?: return@mapNotNull null
            val cover = item.str("cover_url").orEmpty()
            ExtraImageHosts.remember(SourceId.Mangacc, cover)
            ComicCard(
                id = slug,
                title = item.str("title").orEmpty().ifBlank { slug },
                author = item.str("author_line").orEmpty(),
                coverUrl = cover,
                updatedAt = item.str("updated_at"),
                sourceId = SourceId.Mangacc,
            )
        }.distinctBy { it.id }.filterNot(::blocked)
        return cards
    }

    override suspend fun homeSections(): Outcome<List<HomeSection>> = runCatchingSource {
        listOf(
            HomeSection(
                id = "latest",
                title = "最新",
                comics = latest(1).let { (it as? Outcome.Ok)?.value?.comics.orEmpty() },
                source = HomePromoteSection("latest", "最新", "latest", "mangacc", null, emptyList(), emptyMap()),
            ),
        )
    }

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val body = api("/latest?page=$page", tag = "mangacc-latest")
        ComicPage(parseItems(body.arr("items")), body.int("total_items"))
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val q = query.trim()
        if (q.isEmpty()) return@runCatchingSource ComicPage(emptyList(), 0)
        val body = api("/search?q=${percentEncodeValue(q)}&page=$page", tag = "mangacc-search")
        ComicPage(parseItems(body.arr("items")), body.int("total_items"))
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = runCatchingSource {
        val slug = albumId.substringAfterLast('/')
        detailCache.get(slug)?.let { return@runCatchingSource it }
        val html = page("/manga/${percentEncodeValue(slug)}/", tag = "mangacc-detail")
        val title = htmlText(Regex("""(?is)<h1\b[^>]*>(.*?)</h1>""").find(html)?.groupValues?.get(1)).ifBlank { slug }
        fun meta(name: String): String {
            val pattern = Regex("""(?is)<meta[^>]+(?:name|property)="${Regex.escape(name)}"[^>]+content="([^"]*)"|(?is)<meta[^>]+content="([^"]*)"[^>]+(?:name|property)="${Regex.escape(name)}"""")
            return pattern.find(html)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()
        }
        val description = meta("description").orEmpty()
        val cover = meta("og:image").let(::htmlDecode).let { if (it.startsWith("//")) "https:$it" else it }
        val metaBlock = Regex("""(?is)<div\b[^>]*class="[^"]*\bmeta\b[^"]*"[^>]*>(.*?)</div>""").find(html)?.groupValues?.get(1).orEmpty()
        val author = htmlText(Regex("""(?is)<span\b[^>]*>(.*?)</span>""").find(metaBlock)?.groupValues?.get(1))
        val tags = Regex("""(?is)<a\b[^>]*class="[^"]*pill[^"]*"[^>]*>(.*?)</a>""").findAll(html)
            .map { htmlText(it.groupValues[1]) }.filter { it.isNotBlank() }.distinct().take(10).toList()
        ExtraImageHosts.remember(SourceId.Mangacc, cover)

        val anchorRegex = Regex("""(?is)<a\b[^>]*href="/read/\?chapter=(\d+)"[^>]*>(.*?)</a>""")
        val seen = mutableSetOf<String>()
        val chapters = mutableListOf<Pair<Int, ComicChapter>>()
        anchorRegex.findAll(html).forEach { match ->
            val id = match.groupValues[1]
            val text = htmlText(match.groupValues[2])
            val number = Regex("""第\s*(\d+)\s*[话話]""").find(text)?.groupValues?.get(1)?.toIntOrNull()
            if (number == null || !seen.add(id)) return@forEach
            val cleanName = text.replace(Regex("""\d{4}-\d{2}-\d{2}"""), "").replace("待核对", "").trim()
            chapters.add(number to ComicChapter(id = id, number = number, name = cleanName.ifBlank { "第${number}话" }))
        }
        val sorted = chapters.sortedWith(compareBy<Pair<Int, ComicChapter>> { it.first }).map { it.second }
        val detail = ComicDetail(
            id = slug,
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
            sourceId = SourceId.Mangacc,
        )
        detailCache.put(slug, detail)
        detail
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = runCatchingSource {
        chapterCache.get(chapterId)?.let { return@runCatchingSource it }
        val body = api("/chapters/${percentEncodeValue(chapterId)}/pages", tag = "mangacc-chapter")
        val urls = body.arr("pages").orEmpty().mapNotNull { element ->
            val obj = element.obj() ?: return@mapNotNull null
            obj.str("display_image_url", "url")?.let { if (it.startsWith("//")) "https:$it" else it }
        }.distinct()
        if (urls.isEmpty()) throw Exception("该章节没有可显示的页面")
        val pages = newSourcePages(urls, SourceId.Mangacc)
        ReaderChapter(chapterId, pages, SourceId.Mangacc).also { chapterCache.put(chapterId, it) }
    }

    override suspend fun lines(): Outcome<LineState> = runCatchingSource {
        page("/", tag = "mangacc-probe")
        simpleLines("api.manga.cc.cd", { 0L })
    }
}
