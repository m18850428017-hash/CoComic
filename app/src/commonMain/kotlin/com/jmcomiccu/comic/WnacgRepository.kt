package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection

import kotlin.concurrent.Volatile

/** Categories/ranking entries for the Wnacg browse pane. */
val WnacgBrowseTabs: List<Pair<String, String>> = listOf(
    "最新" to "",
    "同人誌" to "cate:5",
    "漢化" to "cate:1",
    "日語" to "cate:12",
    "English" to "cate:16",
    "CG畫集" to "cate:2",
    "3D漫畫" to "cate:22",
    "寫真Cosplay" to "cate:3",
    "單行本" to "cate:6",
    "雜誌短篇" to "cate:10",
    "日榜" to "rank:day-Day",
    "週榜" to "rank:week-Week",
    "月榜" to "rank:month-Month",
)

/** 紳士漫畫 (wnacg.com). */
class WnacgRepository(
    private val blockedWords: () -> List<String> = { emptyList() },
) : ScraperComicService() {
    val sourceId: SourceId = SourceId.Wnacg

    private val hosts = listOf("https://www.wnacg.com", "https://www.wn001.cfd", "https://www.wn002.cfd", "https://www.wnacg.ru")
    @Volatile
    private var baseUrl: String = hosts.first()
    private val http get() = ScraperHttp
    private val homeCache = TimedLruCache<String, List<HomeSection>>(2, 2 * 60_000L)
    private val detailCache = TimedLruCache<String, ComicDetail>(32, 5 * 60_000L)
    private val chapterCache = TimedLruCache<String, ReaderChapter>(24, 3 * 60_000L)

    private val headers = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Accept-Language" to "zh-CN,zh;q=0.9",
    )

    init {
        ExtraImageHosts.rememberReferer(SourceId.Wnacg, baseUrl)
    }

    private fun rememberHost(url: String) {
        ExtraImageHosts.remember(SourceId.Wnacg, url)
    }

    private suspend fun fetch(path: String): String {
        val ordered = listOf(baseUrl) + hosts.filterNot { it == baseUrl }
        val urls = ordered.map { it + path }
        val res = http.getResilient(
            primaryUrl = urls.first(),
            fallbackUrls = urls.drop(1),
            headers = headers,
            tag = "wnacg",
            attempts = 5,
        )
        if (res.status == 404) throw Exception("作品不存在或已下架（404）")
        if (!res.ok) throw Exception("请求失败（${res.status}）")
        val workedHost = hosts.firstOrNull { res.url.startsWith("$it/") }
        if (workedHost != null && workedHost != baseUrl) {
            baseUrl = workedHost
            ExtraImageHosts.rememberReferer(SourceId.Wnacg, baseUrl)
        }
        return res.body
    }

    private fun blocked(card: ComicCard): Boolean {
        val words = blockedWords()
        return words.any { it.isNotBlank() && (card.title.contains(it, true) || card.author.contains(it, true)) }
    }

    private fun normalizeImage(raw: String?): String? {
        val value = raw?.trim()?.ifBlank { null } ?: return null
        return when {
            value.startsWith("////") -> "https://${value.removePrefix("////")}"
            value.startsWith("//") -> "https:$value"
            value.startsWith("http://") || value.startsWith("https://") -> value
            else -> null
        }
    }

    private fun parseCards(html: String): List<ComicCard> {
        val result = linkedMapOf<String, ComicCard>()
        val anchorRegex = Regex("""(?is)<a\b([^>]*href="[^"]*photos-index-aid-(\d+)\.html"[^>]*)>(.*?)</a>""")
        val imgRegex = Regex("""(?is)<img\b[^>]*>""")
        anchorRegex.findAll(html).forEach { match ->
            val attrs = match.groupValues[1]
            val id = match.groupValues[2]
            val inner = match.groupValues[3]
            if (id in result) return@forEach
            val img = imgRegex.find(inner)?.value ?: return@forEach
            val cover = normalizeImage(htmlAttr(img, "src")) ?: return@forEach
            val spanTitle = Regex("""(?is)<span\b[^>]*>(.*?)</span>""").find(inner)?.let { htmlText(it.groupValues[1]) }.orEmpty()
            val title = htmlAttr(match.value.substringBefore('>'), "title").orEmpty().trim()
                .ifBlank { spanTitle }
                .ifBlank { htmlAttr(img, "alt").orEmpty().trim() }
                .ifBlank { "wt$id" }
            val card = ComicCard(id = id, title = title, author = "", coverUrl = cover, sourceId = SourceId.Wnacg)
            if (!blocked(card)) {
                rememberHost(cover)
                result[id] = card
            }
        }
        return result.values.toList()
    }

    override suspend fun homeSections(): Outcome<List<HomeSection>> = runCatchingSource {
        homeCache.get("home")?.let { return@runCatchingSource it }
        val cards = parseCards(fetch("/"))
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
                    type = "wnacg",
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
        val clean = category.trim()
        val path = when {
            clean.startsWith("rank:") -> {
                val option = clean.removePrefix("rank:")
                if (page <= 1) "/albums-favorite_ranking-type-$option.html"
                else "/albums-favorite_ranking-page-$page-type-$option.html"
            }
            clean.startsWith("cate:") -> {
                val cate = clean.removePrefix("cate:")
                if (page <= 1) "/albums-index-cate-$cate.html"
                else "/albums-index-page-$page-cate-$cate.html"
            }
            else -> if (page <= 1) "/albums.html" else "/albums-index-page-$page.html"
        }
        ComicPage(parseCards(fetch(path)), null)
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val q = query.trim()
        if (q.isEmpty()) return@runCatchingSource ComicPage(emptyList(), 0)
        val path = buildString {
            append("/search/?q=")
            append(percentEncodeValue(q))
            append("&f=_all&s=create_time_DESC&syn=yes")
            if (page > 1) append("&p=$page")
        }
        ComicPage(parseCards(fetch(path)), null)
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = runCatchingSource {
        val id = albumId.substringAfterLast('-').ifBlank { albumId }
        detailCache.get(id)?.let { return@runCatchingSource it }
        val html = fetch("/photos-index-page-1-aid-$id.html?order=asc&mode=list")
        val title = Regex("""(?is)<div[^>]*class="userwrap"[^>]*>\s*<h2[^>]*>(.*?)</h2>""").find(html)
            ?.let { htmlText(it.groupValues[1]) }
            ?: Regex("""(?is)<title[^>]*>(.*?)</title>""").find(html)?.let { htmlText(it.groupValues[1]).substringBefore("-").trim() }
            ?: "wt$id"
        val coverTag = Regex("""(?is)<div[^>]*class="[^"]*uwthumb[^"]*"[^>]*>\s*<img\b[^>]*>""").find(html)?.value
            ?: Regex("""(?is)<img\b[^>]*src="[^"]*qy0[^"]*"[^>]*>""").find(html)?.value
        val cover = normalizeImage(coverTag?.let { htmlAttr(it, "src") }).orEmpty()
        rememberHost(cover)
        val description = Regex("""(?is)<div[^>]*class="[^"]*uwconn[^"]*"[^>]*>.*?<p[^>]*>(.*?)</p>""").find(html)
            ?.let { htmlText(it.groupValues[1]) }.orEmpty()
        val labels = Regex("""(?is)<div[^>]*class="[^"]*uwconn[^"]*"[^>]*>(.*?)(?=<div class="[^"]*(?:uwuinfo|userinfo)|</div>\s*</div>)""")
            .find(html)?.groupValues?.get(1).orEmpty()
        val categoryLabel = Regex("""(?is)<label[^>]*>\s*分類[：:]\s*(.*?)</label>""").find(html)?.let { htmlText(it.groupValues[1]) }.orEmpty()
        val tags = Regex("""(?is)<a[^>]*class="tagshow"[^>]*>(.*?)</a>""").findAll(html)
            .map { htmlText(it.groupValues[1]) }.filter { it.isNotBlank() }.toList().distinct()
        val pageLabel = Regex("""(?is)<label[^>]*>\s*(?:頁數|页数)[：:]\s*(.*?)</label>""").find(html)?.let { htmlText(it.groupValues[1]) }.orEmpty()
        val uploader = Regex("""(?is)<div[^>]*class="[^"]*uwuinfo[^"]*"[^>]*>(.*?)</div>""").find(html)
            ?.let { htmlText(it.groupValues[1]) }.orEmpty()

        val series = html.contains("id=\"sr_pub\"", ignoreCase = true)
        val chapters = mutableListOf<ComicChapter>()
        if (series) {
            val chapterMap = linkedMapOf<String, String>()
            var page = 1
            var maxPage = 1
            while (page <= maxPage && page <= 60) {
                val pageHtml = if (page == 1) html else fetch("/photos-index-page-$page-aid-$id.html?order=asc&mode=list")
                Regex("""(?is)<a\b[^>]*data-chid="([^"]+)"[^>]*>(.*?)</a>""").findAll(pageHtml).forEach { m ->
                    val chId = htmlDecode(m.groupValues[1]).trim()
                    val name = htmlText(m.groupValues[2])
                    if (chId.isNotEmpty()) chapterMap[chId] = name
                }
                Regex("""/photos-index-page-(\d+)-aid-""").findAll(pageHtml).forEach { m ->
                    m.groupValues[1].toIntOrNull()?.let { maxPage = maxOf(maxPage, it) }
                }
                page++
            }
            chapterMap.entries.forEachIndexed { index, (chId, name) ->
                chapters.add(ComicChapter(id = chId, number = index + 1, name = name.ifBlank { null }))
            }
        }
        if (chapters.isEmpty()) {
            chapters.add(ComicChapter(id = id, number = 1, name = null))
        }
        val descriptionParts = listOfNotNull(
            description.takeIf { it.isNotBlank() },
            categoryLabel.takeIf { it.isNotBlank() }?.let { "分类：$it" },
            pageLabel.takeIf { it.isNotBlank() }?.let { "页数：$it" },
        )

        val detail = ComicDetail(
            id = id,
            title = title,
            authors = listOfNotNull(uploader.takeIf { it.isNotBlank() }),
            description = descriptionParts.joinToString("\n"),
            coverUrl = cover,
            pageCount = Regex("""(\d+)""").find(pageLabel)?.value?.toIntOrNull(),
            views = null,
            likes = null,
            commentCount = null,
            tags = (listOf(categoryLabel) + tags).filter { it.isNotBlank() }.distinct(),
            works = emptyList(),
            actors = emptyList(),
            chapters = chapters,
            related = emptyList(),
            favorite = false,
            liked = false,
            sourceId = SourceId.Wnacg,
        )
        detailCache.put(id, detail)
        detail
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = runCatchingSource {
        chapterCache.get(chapterId)?.let { return@runCatchingSource it }
        val html = fetch("/photos-gallery-aid-$chapterId.html")
        val urls = Regex("""//[^"\s<>\\]+/[^"\s<>\\]+\.[^"\s<>\\]+""").findAll(html)
            .map { it.value.trimEnd('\\', '"', '\'') }
            .mapNotNull { raw ->
                val image = normalizeImage(raw) ?: return@mapNotNull null
                if (!Regex("""\.(?:webp|jpe?g|png|gif|avif)(?:\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(image)) return@mapNotNull null
                if (image.contains("yandex", true) || image.contains("/watch/")) return@mapNotNull null
                image
            }
            .distinct()
            .toList()
        if (urls.isEmpty()) throw Exception("该章节没有可显示的页面")
        urls.forEach(::rememberHost)
        val imageHeaders = ExtraImageHosts.headersFor(SourceId.Wnacg)
        val pages = urls.mapIndexed { index, url ->
            ReaderPage(index, url, extraIdentityPlan(url), imageHeaders, SourceId.Wnacg)
        }
        ReaderChapter(chapterId, pages, SourceId.Wnacg).also { chapterCache.put(chapterId, it) }
    }

    override suspend fun lines(): Outcome<LineState> = runCatchingSource {
        fetch("/")
        simpleLines(baseUrl.toHttpUrlHost(), { 0L })
    }

    override suspend fun probeApiHosts(): List<LineProbe> =
        hosts.map { host -> LineProbe(host.toHttpUrlHost(), timedProbe { http.get("$host/", headers, tag = "wnacg-probe") }) }

    override fun useApiHost(host: String?): Outcome<Unit> {
        if (host == null || host.isBlank()) {
            baseUrl = hosts.first()
            return Outcome.Ok(Unit)
        }
        val normalized = if (host.startsWith("http")) host.trimEnd('/') else "https://${host.trim().trimEnd('/')}"
        if (normalized !in hosts && !normalized.contains("wnacg", true) && !normalized.contains("wn0", true) && !normalized.contains("wn1", true)) {
            return Outcome.Err("无效的线路地址")
        }
        baseUrl = normalized
        ExtraImageHosts.rememberReferer(SourceId.Wnacg, baseUrl)
        return Outcome.Ok(Unit)
    }
}

internal fun String.toHttpUrlHost(): String =
    removePrefix("https://").removePrefix("http://").substringBefore('/')
