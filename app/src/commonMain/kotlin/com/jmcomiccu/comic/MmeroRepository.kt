package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection

/** 摸摸漫画 browse tabs. */
val MmeroBrowseTabs: List<Pair<String, String>> = listOf(
    "全部" to "/comics",
)

/** 摸摸漫画 (mmero.online), a Nuxt SSR site whose entry domains rotate via a publish page/API. */
class MmeroRepository(
    private val blockedWords: () -> List<String> = { emptyList() },
) : ScraperComicService() {
    val sourceId: SourceId = SourceId.Mmero
    private val http get() = ScraperHttp
    private val hostCache = TimedLruCache<String, List<String>>(1, 8 * 60_000L)
    private val detailCache = TimedLruCache<String, ComicDetail>(32, 5 * 60_000L)
    private val chapterCache = TimedLruCache<String, ReaderChapter>(24, 3 * 60_000L)

    init {
        ExtraImageHosts.remember(SourceId.Mmero, "https://cover.2thewash.com/")
        ExtraImageHosts.remember(SourceId.Mmero, "https://c2.2thewash.com/")
        ExtraImageHosts.rememberReferer(SourceId.Mmero, "https://mmjuice.xyz")
    }

    private fun blocked(card: ComicCard): Boolean {
        val words = blockedWords()
        return words.any { it.isNotBlank() && (card.title.contains(it, true) || card.author.contains(it, true)) }
    }

    private fun headers(referer: String): Map<String, String> = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8",
        "Accept-Language" to "zh-CN,zh;q=0.9",
        "Referer" to referer.trimEnd('/') + "/",
    )

    private fun isChallenge(text: String): Boolean =
        text.contains("Attention Required") || text.contains("Just a moment") || text.contains("cf-challenge")

    private suspend fun resolveHosts(): List<String> {
        hostCache.get("hosts")?.let { return it }
        val candidates = linkedSetOf("https://mmjuice.xyz")
        try {
            val res = http.getResilient(
                "https://api.2thewash.com/Domain",
                headers = mapOf("User-Agent" to ExtraBrowserUa, "Referer" to "https://mmero.online/"),
                tag = "mmero-domain",
                attempts = 2,
            )
            if (res.ok) {
                val root = CopyMangaJson.parse(res.body).obj()
                val webs = root?.arr("data").orEmpty().mapNotNull { it.obj() }
                    .filter { it.int("type") == 1 }
                    .sortedWith(compareBy({ it.int("sorting") ?: 99 }, { it.int("id") ?: 0 }))
                    .mapNotNull { it.str("domain") }
                webs.forEach { candidates.add(it.trimEnd('/')) }
            }
        } catch (_: Exception) {
        }
        listOf("https://oolemon.xyz", "https://odvjr4o.com", "https://jaadib2gw.com", "https://ktqb8idpw.com", "https://mmhxa.life").forEach { candidates.add(it) }
        val working = mutableListOf<String>()
        for (candidate in candidates) {
            if (working.size >= 3) break
            try {
                val response = http.get("$candidate/comics", headers("$candidate/"), tag = "mmero-probe")
                if (response.ok && !isChallenge(response.body) && response.body.contains("摸摸漫画")) {
                    val scheme = response.url.substringBefore("://")
                    val prefix = response.url.substringAfter("://", "")
                    val origin = if (scheme.isNotBlank() && prefix.isNotBlank()) "$scheme://${prefix.substringBefore('/')}" else ""
                    if (origin.isNotBlank() && origin !in working) working.add(origin)
                }
            } catch (_: Exception) {
            }
        }
        val result = working.ifEmpty { candidates.take(3).toList() }
        hostCache.put("hosts", result)
        return result
    }

    private suspend fun fetch(path: String, tag: String): String {
        val hosts = resolveHosts()
        var last: Exception? = null
        for (host in hosts) {
            try {
                val response = http.get("${host.trimEnd('/')}$path", headers("$host/"), tag = tag)
                if (response.ok && !isChallenge(response.body)) return response.body
                last = Exception("页面请求失败（${response.status}）")
            } catch (error: Exception) {
                last = error
            }
        }
        throw last ?: Exception("页面请求失败")
    }

    private fun parseCards(html: String): List<ComicCard> {
        val anchor = Regex("""(?is)<a\b[^>]*href="/comics/(\d+)"[^>]*class="[^"]*comic[^"]*"[^>]*>(.*?)</a>""")
        val cards = anchor.findAll(html).mapNotNull { match ->
            val id = match.groupValues[1]
            val inner = match.groupValues[2]
            val title = htmlText(Regex("""(?is)<h5\b[^>]*>(.*?)</h5>""").find(inner)?.groupValues?.get(1))
                .ifBlank { htmlText(inner) }
                .ifBlank { id }
            val cover = "https://cover.2thewash.com/comic/$id/cover.jpg"
            ExtraImageHosts.remember(SourceId.Mmero, cover)
            ComicCard(id = id, title = title, author = "", coverUrl = cover, sourceId = SourceId.Mmero)
        }.distinctBy { it.id }.filterNot(::blocked).toList()
        return cards
    }

    override suspend fun homeSections(): Outcome<List<HomeSection>> = runCatchingSource {
        val cards = parseCards(fetch("/comics", "mmero-home"))
        listOf(HomeSection("all", "全部", cards, HomePromoteSection("all", "全部", "all", "mmero", null, emptyList(), emptyMap())))
    }

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val path = category.ifBlank { "/comics" }.let { if (it.startsWith("/")) it else "/$it" }
        val withPage = if (page <= 1) path else if (path.contains("?")) "$path&page=$page" else "$path?page=$page"
        ComicPage(parseCards(fetch(withPage, "mmero-browse")), null)
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val q = query.trim()
        if (q.isEmpty()) return@runCatchingSource ComicPage(emptyList(), 0)
        val path = "/search?q=${percentEncodeValue(q)}" + if (page > 1) "&page=$page" else ""
        val fromSearch = runCatching { parseCards(fetch(path, "mmero-search")) }.getOrNull()
        if (!fromSearch.isNullOrEmpty()) return@runCatchingSource ComicPage(fromSearch, null)
        // Search route can be challenged by the edge; fall back to filtering the public listing.
        val normalized = q.lowercase()
        val filtered = mutableListOf<ComicCard>()
        for (listingPage in 1..minOf(page, 3)) {
            val html = runCatching { fetch("/comics?page=$listingPage", "mmero-search-list") }.getOrNull() ?: continue
            filtered.addAll(parseCards(html).filter { it.title.lowercase().contains(normalized) || normalized.contains(it.title.lowercase()) })
            if (filtered.isNotEmpty()) break
        }
        ComicPage(filtered.distinctBy { it.id }, null)
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = runCatchingSource {
        val id = albumId.substringAfterLast('/')
        detailCache.get(id)?.let { return@runCatchingSource it }
        val html = fetch("/comics/$id", "mmero-detail")
        fun meta(name: String): String {
            val pattern = Regex("""(?is)<meta[^>]+(?:property|name)="${Regex.escape(name)}"[^>]+content="([^"]*)"|(?is)<meta[^>]+content="([^"]*)"[^>]+(?:property|name)="${Regex.escape(name)}"""")
            return htmlDecode(pattern.find(html)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty())
        }
        val title = meta("og:title").ifBlank { htmlText(Regex("""(?is)<title>(.*?)</title>""").find(html)?.groupValues?.get(1)).substringBefore(" | ").trim() }.ifBlank { id }
        val cover = meta("og:image").ifBlank { "https://cover.2thewash.com/comic/$id/cover.jpg" }
        val description = meta("og:description").ifBlank { meta("description") }
        val author = meta("og:author")
        val tags = Regex("""标签：([^。]+)""").find(description)?.groupValues?.get(1)?.split("、")?.map { it.trim() }?.filter { it.isNotBlank() }?.take(10).orEmpty()
        ExtraImageHosts.remember(SourceId.Mmero, cover)
        val chapterRegex = Regex("""(?is)<a\b[^>]*href="/comics/${Regex.escape(id)}/(\d+)"[^>]*>(.*?)</a>""")
        val seen = mutableSetOf<String>()
        val chapters = mutableListOf<Pair<Int, ComicChapter>>()
        chapterRegex.findAll(html).forEach { match ->
            val number = match.groupValues[1].toIntOrNull() ?: return@forEach
            val text = htmlText(match.groupValues[2])
            if (!seen.add(match.groupValues[1])) return@forEach
            if (text.length > 80) return@forEach
            if (text.contains("开始阅读") || text.contains("继续阅读") || text.contains("在线阅读")) return@forEach
            chapters.add(number to ComicChapter(id = "$id/$number", number = number, name = text.ifBlank { "第${number}话" }))
        }
        if (chapters.isEmpty()) {
            val lastUrl = meta("og:book:last_chapter_url")
            val lastNumber = Regex("""/comics/$id/(\d+)""").find(lastUrl)?.groupValues?.get(1)?.toIntOrNull()
            if (lastNumber != null) {
                val lastName = meta("og:book:last_chapter_name").ifBlank { "第${lastNumber}话" }
                chapters.add(lastNumber to ComicChapter(id = "$id/$lastNumber", number = lastNumber, name = lastName))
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
            sourceId = SourceId.Mmero,
        )
        detailCache.put(id, detail)
        detail
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = runCatchingSource {
        chapterCache.get(chapterId)?.let { return@runCatchingSource it }
        val parts = chapterId.split("/", limit = 2)
        if (parts.size != 2) throw Exception("章节编号无效")
        val albumId = parts[0]
        val number = parts[1]
        val html = fetch("/comics/$albumId/$number", "mmero-chapter")
        val pageCount = Regex("""本话共\s*(\d+)\s*页""").find(html)?.groupValues?.get(1)?.toIntOrNull()
        if (pageCount != null && pageCount in 1..400) {
            val urls = (1..pageCount).map { "https://c2.2thewash.com/comic/$albumId/$number/$it.jpg" }
            val pages = newSourcePages(urls, SourceId.Mmero)
            return@runCatchingSource ReaderChapter(chapterId, pages, SourceId.Mmero).also { chapterCache.put(chapterId, it) }
        }
        val rawUrls = mutableListOf<String>()
        val pattern = Regex("""https?://[^"'\\\s<>]+\.(?:jpg|jpeg|png|webp|gif)(?:\?[^"'\\\s<>]*)?""", RegexOption.IGNORE_CASE)
        pattern.findAll(html).forEach { match ->
            val url = htmlDecode(match.value)
            val lower = url.lowercase()
            if (lower.contains("logo") || lower.contains("favicon") || lower.contains("icon") || lower.contains("avatar")) return@forEach
            if (lower.contains("/cover") && !lower.contains("/chapter")) return@forEach
            if (url.contains("2thewash.com") || url.contains("cover.2thewash.com") || url.contains("c2.2thewash.com") || url.contains("mmimg")) {
                ExtraImageHosts.remember(SourceId.Mmero, url)
                rawUrls.add(url)
            }
        }
        // Some Nuxt payloads store only the path portion; turn those into absolute image URLs.
        if (rawUrls.isEmpty()) {
            val jsonPath = Regex(""""?(?:url|src|path|image)"?\s*:\s*"([^"]+\.(?:jpg|jpeg|png|webp|gif)[^"]*)"""", RegexOption.IGNORE_CASE)
            jsonPath.findAll(html).forEach { match ->
                val value = match.groupValues[1].replace("\\/", "/")
                if (value.startsWith("http://") || value.startsWith("https://")) rawUrls.add(value)
                else if (value.startsWith("/")) rawUrls.add("https://c2.2thewash.com$value")
                else rawUrls.add("https://c2.2thewash.com/$value")
            }
        }
        val urls = rawUrls.distinct()
        if (urls.isEmpty()) throw Exception("该章节没有可显示的页面")
        val pages = newSourcePages(urls, SourceId.Mmero)
        ReaderChapter(chapterId, pages, SourceId.Mmero).also { chapterCache.put(chapterId, it) }
    }

    override suspend fun lines(): Outcome<LineState> = runCatchingSource {
        val hosts = resolveHosts()
        simpleLines(hosts.firstOrNull()?.substringAfter("://")?.substringBefore("/") ?: "mmjuice.xyz", { 0L })
    }
}
