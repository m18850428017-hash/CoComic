package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection
import kotlinx.coroutines.delay

/** Manga18 browse tabs. */
val Manga18BrowseTabs: List<Pair<String, String>> = listOf(
    "最新" to "latest",
    "最热" to "views",
    "最新更新" to "latest_update",
)

/** Manga18 (manga18.club): English adult manhwa site with server-rendered pages. */
class Manga18Repository(
    private val blockedWords: () -> List<String> = { emptyList() },
) : ScraperComicService() {
    val sourceId: SourceId = SourceId.Manga18
    private val base = "https://manga18.club"
    private val http get() = ScraperHttp
    private val detailCache = TimedLruCache<String, ComicDetail>(32, 5 * 60_000L)
    private val chapterCache = TimedLruCache<String, ReaderChapter>(24, 3 * 60_000L)
    private val headers = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Referer" to "$base/",
        "Accept-Language" to "en-US,en;q=0.9,zh-CN;q=0.8",
    )

    init {
        ExtraImageHosts.remember(SourceId.Manga18, "https://cdn.manga18.club/")
        ExtraImageHosts.rememberReferer(SourceId.Manga18, base)
    }

    private fun blocked(card: ComicCard): Boolean {
        val words = blockedWords()
        return words.any { it.isNotBlank() && (card.title.contains(it, true) || card.author.contains(it, true)) }
    }

    private fun isChallenge(body: String): Boolean =
        body.contains("Just a moment") || body.contains("Attention Required") || body.contains("cf-challenge")

    private suspend fun fetch(path: String, tag: String): String {
        var lastError: Exception? = null
        for (attempt in 0 until 5) {
            val res = try {
                http.getResilient("$base$path", headers = headers, tag = tag, attempts = 1)
            } catch (error: Exception) {
                lastError = error
                if (attempt < 4) delay(500L * (attempt + 1))
                continue
            }
            if (res.ok && !isChallenge(res.body)) return res.body
            val challenge = isChallenge(res.body) || res.status == 403
            lastError = if (challenge) {
                Exception("Manga18 被 Cloudflare 验证拦截，请稍后重试")
            } else {
                Exception("页面请求失败（${res.status}）")
            }
            if (!challenge && res.status != 429 && res.status !in 500..599) break
            if (attempt < 4) delay(500L * (attempt + 1))
        }
        throw lastError ?: Exception("页面请求失败")
    }

    private fun parseCards(html: String): List<ComicCard> {
        val anchor = Regex("""(?is)<a\b([^>]*href="(?:https?://manga18\.club)?/manhwa/([^"/?#]+)"[^>]*)>(.*?)</a>""")
        val imgTag = Regex("""(?is)<img\b[^>]*>""")
        return anchor.findAll(html).mapNotNull { match ->
            val attrs = match.groupValues[1]
            val slug = match.groupValues[2]
            val inner = match.groupValues[3]
            val img = imgTag.find(inner)?.value ?: return@mapNotNull null
            val cover = htmlAttr(img, "src") ?: htmlAttr(img, "data-src") ?: return@mapNotNull null
            if (cover.isBlank()) return@mapNotNull null
            val title = htmlAttr("<a $attrs>", "title").orEmpty().ifBlank { htmlAttr(img, "alt").orEmpty() }.ifBlank { htmlText(inner) }.ifBlank { slug }
            ExtraImageHosts.remember(SourceId.Manga18, cover)
            ComicCard(id = slug, title = title, author = "", coverUrl = cover, sourceId = SourceId.Manga18)
        }.distinctBy { it.id }.filterNot(::blocked).toList()
    }

    override suspend fun homeSections(): Outcome<List<HomeSection>> = runCatchingSource {
        listOf(HomeSection("latest", "最新", browse("latest", "", "", 1).let { (it as? Outcome.Ok)?.value?.comics.orEmpty() }, HomePromoteSection("latest", "最新", "latest", "manga18", null, emptyList(), emptyMap())))
    }

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val path = when (category) {
            "views", "最热" -> "/list-manga/$page?order_by=views"
            else -> "/list-manga/$page"
        }
        ComicPage(parseCards(fetch(path, "manga18-list")), null)
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val q = query.trim()
        if (q.isEmpty()) return@runCatchingSource ComicPage(emptyList(), 0)
        val path = "/list-manga/$page?search=${percentEncodeValue(q)}"
        ComicPage(parseCards(fetch(path, "manga18-search")), null)
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = runCatchingSource {
        val slug = albumId.substringAfterLast('/')
        detailCache.get(slug)?.let { return@runCatchingSource it }
        val html = fetch("/manhwa/$slug", "manga18-detail")
        val title = htmlText(Regex("""(?is)<h1\b[^>]*>(.*?)</h1>""").find(html)?.groupValues?.get(1)).ifBlank { slug }
        fun meta(name: String): String {
            val pattern = Regex("""(?is)<meta[^>]+(?:name|property)="${Regex.escape(name)}"[^>]+content="([^"]*)"|(?is)<meta[^>]+content="([^"]*)"[^>]+(?:name|property)="${Regex.escape(name)}"""")
            return htmlDecode(pattern.find(html)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty())
        }
        val cover = meta("og:image").let { if (it.startsWith("//")) "https:$it" else it }
            .ifBlank { Regex("""(?is)<img\b[^>]*src="(https://cdn\.manga18\.club/[^"]+)"[^>]*>""").find(html)?.groupValues?.get(1).orEmpty() }
        val description = meta("description")
        ExtraImageHosts.remember(SourceId.Manga18, cover)
        val chapterRegex = Regex("""(?is)<a\b[^>]*href="(?:https?://manga18\.club)?/manhwa/${Regex.escape(slug)}/(chapter-[^"/?#]+)"[^>]*>(.*?)</a>""")
        val seen = mutableSetOf<String>()
        val chapters = mutableListOf<Pair<Int, ComicChapter>>()
        chapterRegex.findAll(html).forEach { match ->
            val chSlug = match.groupValues[1]
            if (!seen.add(chSlug)) return@forEach
            val text = htmlText(match.groupValues[2])
            val number = Regex("""chapter-(\d+)""").find(chSlug)?.groupValues?.get(1)?.toIntOrNull() ?: (chapters.size + 1)
            chapters.add(number to ComicChapter(id = "$slug/$chSlug", number = number, name = text.ifBlank { "Chapter $number" }))
        }
        val sorted = chapters.sortedWith(compareBy<Pair<Int, ComicChapter>> { it.first }).map { it.second }
        val detail = ComicDetail(
            id = slug,
            title = title,
            authors = emptyList(),
            description = description,
            coverUrl = cover,
            pageCount = null,
            views = null,
            likes = null,
            commentCount = null,
            tags = emptyList(),
            works = emptyList(),
            actors = emptyList(),
            chapters = sorted,
            related = emptyList(),
            favorite = false,
            liked = false,
            sourceId = SourceId.Manga18,
        )
        detailCache.put(slug, detail)
        detail
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = runCatchingSource {
        chapterCache.get(chapterId)?.let { return@runCatchingSource it }
        val parts = chapterId.split("/", limit = 2)
        if (parts.size != 2) throw Exception("章节编号无效")
        val slug = parts[0]
        val chSlug = parts[1]
        val html = fetch("/manhwa/$slug/$chSlug", "manga18-chapter")
        val block = Regex("""(?is)var\s+slides_p_path\s*=\s*\[(.*?)\];""").find(html)?.groupValues?.get(1)
            ?: throw Exception("章节图片数据为空")
        val urls = Regex(""""([^"]+)"""").findAll(block).mapNotNull { match ->
            val decoded = runCatching { decodeBase64Text(match.groupValues[1]) }.getOrNull()?.trim()
            decoded?.takeIf { it.startsWith("http://") || it.startsWith("https://") || it.startsWith("//") }
                ?.let { if (it.startsWith("//")) "https:$it" else it }
        }.distinct().toList()
        if (urls.isEmpty()) throw Exception("该章节没有可显示的页面")
        val pages = newSourcePages(urls, SourceId.Manga18)
        ReaderChapter(chapterId, pages, SourceId.Manga18).also { chapterCache.put(chapterId, it) }
    }

    override suspend fun lines(): Outcome<LineState> = runCatchingSource {
        fetch("/", "manga18-probe")
        simpleLines("manga18.club", { 0L })
    }
}
