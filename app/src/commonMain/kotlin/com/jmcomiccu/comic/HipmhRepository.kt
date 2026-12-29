package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Categories for the Hipmh browse pane; values are API query fragments. */
val HipmhBrowseTabs: List<Pair<String, String>> = listOf(
    "全部" to "",
    "国漫" to "category=2",
    "日漫" to "category=3",
    "韩漫" to "category=1",
    "连载中" to "status=ongoing",
    "已完结" to "status=completed",
    "恋爱" to "genre=6",
    "奇幻" to "genre=8",
    "穿越" to "genre=20",
    "热血" to "genre=33",
    "复仇" to "genre=31",
    "系统" to "genre=67",
    "校园" to "genre=132",
    "搞笑" to "genre=4",
    "悬疑" to "genre=2",
    "冒险" to "genre=38",
)

/** 嬉皮漫畫 (m.hipmh.com) — uses the public API directly, no reader site needed. */
class HipmhRepository(
    private val blockedWords: () -> List<String> = { emptyList() },
) : ScraperComicService() {
    val sourceId: SourceId = SourceId.Hipmh

    private val mainHost = "https://m.hipmh.com"
    private val apiHost = "https://hipapi1.s3file.top"
    private val coverHost = "https://cover.s3imgs.top"
    private val imgHostLine1 = "https://hip-tx-1.s3imgs.top"
    private val imgHostLine2 = "https://hip-cf-1.s3imgs.top"
    private val imgHostLine1s = "https://hip-tx-s1.s3imgs.top"
    private val http get() = ScraperHttp
    private val homeCache = TimedLruCache<String, List<HomeSection>>(2, 2 * 60_000L)
    private val detailCache = TimedLruCache<String, ComicDetail>(40, 5 * 60_000L)
    private val chapterCache = TimedLruCache<String, ReaderChapter>(24, 3 * 60_000L)

    private val htmlHeaders = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Accept-Language" to "zh-CN,zh;q=0.9",
    )
    private val apiHeaders = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Accept" to "application/json, text/plain, */*",
        "Accept-Language" to "zh-CN,zh;q=0.9",
        "Origin" to mainHost,
        "Referer" to "$mainHost/",
    )

    init {
        ExtraImageHosts.remember(SourceId.Hipmh, coverHost)
        ExtraImageHosts.remember(SourceId.Hipmh, imgHostLine1)
        ExtraImageHosts.remember(SourceId.Hipmh, imgHostLine2)
        ExtraImageHosts.remember(SourceId.Hipmh, imgHostLine1s)
        ExtraImageHosts.rememberReferer(SourceId.Hipmh, mainHost)
    }

    private fun blocked(card: ComicCard): Boolean {
        val words = blockedWords()
        return words.any { it.isNotBlank() && (card.title.contains(it, true) || card.author.contains(it, true)) }
    }

    private fun coverUrl(raw: String?): String? {
        val value = raw?.trim()?.ifBlank { null } ?: return null
        return when {
            value.startsWith("//") -> "https:$value"
            value.startsWith("http://") || value.startsWith("https://") -> value
            else -> coverHost + (if (value.startsWith("/")) value else "/$value")
        }
    }

    private fun cardFromJson(item: JsonObject): ComicCard? {
        val id = (item.str("id") ?: item.str("mid"))?.trim().orEmpty()
        val title = item.str("title")?.trim().orEmpty()
        if (id.isEmpty() || title.isEmpty()) return null
        val cover = coverUrl(item.str("vertical_image_url") ?: item.str("cover_image_url")) ?: ""
        if (cover.isNotBlank()) ExtraImageHosts.remember(SourceId.Hipmh, cover)
        val authors = mutableListOf<String>()
        item.arr("author_names")?.forEach { el -> el.text()?.trim()?.takeIf { it.isNotEmpty() }?.let(authors::add) }
        if (authors.isEmpty()) {
            item.arr("authors")?.forEach { el ->
                val name = el.obj()?.str("name")?.trim() ?: el.text()?.trim()
                if (!name.isNullOrEmpty() && name !in authors) authors.add(name)
            }
        }
        if (authors.isEmpty()) item.str("author")?.trim()?.takeIf { it.isNotEmpty() }?.let(authors::add)
        val card = ComicCard(id = id, title = title, author = authors.joinToString(" / "), coverUrl = cover, sourceId = SourceId.Hipmh)
        return card.takeIf { !blocked(it) }
    }

    private fun parseHtmlCards(html: String): List<ComicCard> {
        val result = linkedMapOf<String, ComicCard>()
        val anchorRegex = Regex("""(?is)<a\b[^>]*href="/works/([^"/?#]+)"[^>]*>(.*?)</a>""")
        val imgRegex = Regex("""(?is)<img\b[^>]*>""")
        val titleRegex = Regex("""(?is)<(?:h[1-6]|p|div)\b[^>]*class="[^"]*(?:title|font-medium|font-semibold)[^"]*"[^>]*>(.*?)</(?:h[1-6]|p|div)>""")
        anchorRegex.findAll(html).forEach { match ->
            val id = htmlDecode(match.groupValues[1]).trim()
            val inner = match.groupValues[2]
            val img = imgRegex.find(inner)?.value ?: return@forEach
            val rawCover = htmlAttr(img, "data-real-cover")?.takeIf { it.isNotBlank() }
                ?: htmlAttr(img, "data-src")?.takeIf { it.isNotBlank() }
                ?: htmlAttr(img, "src")
            if (rawCover.isNullOrBlank() || rawCover.contains("img_thumbnail") || rawCover.contains(".svg") || rawCover.startsWith("data:") || rawCover.contains("/banner/")) return@forEach
            val cover = coverUrl(rawCover) ?: return@forEach
            val title = htmlText(titleRegex.find(inner)?.groupValues?.get(1))
                .ifBlank { htmlAttr(img, "alt").orEmpty().trim() }
                .ifBlank { id }
            if (id in result) return@forEach
            val card = ComicCard(id = id, title = title, author = "", coverUrl = cover, sourceId = SourceId.Hipmh)
            if (!blocked(card)) {
                ExtraImageHosts.remember(SourceId.Hipmh, cover)
                result[id] = card
            }
        }
        return result.values.toList()
    }

    private fun pageJson(body: String): JsonObject =
        CopyMangaJson.parse(body).obj() ?: throw Exception("服务器返回了无法解析的内容")

    private fun apiCardsFrom(data: JsonObject, listKey: String): List<ComicCard> =
        data.arr(listKey).orEmpty().mapNotNull { it.obj()?.let(::cardFromJson) }

    override suspend fun homeSections(): Outcome<List<HomeSection>> = runCatchingSource {
        homeCache.get("home")?.let { return@runCatchingSource it }
        val res = http.getResilient(
            "$apiHost/v1/mangas?page=1&per_page=30&sort=updated",
            headers = apiHeaders,
            tag = "hipmh-home",
            attempts = 4,
        )
        if (!res.ok) throw Exception("请求失败（${res.status}）")
        val data = pageJson(res.body).obj("data") ?: throw Exception("首页数据为空")
        val cards = apiCardsFrom(data, "items")
        if (cards.isEmpty()) throw Exception("首页解析为空")
        val sections = listOf(
            HomeSection(
                id = "home",
                title = "首页",
                comics = cards,
                source = HomePromoteSection(
                    id = "home",
                    title = "首页",
                    slug = "home",
                    type = "hipmh",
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
        val sort = when (order) {
            "mv", "popular", "ld" -> "popular"
            "latest", "new" -> "latest"
            else -> "updated"
        }
        val query = buildString {
            append("page=$page&per_page=30&sort=$sort")
            val extra = category.trim()
            if (extra.isNotEmpty()) append('&').append(extra)
        }
        val res = http.getResilient("$apiHost/v1/mangas?$query", headers = apiHeaders, tag = "hipmh-browse", attempts = 4)
        if (!res.ok) throw Exception("请求失败（${res.status}）")
        val data = pageJson(res.body).obj("data") ?: throw Exception("列表数据为空")
        ComicPage(apiCardsFrom(data, "items"), data.int("total"))
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val q = query.trim()
        if (q.isEmpty()) return@runCatchingSource ComicPage(emptyList(), 0)
        val res = http.getResilient(
            "$apiHost/v1/search?q=${percentEncodeValue(q)}&page=$page&page_size=20",
            headers = apiHeaders,
            tag = "hipmh-search",
            attempts = 4,
        )
        if (!res.ok) throw Exception("请求失败（${res.status}）")
        val data = pageJson(res.body).obj("data") ?: throw Exception("搜索数据为空")
        val total = data.int("total") ?: data.int("total_pages")?.times(20)
        ComicPage(apiCardsFrom(data, "data"), total)
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = runCatchingSource {
        val id = albumId.substringAfterLast('/')
        detailCache.get(id)?.let { return@runCatchingSource it }
        val res = http.getResilient(
            "$mainHost/works/$id",
            headers = htmlHeaders,
            tag = "hipmh-detail",
            attempts = 4,
        )
        if (res.status == 404) throw Exception("作品不存在或已下架（404）")
        if (!res.ok) throw Exception("请求失败（${res.status}）")
        val html = res.body
        val configTag = Regex("""(?is)<div\b[^>]*id="chapters-config"[^>]*>""").find(html)?.value
            ?: throw Exception("无法解析作品信息")
        val mid = htmlAttr(configTag, "data-mid")?.trim().orEmpty().ifBlank { throw Exception("无法获取漫画ID") }
        val title = htmlAttr(configTag, "data-title")?.trim().orEmpty()
            .ifBlank { Regex("""(?is)<title[^>]*>(.*?)</title>""").find(html)?.let { htmlText(it.groupValues[1]).substringBefore(" - ").trim() }.orEmpty() }
            .ifBlank { id }
        val cover = coverUrl(htmlAttr(configTag, "data-cover"))
            ?: Regex("""(?is)<meta\b[^>]*property="og:image"[^>]*content="([^"]+)"""").find(html)?.groupValues?.get(1)?.let(::coverUrl)
            ?: ""
        ExtraImageHosts.remember(SourceId.Hipmh, cover)
        val description = Regex("""(?is)<meta\b[^>]*name="description"[^>]*content="([^"]*)"""").find(html)
            ?.groupValues?.get(1)?.let(::htmlDecode)?.trim().orEmpty()
        val authors = Regex("""(?is)<a\b[^>]*href="/author/[^"]*"[^>]*>(.*?)</a>""").findAll(html)
            .map { htmlText(it.groupValues[1]) }.filter { it.isNotBlank() }.toList().distinct()
        val tags = Regex("""(?is)<a\b[^>]*href="/(?:genre|tag)/[^"]*"[^>]*>(.*?)</a>""").findAll(html)
            .map { htmlText(it.groupValues[1]) }.filter { it.isNotBlank() }.toList().distinct()

        val firstPage = fetchChapterPage(mid, 1)
        val totalPages = firstPage.first
        val pageItems = mutableListOf<Pair<Int, List<JsonObject>>>()
        pageItems.add(1 to firstPage.second)
        if (totalPages > 1) {
            val remaining = (2..minOf(totalPages, 60)).toList()
            for (chunk in remaining.chunked(4)) {
                val results = coroutineScope {
                    chunk.map { page -> async { page to fetchChapterPage(mid, page).second } }.awaitAll()
                }
                pageItems.addAll(results)
            }
        }
        val chapters = mutableListOf<ComicChapter>()
        pageItems.forEach { (page, items) ->
            items.forEachIndexed { idx, obj ->
                val hid = obj.str("hid")?.trim().orEmpty()
                if (hid.isEmpty()) return@forEachIndexed
                val num = obj.int("chapter_number") ?: ((page - 1) * 50 + idx + 1)
                var name = obj.str("title")?.trim().orEmpty()
                if (name.isEmpty()) name = "第${num}话"
                else if (!name.startsWith(num.toString())) name = "第${num}话 $name"
                chapters.add(ComicChapter(id = hid, number = num, name = name))
            }
        }
        if (chapters.isEmpty()) throw Exception("该作品暂无章节")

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
            related = emptyList(),
            favorite = false,
            liked = false,
            sourceId = SourceId.Hipmh,
        )
        detailCache.put(id, detail)
        detail
    }

    private suspend fun fetchChapterPage(mid: String, page: Int): Pair<Int, List<JsonObject>> {
        val res = http.getResilient(
            "$apiHost/v1/manga/chapters?mid=${percentEncodeValue(mid)}&page=$page&per_page=50&order=asc",
            headers = apiHeaders,
            tag = "hipmh-chapters",
            attempts = 4,
        )
        if (!res.ok) throw Exception("章节请求失败（${res.status}）")
        val data = pageJson(res.body).obj("data") ?: throw Exception("章节数据为空")
        val items = data.arr("items").orEmpty().mapNotNull { it.obj() }
        return (data.int("total_pages") ?: page) to items
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = runCatchingSource {
        val apiHid = toApiHid(chapterId)
        if (apiHid.isEmpty()) throw Exception("章节编号无效")
        chapterCache.get(chapterId)?.let { return@runCatchingSource it }
        val res = http.getResilient(
            "$apiHost/v2/chapter?hid=${percentEncodeValue(apiHid)}",
            headers = apiHeaders,
            tag = "hipmh-chapter",
            attempts = 4,
        )
        if (res.status == 404 || res.status == 410) throw Exception("该章节已失效")
        if (!res.ok) throw Exception("请求失败（${res.status}）")
        val data = pageJson(res.body).obj("data") ?: throw Exception("章节图片数据为空")
        val raw = data.str("images") ?: throw Exception("章节图片数据为空")
        var list = decodeChapterImages(raw)
        if (list.isEmpty()) throw Exception("该章节没有可显示的页面")
        val noise = noiseIndex(data.int("order_id") ?: -1, data.int("sid") ?: -1, list.size)
        if (noise in list.indices) list = list.filterIndexed { index, _ -> index != noise }
        val host = imageHostFor(data.int("line"))
        ExtraImageHosts.remember(SourceId.Hipmh, host)
        val headers = ExtraImageHosts.headersFor(SourceId.Hipmh)
        val urls = list.mapNotNull { path ->
            val p = path.trim()
            when {
                p.startsWith("//") -> "https:$p"
                p.startsWith("http://") || p.startsWith("https://") -> p
                p.isNotBlank() -> host + (if (p.startsWith("/")) p else "/$p")
                else -> null
            }
        }.distinct()
        if (urls.isEmpty()) throw Exception("该章节没有可显示的页面")
        val pages = urls.mapIndexed { index, url ->
            ReaderPage(index, url, extraIdentityPlan(url), headers, SourceId.Hipmh)
        }
        ReaderChapter(chapterId, pages, SourceId.Hipmh).also { chapterCache.put(chapterId, it) }
    }

    override suspend fun lines(): Outcome<LineState> = runCatchingSource {
        val res = http.getResilient("$mainHost/", headers = htmlHeaders, tag = "hipmh-lines", attempts = 3)
        if (!res.ok) throw Exception("请求失败（${res.status}）")
        simpleLines("m.hipmh.com", { 0L })
    }

    override suspend fun probeApiHosts(): List<LineProbe> =
        listOf(LineProbe("m.hipmh.com", timedProbe { http.get("$mainHost/", htmlHeaders, tag = "hipmh-probe") }))

    private fun imageHostFor(line: Int?): String = when (line) {
        9 -> imgHostLine1s
        // Both hip-cf-1 and hip-tx-1 serve the same paths; the image interceptor fails over between them.
        else -> imgHostLine2
    }

    private fun toApiHid(epId: String): String {
        var s = epId.trim()
        val hit = Regex("""/chapter/([^/?#]+)""").find(s)
        if (hit != null) s = hit.groupValues[1]
        if (!Regex("""^[A-Za-z0-9_\-]+$""").matches(s)) return ""
        var apiOnly = ""
        for (k in 1 until s.length - 1) {
            val head = decodeB64UrlAscii(s.substring(0, k)) ?: continue
            val tail = decodeB64UrlAscii(s.substring(k + 1)) ?: continue
            if (!Regex("""^\d+:\d+(\.\d+)?$""").matches(tail)) continue
            val m = Regex("""^m:(\d+)-c:(\d+)$""").find(head)
            if (m != null) return encodeB64UrlAscii("c:${m.groupValues[2]}") + "-" + s.substring(k + 1)
            if (Regex("""^c:\d+$""").matches(head)) apiOnly = s
        }
        return apiOnly
    }

    private fun decodeChapterImages(payload: String): List<String> {
        val text = decodePayload(payload)
        val parsed = CopyMangaJson.parse(text) as? JsonArray ?: throw Exception("章节图片数据格式错误")
        return parsed.mapNotNull { el -> el.text()?.trim()?.takeIf { it.isNotEmpty() } }
    }

    private fun decodePayload(payload: String): String {
        val prefix = "qM9"
        val suffix = "Z7"
        val sep = "Vx"
        val suffix2 = "pL0"
        if (!payload.startsWith(prefix) || !payload.endsWith(suffix)) throw Exception("未知的章节数据格式")
        val body = payload.substring(prefix.length, payload.length - suffix.length)
        val n = body.length - sep.length - suffix2.length
        if (n <= 0) throw Exception("未知的章节数据格式")
        val a = n / 3
        val b = (n - a) / 2
        val c = n - a - b
        val p1 = body.substring(0, b)
        val m1 = body.substring(b, b + 2)
        val p2 = body.substring(b + 2, b + 2 + c)
        val m2 = body.substring(b + 2 + c, b + 2 + c + 3)
        val p4 = body.substring(b + 2 + c + 3)
        if (m1 != sep || m2 != suffix2 || p4.length != a) throw Exception("未知的章节数据格式")
        val reordered = p4 + p1 + p2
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
        val bytes = decodeBase64UrlBytes(mapped) ?: throw Exception("base64 解码失败")
        return bytes.decodeToString()
    }

    private fun noiseIndex(orderId: Int, sid: Int, count: Int): Int {
        if (count <= 0 || orderId < 0 || sid < 0) return -1
        val m = orderId.toUInt().toULong()
        val g = sid.toUInt().toULong()
        val x = (g * 2654435761uL) xor (count.toUInt().toULong() * 2246822507uL)
        val b = (x % count.toULong()).toUInt()
        val h = ((m.toUInt() xor b).toUInt()).toULong()
        return if (h < count.toULong()) h.toInt() else -1
    }

    private fun decodeBase64UrlBytes(input: String): ByteArray? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val out = ArrayList<Byte>(input.length * 3 / 4 + 3)
        var buffer = 0
        var bits = 0
        for (ch in input) {
            if (ch == '=' || ch == '\n' || ch == '\r' || ch == ' ') continue
            val v = alphabet.indexOf(ch)
            if (v < 0) return null
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.add(((buffer shr bits) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }

    private fun decodeB64UrlAscii(input: String): String? {
        if (input.isEmpty()) return null
        val bytes = decodeBase64UrlBytes(input) ?: return null
        bytes.forEach { if ((it.toInt() and 0xFF) > 0x7F) return null }
        return bytes.decodeToString()
    }

    private fun encodeB64UrlAscii(input: String): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val bytes = input.encodeToByteArray()
        val out = StringBuilder()
        var i = 0
        while (i < bytes.size) {
            val b1 = bytes[i].toInt() and 0xFF
            val has2 = i + 1 < bytes.size
            val has3 = i + 2 < bytes.size
            val b2 = if (has2) bytes[i + 1].toInt() and 0xFF else 0
            val b3 = if (has3) bytes[i + 2].toInt() and 0xFF else 0
            out.append(alphabet[b1 shr 2])
            out.append(alphabet[((b1 and 3) shl 4) or (b2 shr 4)])
            if (has2) out.append(alphabet[((b2 and 15) shl 2) or (b3 shr 6)])
            if (has3) out.append(alphabet[b3 and 63])
            i += 3
        }
        return out.toString()
    }
}
