package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Categories shown in the Baozimh browse pane (path under baozimh.org). */
val BaozimhBrowseTabs: List<Pair<String, String>> = listOf(
    "全部" to "/manga",
    "韩漫" to "/manga-genre/kr",
    "热门" to "/manga-genre/hots",
    "国漫" to "/manga-genre/cn",
    "日漫" to "/manga-genre/jp",
    "欧美" to "/manga-genre/ou-mei",
    "其他" to "/manga-genre/qita",
    "热血" to "/manga-tag/rexue",
    "恋爱" to "/manga-tag/lianai",
    "奇幻" to "/manga-tag/qihuan",
    "穿越" to "/manga-tag/chuanyue",
    "系统" to "/manga-tag/xitong",
    "复仇" to "/manga-tag/fuchou",
    "古风" to "/manga-tag/gufeng",
    "校园" to "/manga-tag/xiaoyuan",
    "悬疑" to "/manga-tag/xuanyi",
)

/** G站漫画 browse tabs (GoDa network G-mh front end). */
val GmhBrowseTabs: List<Pair<String, String>> = listOf(
    "全部" to "/manga",
    "韩漫" to "/manga-genre/kr",
    "国漫" to "/manga-genre/cn",
    "日漫" to "/manga-genre/jp",
    "热门" to "/hots",
    "最新" to "/newss",
    "日榜" to "/dayup",
)

/** GoDa-network sources: 包子漫画 (baozimh.org) and G社漫画 (m.g-mh.org). */
class BaozimhRepository(
    private val blockedWords: () -> List<String> = { emptyList() },
    val sourceId: SourceId = SourceId.Baozimh,
    private val baseUrl: String = "https://baozimh.org",
    private val baseHosts: List<String> = listOf("https://baozimh.org", "https://bzmh.org"),
    private val apiHosts: List<String> = listOf("https://v2.apikk.top/api/v2", "https://api-get-v3.mgsearcher.com/api/v2"),
    private val imageHost: String = "https://c-nd3-1.6wm.top",
) : ScraperComicService() {
    private val http get() = ScraperHttp
    private val detailCache = TimedLruCache<String, ComicDetail>(32, 5 * 60_000L)
    private val homeCache = TimedLruCache<String, List<HomeSection>>(2, 2 * 60_000L)
    private val chapterCache = TimedLruCache<String, ReaderChapter>(24, 3 * 60_000L)

    private val pageHeaders = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Referer" to "$baseUrl/",
        "Accept-Language" to "zh-CN,zh;q=0.9",
    )
    private val apiHeaders = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Referer" to "$baseUrl/",
        "Accept" to "application/json, text/plain, */*",
    )

    init {
        ExtraImageHosts.remember(sourceId, imageHost)
        ExtraImageHosts.rememberReferer(sourceId, baseUrl)
    }

    private suspend fun getPage(path: String): String {
        val urls = baseHosts.map { if (path.startsWith("http")) path else it + path }
        val res = http.getResilient(
            primaryUrl = urls.first(),
            fallbackUrls = urls.drop(1),
            headers = pageHeaders,
            tag = "baozimh-page",
            attempts = 6,
        )
        if (res.status == 404) throw Exception("作品不存在或已下架（404）")
        if (!res.ok) throw Exception("页面请求失败（${res.status}）")
        return res.body
    }

    private suspend fun getApi(path: String, tag: String = "baozimh-api"): String {
        val urls = apiHosts.map { it + path }
        val res = http.getResilient(
            primaryUrl = urls.first(),
            fallbackUrls = urls.drop(1),
            headers = apiHeaders,
            tag = tag,
            attempts = 6,
        )
        if (!res.ok) throw Exception("章节接口请求失败（${res.status}）")
        return res.body
    }

    private fun blocked(card: ComicCard): Boolean {
        val words = blockedWords()
        return words.any { it.isNotBlank() && (card.title.contains(it, true) || card.author.contains(it, true)) }
    }

    private fun parseCards(html: String): List<ComicCard> {
        val linkRegex = Regex("""(?is)<a\b[^>]*href="(/manga/[^"/?#]+)"[^>]*>(.*?)</a>""")
        val imgRegex = Regex("""(?is)<img\b[^>]*>""")
        val titleRegex = Regex("""(?is)<h3\b[^>]*>(.*?)</h3>""")
        return linkRegex.findAll(html).mapNotNull { match ->
            val href = match.groupValues[1]
            val slug = href.substringAfterLast('/')
            val inner = match.groupValues[2]
            val img = imgRegex.find(inner)?.value ?: return@mapNotNull null
            val rawCover = htmlAttr(img, "src") ?: htmlAttr(img, "data-src") ?: return@mapNotNull null
            val cover = if (rawCover.startsWith("//")) "https:$rawCover" else rawCover
            if (cover.isBlank()) return@mapNotNull null
            val title = htmlText(titleRegex.find(inner)?.groupValues?.get(1))
                .ifBlank { htmlAttr(img, "alt").orEmpty().trim() }
                .ifBlank { slug }
            ExtraImageHosts.remember(sourceId, cover)
            ComicCard(id = slug, title = title, author = "", coverUrl = cover, sourceId = sourceId)
        }.distinctBy { it.id }.filterNot(::blocked).toList()
    }

    private fun parseJson(body: String): JsonObject =
        CopyMangaJson.parse(body).obj() ?: throw Exception("服务器返回了无法解析的内容")

    override suspend fun homeSections(): Outcome<List<HomeSection>> = runCatchingSource {
        homeCache.get("home")?.let { return@runCatchingSource it }
        val html = getPage("/")
        val cards = parseCards(html)
        if (cards.isEmpty()) throw Exception("首页解析为空")
        val sections = listOf(
            HomeSection(
                id = "home",
                title = "推荐",
                comics = cards,
                source = HomePromoteSection(
                    id = "home",
                    title = "推荐",
                    slug = "home",
                    type = "baozimh",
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
        val path = category.ifBlank { "/manga" }.let { if (it.startsWith("/")) it else "/$it" }
        val html = getPage(if (page <= 1) path else "$path/page/$page")
        val cards = parseCards(html)
        ComicPage(cards, null)
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val q = query.trim()
        if (q.isEmpty()) return@runCatchingSource ComicPage(emptyList(), 0)
        val html = getPage("/s/${percentEncodeValue(q)}?page=$page")
        ComicPage(parseCards(html), null)
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = runCatchingSource {
        val slug = albumId.substringAfterLast('/')
        detailCache.get(slug)?.let { return@runCatchingSource it }
        val html = getPage("/manga/$slug")
        val mid = Regex("""data-mid="([^"]+)"""").find(html)?.groupValues?.get(1)
            ?: throw Exception("无法获取漫画ID")
        val titleMatch = Regex("""(?is)<h1\b[^>]*class="[^"]*text-xl[^"]*"[^>]*>(.*?)</h1>""").find(html)
            ?: Regex("""(?is)<h1\b[^>]*>(.*?)</h1>""").find(html)
        val title = htmlText(titleMatch?.groupValues?.get(1)).ifBlank { slug }
        val coverImg = Regex("""(?is)<img\b[^>]*class="[^"]*object-cover[^"]*"[^>]*>""").find(html)?.value
            ?: Regex("""(?is)<img\b[^>]*class="[^"]*card[^"]*"[^>]*>""").find(html)?.value
        val rawCover = coverImg?.let { htmlAttr(it, "src") }.orEmpty()
        val metaCover = Regex("""(?is)<meta[^>]+(?:property|name)="og:image"[^>]+content="([^"]+)"|(?is)<meta[^>]+content="([^"]+)"[^>]+(?:property|name)="og:image""").find(html)
            ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()
        val rawCoverValue = rawCover.ifBlank { metaCover }
        val cover = if (rawCoverValue.startsWith("//")) "https:$rawCoverValue" else rawCoverValue
        val description = Regex("""(?is)<p\b[^>]*class="[^"]*text-medium[^"]*"[^>]*>(.*?)</p>""").find(html)
            ?.let { htmlText(it.groupValues[1]) }
            ?.ifBlank { null }
            ?: Regex("""(?is)<meta[^>]+name="description"[^>]+content="([^"]+)"|(?is)<meta[^>]+content="([^"]+)"[^>]+name="description""").find(html)
                ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()
        ExtraImageHosts.remember(sourceId, cover)

        val chapters = mutableListOf<ComicChapter>()
        val apiBody = getApi("/manga/get?mid=$mid&mode=all&t=${com.jmcomiccu.platform.platformCurrentTimeMillis()}")
        val data = parseJson(apiBody).obj("data")
        val chapterList = data?.arr("chapters").orEmpty()
        chapterList.forEachIndexed { index, el ->
            val ch = el.obj() ?: return@forEachIndexed
            val chId = ch.str("id") ?: return@forEachIndexed
            val titleText = ch.obj("attributes")?.str("title")?.trim().orEmpty().ifBlank { "第${index + 1}话" }
            val order = ch.obj("attributes")?.int("order") ?: (index + 1)
            chapters.add(ComicChapter(id = "$mid@$chId", number = order, name = titleText))
        }
        val related = parseCards(html).filterNot { it.id == slug }.take(12)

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
            chapters = chapters,
            related = related,
            favorite = false,
            liked = false,
            sourceId = sourceId,
        )
        detailCache.put(slug, detail)
        detail
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = runCatchingSource {
        val parts = chapterId.split("@", limit = 2)
        if (parts.size != 2) throw Exception("章节编号无效")
        val mid = parts[0]
        val chId = parts[1]
        chapterCache.get(chapterId)?.let { return@runCatchingSource it }
        val body = getApi("/chapter/getinfo?m=$mid&c=$chId", tag = "baozimh-chapter")
        val root = parseJson(body)
        val info = root.obj("data")?.obj("info") ?: throw Exception("章节图片数据为空")
        val imagesObj = info.obj("images") ?: throw Exception("章节图片数据为空")
        val raw = imagesObj.get("images") ?: throw Exception("章节图片数据为空")
        val paths: List<String> = when {
            raw is JsonArray -> raw.mapNotNull { it.text() }
            else -> decodeChapterImages(raw.text() ?: throw Exception("章节图片数据为空"))
        }
        val line = imagesObj.int("line") ?: 3
        val host = if (line == 2) "https://c-nd2-1.6wm.top" else imageHost
        ExtraImageHosts.remember(sourceId, host)
        val urls = paths.mapNotNull { path ->
            val p = path.trim()
            when {
                p.startsWith("http://") || p.startsWith("https://") || p.startsWith("//") -> cleanAbsoluteUrl(p)
                p.isNotBlank() -> host + (if (p.startsWith("/")) p else "/$p")
                else -> null
            }
        }.distinct()
        if (urls.isEmpty()) throw Exception("该章节没有可显示的页面")
        val headers = ExtraImageHosts.headersFor(sourceId)
        val pages = urls.mapIndexed { index, url ->
            ReaderPage(index, url, extraIdentityPlan(url), headers, sourceId)
        }
        ReaderChapter(chapterId, pages, sourceId).also { chapterCache.put(chapterId, it) }
    }

    override suspend fun hotTags(): Outcome<List<String>> = Outcome.Ok(emptyList())

    override suspend fun lines(): Outcome<LineState> = runCatchingSource {
        getPage("/")
        simpleLines(baseUrl.substringAfter("://").substringBefore("/"), { 0L })
    }

    override suspend fun probeApiHosts(): List<LineProbe> =
        baseHosts.map { host -> LineProbe(host.toHttpUrlHost(), timedProbe { http.get("$host/", pageHeaders, tag = "baozimh-probe") }) }

    private fun decodeChapterImages(input: String): List<String> {
        val prefix = "J7r"
        val suffix = "nQ"
        val marker1 = "kD"
        val marker2 = "W4s"
        if (!input.startsWith(prefix) || !input.endsWith(suffix)) throw Exception("未知的章节数据格式")
        val body = input.substring(prefix.length, input.length - suffix.length)
        val payloadLen = body.length - marker1.length - marker2.length
        if (payloadLen <= 0) throw Exception("未知的章节数据格式")
        val aLen = payloadLen / 3
        val bLen = (payloadLen - aLen) / 2
        val cLen = payloadLen - aLen - bLen
        val part1 = body.substring(0, bLen)
        val m1 = body.substring(bLen, bLen + marker1.length)
        val part2 = body.substring(bLen + marker1.length, bLen + marker1.length + cLen)
        val m2 = body.substring(bLen + marker1.length + cLen, bLen + marker1.length + cLen + marker2.length)
        val part3 = body.substring(bLen + marker1.length + cLen + marker2.length)
        if (m1 != marker1 || m2 != marker2 || part3.length != aLen) throw Exception("未知的章节数据格式")
        val reordered = part3 + part1 + part2
        val unzig = buildString(reordered.length) {
            var block = 0
            var i = 0
            while (i < reordered.length) {
                val end = minOf(i + 7, reordered.length)
                val chunk = reordered.substring(i, end)
                append(if (block % 2 == 1) chunk.reversed() else chunk)
                i += 7
                block++
            }
        }
        val std = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val custom = "_-9876543210abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val table = IntArray(128) { -1 }
        for (i in custom.indices) table[custom[i].code] = std[i].code
        val mapped = buildString(unzig.length) {
            unzig.forEach { ch ->
                val code = ch.code
                if (code >= table.size || table[code] < 0) throw Exception("无效的章节数据字符")
                append(table[code].toChar())
            }
        }
        val bytes = decodeBase64Url(mapped)
        val json = bytes.decodeToString()
        val parsed = CopyMangaJson.parse(json) as? JsonArray ?: throw Exception("章节图片数据格式错误")
        return parsed.mapNotNull { element ->
            when (element) {
                is JsonObject -> element.str("url")
                else -> element.text()
            }?.takeIf { it.isNotBlank() }
        }
    }

    private fun decodeBase64Url(input: String): ByteArray {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val out = ArrayList<Byte>(input.length * 3 / 4 + 3)
        var buffer = 0
        var bits = 0
        for (ch in input) {
            if (ch == '=' || ch == '\n' || ch == '\r' || ch == ' ') continue
            val v = alphabet.indexOf(ch)
            if (v < 0) throw Exception("无效的章节数据字符")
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
