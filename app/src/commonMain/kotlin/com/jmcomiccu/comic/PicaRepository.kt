package com.jmcomiccu.comic

import io.kazusa.jmcomic.core.api.HomePromoteSection
import io.kazusa.jmcomic.core.image.ImagePlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Browser-like user agent expected by the PicACG image CDN. */
internal const val PicaWebUserAgent =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/119.0.0.0 Safari/537.36"

/** PicACG categories offered by the browse pane; values are the Chinese names the API expects. */
val PicaCategories: List<Pair<String, String>> = listOf(
    "全部" to "",
    "大家都在看" to "大家都在看",
    "大濕推薦" to "大濕推薦",
    "那年今天" to "那年今天",
    "官方都在看" to "官方都在看",
    "嗶咔漢化" to "嗶咔漢化",
    "全彩" to "全彩",
    "長篇" to "長篇",
    "同人" to "同人",
    "短篇" to "短篇",
    "圓神領域" to "圓神領域",
    "碧藍幻想" to "碧藍幻想",
    "CG雜圖" to "CG雜圖",
    "英語 ENG" to "英語 ENG",
    "生肉" to "生肉",
    "純愛" to "純愛",
    "百合花園" to "百合花園",
    "耽美花園" to "耽美花園",
    "偽娘哲學" to "偽娘哲學",
    "後宮閃光" to "後宮閃光",
    "扶他樂園" to "扶他樂園",
    "單行本" to "單行本",
    "姐姐系" to "姐姐系",
    "妹妹系" to "妹妹系",
    "SM" to "SM",
    "性轉換" to "性轉換",
    "足の恋" to "足の恋",
    "人妻" to "人妻",
    "NTR" to "NTR",
    "強暴" to "強暴",
    "非人類" to "非人類",
    "艦隊收藏" to "艦隊收藏",
    "Love Live" to "Love Live",
    "SAO 刀劍神域" to "SAO 刀劍神域",
    "Fate" to "Fate",
    "東方" to "東方",
    "WEBTOON" to "WEBTOON",
    "禁書目錄" to "禁書目錄",
    "歐美" to "歐美",
    "Cosplay" to "Cosplay",
    "重口地帶" to "重口地帶",
)

/** PicACG source mapped onto CoComic's source interfaces. */
class PicaRepository(
    private val client: PicaClient,
    private val blockedWords: () -> List<String> = { emptyList() },
) : ComicService {
    val sourceId: SourceId = SourceId.Pica
    private val chapterCache = LinkedHashMap<String, ReaderChapter>()
    private val chapterLock = Mutex()

    private val imageHeaders: Map<String, String> = mapOf("User-Agent" to PicaWebUserAgent)

    private suspend fun <T> call(block: suspend () -> T): Outcome<T> = withContext(Dispatchers.Default) {
        try {
            Outcome.Ok(block())
        } catch (error: CancellationException) {
            throw error
        } catch (error: PicaException) {
            Outcome.Err(error.message ?: "请求失败")
        } catch (error: Exception) {
            Outcome.Err(error.message ?: "网络请求失败")
        }
    }

    private fun blocked(card: ComicCard): Boolean {
        val words = blockedWords()
        if (words.isEmpty()) return false
        return card.id in words || words.any { word ->
            word.isNotBlank() && (card.title.contains(word, ignoreCase = true) || card.author.contains(word, ignoreCase = true))
        }
    }

    private fun filterBlocked(cards: List<ComicCard>): List<ComicCard> = cards.filterNot(::blocked)

    private fun staticUrl(fileServer: String?, path: String?): String {
        val server = fileServer?.trim()?.trimEnd('/').orEmpty()
        val cleanPath = path?.trim()?.trimStart('/').orEmpty()
        if (cleanPath.startsWith("http://") || cleanPath.startsWith("https://")) {
            cleanPath.toHttpUrlOrNull()?.host?.let(client::rememberImageHost)
            return cleanPath
        }
        if (server.isBlank() || cleanPath.isBlank()) return ""
        val base = if (server.startsWith("http://") || server.startsWith("https://")) server else "https://$server"
        base.toHttpUrlOrNull()?.host?.let(client::rememberImageHost)
        return "$base/static/$cleanPath"
    }

    private fun thumbUrl(thumb: JsonObject?): String =
        staticUrl(thumb?.str("fileServer"), thumb?.str("path"))

    private fun avatarUrl(avatar: JsonObject?): String? =
        thumbUrl(avatar).takeIf { it.isNotBlank() }

    private fun docTitle(obj: JsonObject, fallback: String = "未命名"): String =
        stripHtml(obj.str("title") ?: obj.str("name")).ifBlank { fallback }

    private fun parseCard(obj: JsonObject): ComicCard? {
        val id = obj.str("_id", "id") ?: return null
        val card = ComicCard(
            id = id,
            title = docTitle(obj),
            author = obj.str("author")?.trim().orEmpty(),
            coverUrl = thumbUrl(obj.obj("thumb")),
            updatedAt = obj.str("updated_at"),
            popularity = obj.int("likesCount", "totalLikes", "likes"),
            sourceId = SourceId.Pica,
        )
        return card.takeUnless(::blocked)
    }

    private fun parseCards(array: kotlinx.serialization.json.JsonArray?): List<ComicCard> =
        array?.mapNotNull { it.obj()?.let(::parseCard) }?.distinctBy { it.id }.orEmpty()

    private fun parsePaged(root: JsonObject): ComicPage {
        val data = root.obj("data")
        val comics = data?.obj("comics")
        val docs = comics?.arr("docs")
        val cards = parseCards(docs)
        return ComicPage(cards, comics?.int("total") ?: comics?.int("pages")?.let { it * PageSize } ?: cards.size)
    }

    private fun parseArrayPage(root: JsonObject): ComicPage {
        val data = root.obj("data")
        val cards = parseCards(data?.arr("comics"))
        return ComicPage(cards, cards.size)
    }

    private fun picaSort(order: String?): String = when (order?.trim()?.lowercase()) {
        "da", "oldest", "asc" -> "da"
        "ld", "likes", "popular", "mv", "tf" -> "ld"
        "vd", "named" -> "vd"
        else -> "dd"
    }

    // ---- ComicSource ----

    override suspend fun homeSections(): Outcome<List<HomeSection>> = call {
        val latest = parsePaged(client.get("comics?page=1&s=dd"))
        val hot = runCatching { parseArrayPage(client.get("comics/leaderboard?tt=H24&ct=VC")) }.getOrNull()
        val random = runCatching { parseArrayPage(client.get("comics/random")) }.getOrNull()
        buildList {
            if (latest.comics.isNotEmpty()) add(picaSection("latest", "最新", latest.comics))
            if (!hot?.comics.isNullOrEmpty()) add(picaSection("hot", "热门", hot.comics))
            if (!random?.comics.isNullOrEmpty()) add(picaSection("random", "随机", random.comics))
        }
    }

    private fun picaSection(id: String, title: String, cards: List<ComicCard>): HomeSection = HomeSection(
        id = id,
        title = title,
        comics = cards,
        source = HomePromoteSection(
            id = id,
            title = title,
            slug = id,
            type = "pica",
            filterValue = null,
            content = emptyList(),
            raw = emptyMap(),
        ),
    )

    override suspend fun sectionPage(section: HomeSection, page: Int): Outcome<ComicPage> =
        if (page <= 1) Outcome.Ok(ComicPage(filterBlocked(section.comics), section.comics.size))
        else Outcome.Ok(ComicPage(emptyList(), section.comics.size))

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> = call {
        val clean = category.trim()
        if (clean.startsWith("rank:")) {
            val tt = clean.removePrefix("rank:").ifBlank { "H24" }
            val root = client.get("comics/leaderboard?tt=${percentEncodeValue(tt)}&ct=VC")
            parseArrayPage(root)
        } else {
            val sort = picaSort(order)
            val builder = StringBuilder("comics?page=$page&s=$sort")
            if (clean.isNotEmpty() && clean != "0" && clean != "all") {
                builder.append("&c=${percentEncodeValue(clean)}")
            }
            parsePaged(client.get(builder.toString()))
        }
    }

    override suspend fun browseFilters(theme: String, top: String, ordering: String, page: Int): Outcome<ComicPage> =
        browse(if (theme.isBlank()) "0" else theme, ordering, top, page)

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = call {
        val sort = picaSort(order)
        val body = PicaClient.jsonBody("keyword" to query.trim(), "sort" to sort)
        parsePaged(client.post("comics/advanced-search?page=$page", body))
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = call {
        val root = client.get("comics/${percentEncodeValue(albumId)}")
        val comic = root.obj("data")?.obj("comic") ?: throw PicaException(-1, "漫画详情数据异常")
        val eps = loadEpisodeTitles(albumId)
        val recommendation = runCatching {
            val r = client.get("comics/${percentEncodeValue(albumId)}/recommendation")
            parseCards(r.obj("data")?.arr("comics"))
        }.getOrDefault(emptyList())
        val chapters = eps.mapIndexed { index, title ->
            val order = index + 1
            ComicChapter(
                id = chapterId(albumId, order),
                number = order,
                name = title.ifBlank { null },
            )
        }
        val categories = comic.arr("categories")?.mapNotNull { it.text() }?.filter { it.isNotBlank() }.orEmpty()
        val tags = comic.arr("tags")?.mapNotNull { it.text() }?.filter { it.isNotBlank() }.orEmpty()
        ComicDetail(
            id = albumId,
            title = docTitle(comic),
            authors = listOfNotNull(comic.str("author")?.trim()?.ifBlank { null }),
            description = stripHtml(comic.str("description")),
            coverUrl = thumbUrl(comic.obj("thumb")),
            pageCount = comic.int("pagesCount", "pages"),
            views = null,
            likes = comic.int("likesCount", "totalLikes"),
            commentCount = comic.int("commentsCount"),
            tags = (categories + tags).distinct(),
            works = emptyList(),
            actors = emptyList(),
            chapters = chapters,
            related = recommendation,
            favorite = comic.bool("isFavourite") ?: false,
            liked = comic.bool("isLiked") ?: false,
            sourceId = SourceId.Pica,
        )
    }

    override suspend fun checkUpdate(albumId: String): Outcome<ComicCheck> = call {
        val root = client.get("comics/${percentEncodeValue(albumId)}")
        val comic = root.obj("data")?.obj("comic") ?: throw PicaException(-1, "漫画详情数据异常")
        ComicCheck(
            id = albumId,
            title = docTitle(comic),
            coverUrl = thumbUrl(comic.obj("thumb")),
            chapterCount = comic.int("epsCount") ?: 0,
            sourceId = SourceId.Pica,
        )
    }

    private suspend fun loadEpisodeTitles(albumId: String): List<String> {
        val titles = mutableListOf<String>()
        var page = 1
        var totalPages = 1
        while (page <= totalPages && page <= MaxEpsPages) {
            val root = client.get("comics/${percentEncodeValue(albumId)}/eps?page=$page")
            val eps = root.obj("data")?.obj("eps")
            eps?.arr("docs")?.forEach { doc ->
                doc.obj()?.str("title")?.let { titles.add(stripHtml(it)) }
            }
            totalPages = eps?.int("pages") ?: page
            page++
        }
        return titles.reversed()
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> {
        chapterLock.withLock {
            chapterCache[chapterId]?.let { cached ->
                chapterCache.remove(chapterId)
                chapterCache[chapterId] = cached
                return Outcome.Ok(cached)
            }
        }
        val outcome = call {
            val (albumId, order) = parseChapterId(chapterId)
            val urls = mutableListOf<String>()
            var page = 1
            var totalPages = 1
            while (page <= totalPages && page <= MaxPageRequests) {
                val root = client.get("comics/${percentEncodeValue(albumId)}/order/$order/pages?page=$page")
                val pages = root.obj("data")?.obj("pages")
                pages?.arr("docs")?.forEach { doc ->
                    val media = doc.obj()?.obj("media") ?: return@forEach
                    val url = staticUrl(media.str("fileServer"), media.str("path"))
                    if (url.isNotBlank()) urls.add(url)
                }
                totalPages = pages?.int("pages") ?: page
                page++
            }
            if (urls.isEmpty()) throw PicaException(-1, "该章节没有可显示的页面")
            val pages = urls.mapIndexed { index, url ->
                ReaderPage(
                    index = index,
                    url = url,
                    plan = identityPlan(url),
                    headers = imageHeaders,
                    sourceId = SourceId.Pica,
                    albumId = albumId,
                )
            }
            ReaderChapter(chapterId, pages, SourceId.Pica)
        }
        if (outcome is Outcome.Ok) {
            chapterLock.withLock {
                chapterCache[chapterId] = outcome.value
                while (chapterCache.size > ChapterCacheSize) chapterCache.remove(chapterCache.keys.first())
            }
        }
        return outcome
    }

    private fun chapterId(albumId: String, order: Int): String = "$albumId|$order"

    private fun parseChapterId(chapterId: String): Pair<String, Int> {
        val split = chapterId.lastIndexOf('|')
        if (split <= 0) throw PicaException(-1, "章节编号无效")
        val albumId = chapterId.substring(0, split)
        val order = chapterId.substring(split + 1).toIntOrNull()?.takeIf { it > 0 }
            ?: throw PicaException(-1, "章节编号无效")
        return albumId to order
    }

    private fun identityPlan(url: String): ImagePlan {
        val filename = url.substringAfterLast('/').substringBefore('?')
        val extension = filename.substringAfterLast('.', "").takeIf { it.isNotBlank() }
        return ImagePlan(
            sourceUrl = url,
            albumId = 0,
            scrambleId = 0,
            filename = filename.ifBlank { "page.jpg" },
            extension = extension,
            displayFilename = filename.ifBlank { "page" },
            isGif = extension.equals("gif", ignoreCase = true),
            segmentCount = 1,
            cacheKey = url.hashCode().toString(),
        )
    }

    // ---- AccountSource ----

    override suspend fun login(username: String, password: String): Outcome<UserAccount> = call {
        val email = username.trim()
        if (email.isBlank() || password.isBlank()) throw PicaException(400, "请输入哔咔邮箱和密码")
        val signIn = client.post(
            "auth/sign-in",
            PicaClient.jsonBody("email" to email, "password" to password),
            retryOnAuth = false,
        )
        val token = signIn.obj("data")?.str("token")?.trim()?.ifBlank { null }
            ?: throw PicaException(401, signIn.str("message") ?: "登录失败")
        client.updateToken(token)
        try {
            val profileRoot = client.get("users/profile", retryOnAuth = false)
            val user = profileRoot.obj("data")?.obj("user")
                ?: throw PicaException(-1, "获取账号资料失败")
            UserAccount(
                id = user.str("_id", "id").orEmpty(),
                username = user.str("name", "email")?.trim().orEmpty().ifBlank { email },
                avatarUrl = avatarUrl(user.obj("avatar")),
                level = user.int("level"),
                levelName = user.str("title")?.trim()?.ifBlank { null },
                exp = user.int("exp"),
            )
        } catch (error: Exception) {
            client.updateToken(null)
            throw error
        }
    }

    override fun logout() {
        client.updateToken(null)
        chapterCache.clear()
    }

    override suspend fun favorites(page: Int, order: FavoriteOrder, folderId: String): Outcome<FavoritesPage> = call {
        val sort = when (order) {
            FavoriteOrder.Added -> "dd"
            FavoriteOrder.Updated -> "da"
        }
        val root = client.get("users/favourite?s=$sort&page=$page")
        val comicPage = parsePaged(root)
        FavoritesPage(comicPage, emptyList())
    }

    override suspend fun toggleFavorite(albumId: String, current: Boolean): Outcome<Boolean> = call {
        val root = client.post("comics/${percentEncodeValue(albumId)}/favourite", "{}")
        val comic = root.obj("data")?.obj("comic")
        comic?.bool("isFavourite") ?: !current
    }

    override suspend fun addFolder(name: String): Outcome<Unit> = Outcome.Err("哔咔漫画暂不支持自定义收藏夹")
    override suspend fun renameFolder(folderId: String, name: String): Outcome<Unit> = Outcome.Err("哔咔漫画暂不支持自定义收藏夹")
    override suspend fun deleteFolder(folderId: String): Outcome<Unit> = Outcome.Err("哔咔漫画暂不支持自定义收藏夹")
    override suspend fun moveToFolder(albumIds: List<String>, folderId: String): Outcome<Unit> =
        Outcome.Err("哔咔漫画暂不支持自定义收藏夹")

    override suspend fun like(albumId: String): Outcome<Unit> = call {
        client.post("comics/${percentEncodeValue(albumId)}/like", "{}")
        Unit
    }

    override suspend fun watchHistory(page: Int): Outcome<ComicPage> =
        Outcome.Err("哔咔漫画暂不支持云端历史")

    override suspend fun deleteWatchHistory(albumId: String): Outcome<Unit> =
        Outcome.Err("哔咔漫画暂不支持云端历史")

    override suspend fun dailyCheckIn(userId: String): Outcome<DailyCheckIn?> = Outcome.Ok(null)
    override suspend fun checkIn(userId: String, dailyId: String): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持签到活动")
    override suspend fun makeUpCheckIn(userId: String, dailyId: String, date: LocalDate): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持签到活动")

    override suspend fun comments(albumId: String, page: Int): Outcome<CommentPage> = call {
        val root = client.get("comics/${percentEncodeValue(albumId)}/comments?page=$page")
        val comments = root.obj("data")?.obj("comments")
        val docs = comments?.arr("docs").orEmpty()
        CommentPage(
            comments = docs.mapNotNull { item ->
                val doc = item.obj() ?: return@mapNotNull null
                val user = doc.obj("_user")
                AlbumComment(
                    id = doc.str("_id", "id").orEmpty(),
                    username = user?.str("name")?.trim().orEmpty().ifBlank { "匿名" },
                    content = doc.str("content")?.trim().orEmpty(),
                    createdAt = doc.str("created_at").orEmpty(),
                    likes = doc.int("likesCount"),
                    replies = emptyList(),
                    avatarUrl = avatarUrl(user?.obj("avatar")),
                )
            },
            total = comments?.int("total") ?: comments?.int("pages"),
        )
    }

    override suspend fun postComment(albumId: String, text: String, replyTo: String?): Outcome<String> = call {
        val content = text.trim()
        if (content.isEmpty()) throw PicaException(400, "评论内容不能为空")
        val body = PicaClient.jsonBody("content" to content)
        val root = if (replyTo.isNullOrBlank()) {
            client.post("comics/${percentEncodeValue(albumId)}/comments", body)
        } else {
            client.post("comments/${percentEncodeValue(replyTo)}", body)
        }
        root.str("message")?.trim()?.ifBlank { null } ?: "success"
    }

    override suspend fun tagFavorites(): Outcome<List<String>> = Outcome.Ok(emptyList())
    override suspend fun updateTagFavorites(tags: List<String>, add: Boolean): Outcome<Unit> =
        Outcome.Err("哔咔漫画暂不支持标签收藏")

    override suspend fun notifications(kind: NotificationKind, page: Int): Outcome<NotificationPage> =
        Outcome.Ok(NotificationPage(emptyList(), 0))

    override suspend fun markNotificationRead(id: String): Outcome<Unit> = Outcome.Ok(Unit)

    // ---- LineSource ----

    override suspend fun lines(): Outcome<LineState> = call {
        val latency = client.probe()
        LineState(
            apiManual = null,
            apiCurrent = PicaHost,
            apiHosts = listOf(LineHost(PicaHost, latency, available = true)),
            shunt = null,
            shunts = emptyList(),
            imageCurrent = null,
        )
    }

    override suspend fun probeApiHosts(): List<LineProbe> =
        listOf(LineProbe(PicaHost, runCatching { client.probe() }.getOrNull()))

    override fun useApiHost(host: String?): Outcome<Unit> =
        if (host == null || host.trim().equals(PicaHost, ignoreCase = true)) Outcome.Ok(Unit)
        else Outcome.Err("哔咔漫画使用固定域名 $PicaHost")

    override suspend fun useShunt(id: String?): Outcome<Unit> = Outcome.Ok(Unit)

    // ---- ExploreSource ----

    override suspend fun hotTags(): Outcome<List<String>> = call {
        val root = client.get("keywords")
        root.obj("data")?.arr("keywords")?.mapNotNull { it.text() }?.filter { it.isNotBlank() }.orEmpty()
    }

    override suspend fun latest(page: Int): Outcome<ComicPage> = call {
        parsePaged(client.get("comics?page=$page&s=dd"))
    }

    override suspend fun randomRecommend(): Outcome<ComicPage> = call {
        parseArrayPage(client.get("comics/random"))
    }

    override suspend fun weekMenu(): Outcome<WeekMenu> = Outcome.Ok(WeekMenu(emptyList(), emptyList()))

    override suspend fun weekComics(issueId: String, kindId: String, page: Int): Outcome<ComicPage> =
        Outcome.Err("哔咔漫画暂不支持每周推荐")

    override suspend fun serials(day: Int, page: Int): Outcome<ComicPage> =
        Outcome.Err("哔咔漫画暂不支持连载表")

    override suspend fun creators(page: Int, query: String): Outcome<Paged<Creator>> =
        Outcome.Ok(Paged(emptyList(), 0))

    override suspend fun creatorWorks(page: Int, query: String): Outcome<Paged<CreatorWorkCard>> =
        Outcome.Ok(Paged(emptyList(), 0))

    override suspend fun authorWorks(authorId: String): Outcome<List<CreatorWorkCard>> = Outcome.Ok(emptyList())

    override suspend fun creatorWork(workId: String): Outcome<CreatorWorkView> =
        Outcome.Err("哔咔漫画暂不支持创作者专栏")

    override suspend fun novels(page: Int, order: String): Outcome<Paged<NovelCard>> =
        Outcome.Ok(Paged(emptyList(), 0))

    override suspend fun searchNovels(query: String, page: Int): Outcome<Paged<NovelCard>> =
        Outcome.Ok(Paged(emptyList(), 0))

    override suspend fun novel(novelId: String): Outcome<NovelInfo> =
        Outcome.Err("哔咔漫画暂不支持轻小说")

    override suspend fun novelChapter(chapterId: String): Outcome<NovelText> =
        Outcome.Err("哔咔漫画暂不支持轻小说")

    override suspend fun articles(page: Int, type: String): Outcome<Paged<ArticleCard>> =
        Outcome.Ok(Paged(emptyList(), 0))

    override suspend fun article(articleId: String): Outcome<ArticleInfo> =
        Outcome.Err("哔咔漫画暂不支持文章")

    // ---- MemberSource ----

    override suspend fun trackedComics(page: Int): Outcome<Paged<TrackedComic>> =
        Outcome.Ok(Paged(emptyList(), 0))

    override suspend fun toggleTracking(albumId: String): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持追更")

    override suspend fun unreadCount(): Outcome<Int> = Outcome.Ok(0)

    override suspend fun deleteComment(commentId: String, albumId: String): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持删除评论")

    override suspend fun tagBlock(): Outcome<TagBlockState> =
        Outcome.Ok(TagBlockState(emptyList(), false, false, null, null, null))

    override suspend fun saveTagBlock(tags: List<String>): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持屏蔽标签")

    override suspend fun register(username: String, email: String, password: String, gender: String): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持在此注册")

    override suspend fun confirmRegister(username: String, code: String): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持在此注册")

    override suspend fun forgotPassword(email: String): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持找回密码")

    override suspend fun tasks(kind: TaskKind): Outcome<TaskList> = Outcome.Ok(TaskList(emptyList(), ""))

    override suspend fun applyTask(kind: TaskKind, userId: String, taskId: String): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持任务")

    override suspend fun checkInYears(userId: String): Outcome<List<String>> = Outcome.Ok(emptyList())

    override suspend fun checkInEvents(year: String): Outcome<List<CheckInEvent>> = Outcome.Ok(emptyList())

    override suspend fun officialArchive(albumId: String): Outcome<OfficialArchive> =
        Outcome.Err("哔咔漫画暂不支持官方下载")

    override suspend fun novelFavorites(page: Int): Outcome<Paged<NovelCard>> =
        Outcome.Ok(Paged(emptyList(), 0))

    override suspend fun toggleNovelFavorite(novelId: String): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持轻小说")

    override suspend fun likeArticle(articleId: String): Outcome<String> =
        Outcome.Err("哔咔漫画暂不支持文章")

    private companion object {
        const val PicaHost = "picaapi.picacomic.com"
        const val PageSize = 20
        const val MaxEpsPages = 200
        const val MaxPageRequests = 200
        const val ChapterCacheSize = 3
    }
}
