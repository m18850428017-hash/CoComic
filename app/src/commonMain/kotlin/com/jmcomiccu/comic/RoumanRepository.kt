package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection
import io.kazusa.jmcomic.core.crypto.JmxHash

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

/** Categories for the Rouman browse pane; values are query fragments for /books. */
val RoumanBrowseTabs: List<Pair<String, String>> = listOf(
    "全部" to "",
    "新上架" to "sort=new",
    "本周热门" to "sort=weekly",
    "人气" to "sort=views",
    "连载中" to "continued=true",
    "已完结" to "continued=false",
    "短篇" to "length=short",
    "中篇" to "length=medium",
    "长篇" to "length=long",
)

/** 肉漫屋 (rouman5.com / mirror domains discovered from rou.pub/dizhi). */
class RoumanRepository(
    private val blockedWords: () -> List<String> = { emptyList() },
) : ScraperComicService() {
    val sourceId: SourceId = SourceId.Rouman

    private val addressUrl = "https://rou.pub/dizhi"
    private val fallbackHosts = listOf("https://rouman5.com", "https://roum30.xyz", "https://roum29.xyz")
    @Volatile
    private var baseUrl: String = fallbackHosts.first()
    @Volatile
    private var domainLoaded: Boolean = false
    private val http get() = ScraperHttp
    private val homeCache = TimedLruCache<String, List<HomeSection>>(2, 2 * 60_000L)
    private val detailCache = TimedLruCache<String, ComicDetail>(32, 5 * 60_000L)
    private val chapterCache = TimedLruCache<String, ReaderChapter>(24, 3 * 60_000L)
    private val headers = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Accept-Language" to "zh-CN,zh;q=0.9",
    )

    init {
        ExtraImageHosts.rememberReferer(SourceId.Rouman, baseUrl)
    }

    private suspend fun discoverDomain() {
        try {
            val res = http.getResilient(
                primaryUrl = addressUrl,
                headers = headers + ("Referer" to "https://rou.pub/"),
                tag = "rouman-domain",
                attempts = 3,
            )
            if (res.ok) {
                val hosts = Regex("""https?://[A-Za-z0-9.-]+""").findAll(res.body)
                    .map { it.value.trimEnd('/') }
                    .filter { url ->
                        val host = url.substringAfter("://").lowercase()
                        (host.contains("rouman") || Regex("""^roum\d+\.""").containsMatchIn(host)) &&
                            !host.contains("rou.video") && !host.contains("rou.pub") &&
                            !host.contains("advert") && !host.contains("cdn")
                    }
                    .distinct()
                    .toList()
                if (hosts.isNotEmpty()) {
                    baseUrl = hosts.first()
                    ExtraImageHosts.rememberReferer(SourceId.Rouman, baseUrl)
                }
            }
        } catch (_: Exception) {
            // Keep the fallback list.
        }
    }

    private suspend fun fetch(path: String): String {
        if (!domainLoaded) {
            domainLoaded = true
            discoverDomain()
        }
        val candidates = (listOf(baseUrl) + fallbackHosts + extraHosts).distinct()
        val urls = candidates.map { it + path }
        val res = http.getResilient(
            primaryUrl = urls.first(),
            fallbackUrls = urls.drop(1),
            headers = headers,
            tag = "rouman",
            attempts = 5,
        )
        if (res.status == 404) throw Exception("作品不存在或已下架（404）")
        if (!res.ok) throw Exception("请求失败（${res.status}）")
        val workedHost = candidates.firstOrNull { res.url.startsWith("$it/") }
        if (workedHost != null && workedHost != baseUrl) {
            baseUrl = workedHost
            ExtraImageHosts.rememberReferer(SourceId.Rouman, baseUrl)
        }
        return res.body
    }

    private val extraHosts = mutableListOf<String>()

    private fun blocked(card: ComicCard): Boolean {
        val words = blockedWords()
        return words.any { it.isNotBlank() && (card.title.contains(it, true) || card.author.contains(it, true)) }
    }

    private fun parseCards(html: String): List<ComicCard> {
        val result = linkedMapOf<String, ComicCard>()
        val anchorRegex = Regex("""(?is)<a\b([^>]*href="/books/([^"/?#]+)"[^>]*)>(.*?)</a>""")
        val imgRegex = Regex("""(?is)<img\b[^>]*>""")
        val titleRegex = Regex("""(?is)<h3\b[^>]*>(.*?)</h3>""")
        anchorRegex.findAll(html).forEach { match ->
            val attrs = match.groupValues[1]
            val id = htmlDecode(match.groupValues[2]).trim()
            if (id == "new" || id.isBlank()) return@forEach
            if (!attrs.contains("site-comic", ignoreCase = true)) return@forEach
            val inner = match.groupValues[3]
            val img = imgRegex.find(inner)?.value ?: return@forEach
            val cover = htmlAttr(img, "src")?.trim().orEmpty()
            if (cover.isBlank()) return@forEach
            val title = htmlText(titleRegex.find(inner)?.groupValues?.get(1))
                .ifBlank { htmlAttr(img, "alt").orEmpty().trim() }
                .ifBlank { id }
            val card = ComicCard(id = id, title = title, author = "", coverUrl = cover, sourceId = SourceId.Rouman)
            if (!blocked(card)) {
                ExtraImageHosts.remember(SourceId.Rouman, cover)
                result[id] = card
            }
        }
        return result.values.toList()
    }

    override suspend fun homeSections(): Outcome<List<HomeSection>> = runCatchingSource {
        homeCache.get("home")?.let { return@runCatchingSource it }
        val cards = parseCards(fetch("/books"))
        if (cards.isEmpty()) throw Exception("首页解析为空")
        val sections = listOf(
            HomeSection(
                id = "home",
                title = "全部漫画",
                comics = cards,
                source = HomePromoteSection(
                    id = "home",
                    title = "全部漫画",
                    slug = "home",
                    type = "rouman",
                    filterValue = null,
                    content = emptyList(),
                    raw = emptyMap(),
                ),
            ),
        )
        homeCache.put("home", sections)
        sections
    }

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val parts = mutableListOf<String>()
        val raw = category.trim().trim('?', '&')
        if (raw.isNotEmpty()) raw.split('&').filter { it.isNotBlank() }.forEach(parts::add)
        parts.add("page=$page")
        val html = fetch("/books?" + parts.joinToString("&"))
        ComicPage(parseCards(html), null)
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val q = query.trim()
        if (q.isEmpty()) return@runCatchingSource ComicPage(emptyList(), 0)
        val html = fetch("/search?term=${percentEncodeValue(q)}&page=$page")
        ComicPage(parseCards(html), null)
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = runCatchingSource {
        val id = albumId.substringAfterLast('/')
        detailCache.get(id)?.let { return@runCatchingSource it }
        val html = fetch("/books/$id")
        val title = Regex("""(?is)<h1[^>]*>(.*?)</h1>""").find(html)?.let { htmlText(it.groupValues[1]) }
            ?.ifBlank { null }
            ?: Regex("""(?is)<meta\b[^>]*property="og:title"[^>]*content="([^"]*)"""").find(html)?.groupValues?.get(1)?.substringBefore(" - ")?.trim()
            ?: id
        val cover = Regex("""(?is)<meta\b[^>]*property="og:image"[^>]*content="([^"]*)"""").find(html)?.groupValues?.get(1)?.trim().orEmpty()
            .ifBlank {
                Regex("""(?is)<img\b[^>]*src="([^"]*kelv47[^"]*)"""").find(html)?.groupValues?.get(1)?.trim().orEmpty()
            }
        ExtraImageHosts.remember(SourceId.Rouman, cover)
        val description = Regex("""(?is)<meta\b[^>]*name="description"[^>]*content="([^"]*)"""").find(html)
            ?.groupValues?.get(1)?.let(::htmlDecode)?.trim().orEmpty()
            .ifBlank {
                Regex("""(?is)<div[^>]*class="[^"]*site-book-synopsis[^"]*"[^>]*>(.*?)</div>""").find(html)
                    ?.let { htmlText(it.groupValues[1]) }.orEmpty()
            }
        val meta = linkedMapOf<String, String>()
        Regex("""(?is)<dt[^>]*>(.*?)</dt>\s*<dd[^>]*>(.*?)</dd>""").findAll(html).forEach { m ->
            val key = htmlText(m.groupValues[1])
            val value = htmlText(m.groupValues[2])
            if (key.isNotEmpty()) meta[key] = value
        }
        val authors = meta["作者"]?.split(' ', '/', '，', ',')
            ?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
        val tags = listOfNotNull(
            meta["地區"]?.takeIf { it.isNotBlank() },
            meta["狀態"]?.substringBefore('·')?.trim()?.takeIf { it.isNotBlank() },
        )

        val chapterMap = linkedMapOf<Int, String>()
        val chRegex = Regex("""(?is)<a\b[^>]*href="/books/${Regex.escape(id)}/(\d+)"[^>]*>(.*?)</a>""")
        chRegex.findAll(html).forEach { m ->
            val order = m.groupValues[1].toIntOrNull() ?: return@forEach
            val inner = m.groupValues[2]
            val name = Regex("""(?is)<span\b[^>]*>(.*?)</span>""").find(inner)?.let { htmlText(it.groupValues[1]) }
                ?.ifBlank { null } ?: htmlText(inner)
            if (name.isNotBlank()) chapterMap[order] = name
        }
        val chapters = chapterMap.entries.sortedBy { it.key }.mapIndexed { index, (order, name) ->
            ComicChapter(id = "$id/$order", number = index + 1, name = name)
        }.ifEmpty { listOf(ComicChapter(id = "$id/0", number = 1, name = "开始阅读")) }
        val related = parseCards(html).filterNot { it.id == id }.take(12)

        val detail = ComicDetail(
            id = id,
            title = title,
            authors = authors,
            description = description,
            coverUrl = cover,
            pageCount = null,
            views = null,
            likes = null,
            commentCount = null,
            tags = tags,
            works = emptyList(),
            actors = emptyList(),
            chapters = chapters,
            related = related,
            favorite = false,
            liked = false,
            sourceId = SourceId.Rouman,
        )
        detailCache.put(id, detail)
        detail
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = runCatchingSource {
        val parts = chapterId.split("/", limit = 2)
        if (parts.size != 2) throw Exception("章节编号无效")
        chapterCache.get(chapterId)?.let { return@runCatchingSource it }
        val bookId = parts[0]
        val index = parts[1]
        val html = fetch("/books/$bookId/$index").replace("\\/", "/")
        val decodedUrls = linkedMapOf<String, String>() // decoded s3 path -> url
        Regex("""https://[^"'\s<>\\]+""").findAll(html).forEach { match ->
            val url = match.value.trim().trimEnd('\\', '"', '\'', ',', ')', ']')
            if (!Regex("""\.(?:webp|jpe?g|png)(?:\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(url)) return@forEach
            val pathOnly = url.substringBefore('?').substringBefore('#')
            val segments = pathOnly.substringAfter("://").split('/')
            for (segment in segments) {
                val token = segment.substringBeforeLast('.')
                if (token.length < 16) continue
                val decoded = decodeB64Flexible(token) ?: continue
                if (!decoded.startsWith("s3://rouman/images/$bookId/")) continue
                if (decoded.endsWith("/cover.jpg") || decoded.endsWith("/cover.webp")) continue
                if (decoded.endsWith(".webp") || decoded.endsWith(".jpg") || decoded.endsWith(".jpeg") || decoded.endsWith(".png")) {
                    if (decoded !in decodedUrls) decodedUrls[decoded] = url
                }
                break
            }
        }
        val urls = decodedUrls.entries.sortedBy { it.key }.map { it.value }.distinct()
        if (urls.isEmpty()) throw Exception("该章节没有可显示的页面")
        urls.forEach { ExtraImageHosts.remember(SourceId.Rouman, it) }
        val imageHeaders = ExtraImageHosts.headersFor(SourceId.Rouman)
        val pages = urls.mapIndexed { i, url ->
            ReaderPage(i, url, extraIdentityPlan(url, roumanSegmentCount(url)), imageHeaders, SourceId.Rouman)
        }
        ReaderChapter(chapterId, pages, SourceId.Rouman).also { chapterCache.put(chapterId, it) }
    }

    /** Rouman images with /sr:1/ are band-scrambled; the site derives the band count from MD5 of the decoded path. */
    private fun roumanSegmentCount(url: String): Int {
        if (!url.contains("/sr:1/")) return 1
        val path = url.substringBefore('?').substringBefore('#')
        val last = path.substringAfterLast('/')
        if (last.isBlank()) return 1
        val token = last.substringBeforeLast('.')
        if (token.isBlank()) return 1
        val bytes = decodeAnyBase64(token) ?: return 1
        val raw = runCatching { bytes.decodeToString() }.getOrNull() ?: return 1
        if (!raw.startsWith("s3://")) return 1
        val md5 = JmxHash.md5Hex(raw)
        val value = md5.takeLast(2).toIntOrNull(16) ?: return 1
        return value % 10 + 5
    }

    override suspend fun lines(): Outcome<LineState> = runCatchingSource {
        fetch("/books")
        simpleLines(baseUrl.toHttpUrlHost(), { 0L })
    }

    override suspend fun probeApiHosts(): List<LineProbe> =
        (listOf(baseUrl) + fallbackHosts).distinct().map { host ->
            LineProbe(host.toHttpUrlHost(), timedProbe { http.get("$host/books", headers, tag = "rouman-probe") })
        }

    override fun useApiHost(host: String?): Outcome<Unit> {
        if (host == null || host.isBlank()) return Outcome.Ok(Unit)
        val normalized = if (host.startsWith("http")) host.trimEnd('/') else "https://${host.trim().trimEnd('/')}"
        if (!normalized.contains("rouman", true) && !normalized.contains("roum", true)) {
            return Outcome.Err("无效的线路地址")
        }
        baseUrl = normalized
        domainLoaded = true
        extraHosts.add(normalized)
        ExtraImageHosts.rememberReferer(SourceId.Rouman, baseUrl)
        return Outcome.Ok(Unit)
    }

    private fun decodeB64Flexible(input: String): String? {
        val bytes = decodeAnyBase64(input) ?: return null
        if (bytes.isEmpty()) return null
        bytes.forEach { if ((it.toInt() and 0xFF) > 0x7F) return null }
        return bytes.decodeToString()
    }

    private fun decodeAnyBase64(input: String): ByteArray? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val out = ArrayList<Byte>(input.length * 3 / 4 + 3)
        var buffer = 0
        var bits = 0
        for (ch in input) {
            if (ch == '=' || ch == '\n' || ch == '\r' || ch == ' ' || ch == '\t') continue
            val v = when (ch) {
                '+', '-' -> 62
                '/', '_' -> 63
                else -> alphabet.indexOf(ch)
            }
            if (v < 0) continue
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.add(((buffer shr bits) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}
