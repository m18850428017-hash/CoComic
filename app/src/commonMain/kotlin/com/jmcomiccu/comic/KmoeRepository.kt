package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection

/** Kmoe browse tabs. */
val KmoeBrowseTabs: List<Pair<String, String>> = listOf(
    "全部" to "all",
    "連載" to "serialization",
    "完結" to "completed",
    "熱門" to "hot",
    "新上" to "new",
    "更新" to "update",
)

/** Kmoe (koz.moe): catalog/search/detail source. Volumes are downloadable e-books and require an account. */
class KmoeRepository(
    private val blockedWords: () -> List<String> = { emptyList() },
) : ScraperComicService() {
    val sourceId: SourceId = SourceId.Kmoe
    private val base = "https://koz.moe"
    private val http get() = ScraperHttp
    private val detailCache = TimedLruCache<String, ComicDetail>(32, 5 * 60_000L)
    private val headers = mapOf(
        "User-Agent" to ExtraBrowserUa,
        "Referer" to "$base/m/",
        "Accept" to "application/json, text/html, */*",
        "X-KM-FROM" to "KMOE/3.0.0(WEB) GET /m/",
    )

    init {
        ExtraImageHosts.remember(SourceId.Kmoe, "https://kmimg.moex.ink/")
        ExtraImageHosts.rememberReferer(SourceId.Kmoe, base)
    }

    private fun blocked(card: ComicCard): Boolean {
        val words = blockedWords()
        return words.any { it.isNotBlank() && (card.title.contains(it, true) || card.author.contains(it, true)) }
    }

    private suspend fun listJson(query: String, page: Int, tag: String): List<ComicCard> {
        val res = http.getResilient(
            "$base/data_list.php?k=&$query&p=$page",
            headers = headers,
            tag = tag,
            attempts = 4,
        )
        if (!res.ok) throw Exception("列表请求失败（${res.status}）")
        val root = CopyMangaJson.parse(res.body).obj() ?: throw Exception("列表返回格式错误")
        return root.arr("data").orEmpty().mapNotNull { element ->
            val item = element.obj() ?: return@mapNotNull null
            val bookUrl = item.str("url_book") ?: return@mapNotNull null
            val id = Regex("""/c/([^/.]+)\.htm""").find(bookUrl)?.groupValues?.get(1) ?: return@mapNotNull null
            val rawCover = item.str("url_cover").orEmpty()
            val cover = if (rawCover.startsWith("//")) "https:$rawCover" else rawCover
            ExtraImageHosts.remember(SourceId.Kmoe, cover)
            ComicCard(
                id = id,
                title = htmlText(item.str("name")).ifBlank { id },
                author = htmlText(item.str("author")),
                coverUrl = cover,
                updatedAt = item.str("lastupdate"),
                sourceId = SourceId.Kmoe,
            )
        }.distinctBy { it.id }.filterNot(::blocked)
    }

    override suspend fun homeSections(): Outcome<List<HomeSection>> = runCatchingSource {
        val cards = listJson("s=&end=&lang=&blen=&regn=&by=sortpoint&color=0&hd=0", 1, "kmoe-home")
        listOf(HomeSection("home", "全部", cards, HomePromoteSection("home", "全部", "home", "kmoe", null, emptyList(), emptyMap())))
    }

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val query = when (category) {
            "serialization" -> "s=&end=${percentEncodeValue("連載")}&lang=&blen=&regn=&by=sortpoint&color=0&hd=0"
            "completed" -> "s=&end=${percentEncodeValue("完結")}&lang=&blen=&regn=&by=sortpoint&color=0&hd=0"
            "hot" -> "s=&end=&lang=&blen=&regn=&by=count_push&color=0&hd=0"
            "new" -> "s=&end=&lang=&blen=&regn=&by=newadd&color=0&hd=0"
            "update" -> "s=&end=&lang=&blen=&regn=&by=lastupdate&color=0&hd=0"
            else -> "s=&end=&lang=&blen=&regn=&by=sortpoint&color=0&hd=0"
        }
        ComicPage(listJson(query, page, "kmoe-browse"), null)
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = runCatchingSource {
        val q = query.trim()
        if (q.isEmpty()) return@runCatchingSource ComicPage(emptyList(), 0)
        val body = "s=${percentEncodeValue(q)}&end=&lang=&blen=&regn=&by=sortpoint&color=0&hd=0"
        ComicPage(listJson(body, page, "kmoe-search"), null)
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = runCatchingSource {
        val id = albumId.substringAfterLast('/').removeSuffix(".htm")
        detailCache.get(id)?.let { return@runCatchingSource it }
        val detailRes = http.getResilient("$base/m/c/$id.htm", headers = headers, tag = "kmoe-detail", attempts = 4)
        if (!detailRes.ok) throw Exception("详情请求失败（${detailRes.status}）")
        val html = detailRes.body
        val titleTag = htmlText(Regex("""(?is)<title>(.*?)</title>""").find(html)?.groupValues?.get(1))
        val beforeBracket = titleTag.substringBefore(" [").trim()
        val title = beforeBracket.substringBefore(" : ").trim().ifBlank { id }
        val author = beforeBracket.substringAfter(" : ", "").trim()
        val description = Regex("""(?is)div_desc_content["']\)\.innerHTML\s*=\s*"(.*?)";""").find(html)?.groupValues?.get(1)
            ?.replace("\\n", "\n")?.replace("\\\"", "\"")?.let { htmlText(it) }
            ?: Regex("""(?is)<meta[^>]+name="description"[^>]+content="([^"]*)"|(?is)<meta[^>]+content="([^"]*)"[^>]+name="description"""").find(html)
                ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()
        val cover = Regex("""(?is)<img\b[^>]*src="(https://kmimg\.moex\.ink/[^"]+)"[^>]*>""").find(html)?.groupValues?.get(1)
            ?: Regex("""(?is)<meta[^>]+property="og:image"[^>]+content="([^"]+)"|(?is)<meta[^>]+content="([^"]+)"[^>]+property="og:image"""").find(html)
                ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()
        ExtraImageHosts.remember(SourceId.Kmoe, cover)
        val chapters = mutableListOf<ComicChapter>()
        val dataHash = Regex("""book_data\.php\?h=([0-9A-Za-z]+)""").find(html)?.groupValues?.get(1)
        if (!dataHash.isNullOrBlank()) {
            val cookiePairs = detailRes.setCookies.mapNotNull { raw ->
                val first = raw.substringBefore(';').trim()
                val name = first.substringBefore('=', "").trim()
                val value = first.substringAfter('=', "").trim()
                if (name.isNotEmpty() && value.isNotEmpty()) "$name=$value" else null
            }.distinctBy { it.substringBefore('=') }
            val dataHeaders = headers +
                ("Referer" to "$base/m/c/$id.htm") +
                if (cookiePairs.isNotEmpty()) mapOf("Cookie" to cookiePairs.joinToString("; ")) else emptyMap()
            val dataRes = http.getResilient(
                primaryUrl = "$base/book_data.php?h=$dataHash",
                headers = dataHeaders,
                tag = "kmoe-volumes",
                attempts = 2,
            )
            if (dataRes.ok) {
                Regex("""volinfo=([^"]+)""").findAll(dataRes.body).forEachIndexed { index, match ->
                    val fields = match.groupValues[1].split(',')
                    if (fields.size < 6) return@forEachIndexed
                    val volId = fields[0].trim().ifBlank { return@forEachIndexed }
                    val number = fields[4].trim().toIntOrNull() ?: (index + 1)
                    val volName = fields[5].trim().ifBlank { "第${index + 1}卷" }
                    chapters.add(ComicChapter(id = volId, number = number, name = volName))
                }
            }
        }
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
            tags = emptyList(),
            works = emptyList(),
            actors = emptyList(),
            chapters = chapters,
            related = emptyList(),
            favorite = false,
            liked = false,
            sourceId = SourceId.Kmoe,
        )
        detailCache.put(id, detail)
        detail
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> =
        Outcome.Err("Kmoe 仅提供电子书下载，需登录官网下载，暂不支持在线阅读")

    override suspend fun lines(): Outcome<LineState> = runCatchingSource {
        val res = http.getResilient("$base/m/idx.php", headers = headers, tag = "kmoe-probe", attempts = 2)
        if (!res.ok) throw Exception("请求失败（${res.status}）")
        simpleLines("koz.moe", { 0L })
    }
}
