package com.jmcomiccu.comic

import com.jmcomiccu.data.searchExcluding
import com.jmcomiccu.platform.decodeLegacyChineseBytes
import com.jmcomiccu.platform.platformCurrentTimeMillis
import io.kazusa.jmcomic.core.api.HomePromoteSection
import io.kazusa.jmcomic.core.image.ImagePlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** CopyManga data source mapped onto the ComicCu page models. */
class CopyMangaRepository(
    val client: CopyMangaClient,
    private val blockedWords: () -> List<String> = { emptyList() },
) : ComicService {
    private val detailUuidCache = mutableMapOf<String, String>()
    private val chapterCache = mutableMapOf<String, ReaderChapter>()
    private var hotTagsCache: List<String> = emptyList()
    private var hotTagsAt = 0L
    private var homeCache: List<HomeSection> = emptyList()
    private var filtersCache: CopyMangaFilters? = null
    private var novelFiltersCache: CopyMangaFilters? = null
    private val volumeTextCache = mutableMapOf<String, NovelText>()

    private suspend fun <T> call(block: suspend () -> T): Outcome<T> = withContext(Dispatchers.Default) {
        try {
            Outcome.Ok(block())
        } catch (error: CancellationException) {
            throw error
        } catch (error: CopyMangaException) {
            Outcome.Err(copyMangaMessage(error))
        } catch (error: Throwable) {
            Outcome.Err(error.message ?: "网络请求失败")
        }
    }

    private fun copyMangaMessage(error: CopyMangaException): String {
        val message = error.cleanMessage()
        return when {
            error.riskControlled -> "拷贝漫画触发风控，请稍后重试或切换线路"
            error.code == 401 || error.code == 403 -> "登录已失效或未登录，请重新登录"
            message.contains("登入", ignoreCase = true) || message.contains("登录", ignoreCase = true) -> message
            else -> message.ifBlank { "请求失败" }
        }
    }

    private fun parseAuthor(comic: JsonObject): String {
        val authors = comic.arr("author")?.mapNotNull { element ->
            when (element) {
                is JsonObject -> element.str("name")
                else -> element.text()
            }
        }.orEmpty()
        if (authors.isNotEmpty()) return authors.joinToString(" / ")
        return comic.str("author_alias").orEmpty()
    }

    private fun parseCard(comic: JsonObject): ComicCard? {
        val id = comic.str("path_word", "uuid") ?: return null
        return ComicCard(
            id = id,
            title = stripHtml(comic.str("name")) ?: "未命名",
            author = parseAuthor(comic),
            coverUrl = comic.str("cover").orEmpty(),
        )
    }

    private fun parseWrappedCard(element: Any?): ComicCard? {
        val obj = element as? JsonObject ?: return null
        val comic = obj.obj("comic") ?: obj
        val card = parseCard(comic) ?: return null
        return card.copy(
            updatedAt = obj.str("datetime_updated", "datetime_created") ?: comic.str("datetime_updated", "datetime_created"),
            popularity = obj.int("popular") ?: comic.int("popular"),
        )
    }

    private fun parseList(root: JsonObject?): Pair<List<ComicCard>, Int?> {
        if (root == null) return emptyList<ComicCard>() to null
        val list = root.arr("list") ?: root.arr("comics") ?: root.arr("results") ?: JsonArray(emptyList())
        val cards = list.mapNotNull { parseWrappedCard(it) }
            .filterNot { it.id in blockedWords() }
            .filterNot { card -> blockedWords().any { word -> word.isNotBlank() && card.title.contains(word, ignoreCase = true) } }
        return cards to root.int("total")
    }

    private fun parseArray(root: JsonObject?, key: String): Pair<List<ComicCard>, Int?> {
        val arr = root?.arr(key) ?: return emptyList<ComicCard>() to null
        val cards = arr.mapNotNull { parseWrappedCard(it) }
        return cards to (root.int("total") ?: cards.size)
    }

    private fun parseCardListFromArray(arr: JsonArray): List<ComicCard> = arr.mapNotNull { parseWrappedCard(it) }

    private fun pageOffset(page: Int, limit: Int): Int = (page.coerceAtLeast(1) - 1) * limit

    // ---- ComicSource ----

    override suspend fun homeSections(): Outcome<List<HomeSection>> = call {
        val results = client.api("GET", "/api/v3/h5/homeIndex").obj() ?: JsonObject(emptyMap())
        val sections = buildList {
            results.arr("recComics")?.let { arr ->
                val cards = parseCardListFromArray(arr)
                if (cards.isNotEmpty()) add(section("rec", "推荐", cards))
            }
            results.arr("hotComics")?.let { arr ->
                val cards = parseCardListFromArray(arr)
                if (cards.isNotEmpty()) add(section("hot", "热门更新", cards))
            }
            results.arr("newComics")?.let { arr ->
                val cards = parseCardListFromArray(arr)
                if (cards.isNotEmpty()) add(section("new", "最新上架", cards))
            }
            results.obj("finishComics")?.let { obj ->
                val cards = parseCardListFromArray(obj.arr("list") ?: JsonArray(emptyList()))
                if (cards.isNotEmpty()) add(section("finish", "完结漫画", cards))
            }
            results.arr("rankDayComics")?.let { arr ->
                val cards = parseCardListFromArray(arr)
                if (cards.isNotEmpty()) add(section("rankDay", "日榜", cards))
            }
            results.arr("rankWeekComics")?.let { arr ->
                val cards = parseCardListFromArray(arr)
                if (cards.isNotEmpty()) add(section("rankWeek", "周榜", cards))
            }
            results.arr("rankMonthComics")?.let { arr ->
                val cards = parseCardListFromArray(arr)
                if (cards.isNotEmpty()) add(section("rankMonth", "月榜", cards))
            }
        }
        homeCache = sections
        sections
    }

    private fun section(id: String, title: String, cards: List<ComicCard>): HomeSection = HomeSection(
        id = id,
        title = title,
        comics = cards,
        source = HomePromoteSection(
            id = id,
            title = title,
            slug = id,
            type = "copycu",
            filterValue = null,
            content = emptyList(),
            raw = emptyMap(),
        ),
    )

    override suspend fun sectionPage(section: HomeSection, page: Int): Outcome<ComicPage> =
        if (page <= 1) Outcome.Ok(ComicPage(section.comics, section.comics.size)) else Outcome.Ok(ComicPage(emptyList(), section.comics.size))

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> = call {
        val dateType = when (time.trim().lowercase()) {
            "w", "week" -> "week"
            "m", "month" -> "month"
            "d", "day" -> "day"
            else -> null
        }
        if (dateType != null) {
            val res = client.api(
                "GET",
                "/api/v3/ranks",
                query = mapOf("type" to "1", "date_type" to dateType, "limit" to "21", "offset" to pageOffset(page, 21).toString()),
            ).obj()
            val (cards, total) = parseList(res)
            return@call ComicPage(cards, total)
        }
        val query = linkedMapOf(
            "free_type" to "0",
            "limit" to "21",
            "offset" to pageOffset(page, 21).toString(),
            "ordering" to "-datetime_updated",
        )
        val theme = category.trim().takeUnless { it.isEmpty() || it == "0" || it == "all" }
        if (theme != null) query["theme"] = theme
        val res = client.api("GET", "/api/v3/comics", query = query).obj()
        val (cards, total) = parseList(res)
        ComicPage(cards, total)
    }

    override suspend fun browseFilters(theme: String, top: String, ordering: String, page: Int): Outcome<ComicPage> = call {
        val query = linkedMapOf(
            "free_type" to "0",
            "limit" to "21",
            "offset" to pageOffset(page, 21).toString(),
            "ordering" to if (ordering == "popular") "-popular" else "-datetime_updated",
        )
        if (theme.isNotBlank()) query["theme"] = theme
        if (top.isNotBlank()) query["top"] = top
        val res = client.api("GET", "/api/v3/comics", query = query).obj()
        val (cards, total) = parseList(res)
        ComicPage(cards, total)
    }

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> = call {
        val res = client.api(
            "GET",
            "/api/v3/search/comic",
            query = mapOf("q" to query, "limit" to "21", "offset" to pageOffset(page, 21).toString()),
        ).obj()
        val (cards, total) = parseList(res)
        ComicPage(cards, total)
    }

    private suspend fun loadDetail(pathWord: String): JsonObject {
        val root = client.api("GET", "/api/v3/comic2/${percentEncodeValue(pathWord)}").obj()
            ?: throw CopyMangaException(-1, "漫画详情数据异常")
        return root
    }

    private suspend fun loadChapters(pathWord: String, groups: JsonObject?, comicUuid: String): List<ComicChapter> {
        val groupKey = when {
            groups == null -> "default"
            groups.containsKey("default") -> "default"
            else -> groups.keys.firstOrNull() ?: "default"
        }
        val chapters = mutableListOf<ComicChapter>()
        var offset = 0
        var total = Int.MAX_VALUE
        var pages = 0
        while (offset < total && pages < 30) {
            pages++
            val res = client.api(
                "GET",
                "/api/v3/comic/${percentEncodeValue(pathWord)}/group/${percentEncodeValue(groupKey)}/chapters",
                query = mapOf("limit" to "100", "offset" to offset.toString()),
            ).obj() ?: break
            val list = res.arr("list") ?: break
            total = res.int("total") ?: list.size
            for (item in list) {
                val chapter = item as? JsonObject ?: continue
                val uuid = chapter.str("uuid") ?: continue
                val index = chapter.int("index") ?: chapters.size
                val name = stripHtml(chapter.str("name"))?.takeIf { it.isNotBlank() }
                chapters += ComicChapter(
                    id = "$pathWord|$uuid",
                    number = index,
                    name = name,
                )
            }
            if (list.size < 100) break
            offset += list.size
        }
        if (chapters.isEmpty()) {
            // Some mirrors return chapters directly in the detail payload.
            return emptyList()
        }
        return chapters
    }

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = call {
        val root = loadDetail(albumId)
        val results = root.obj("results") ?: root
        val comic = results.obj("comic") ?: throw CopyMangaException(-1, "漫画不存在或已下架")
        val pathWord = comic.str("path_word") ?: albumId
        val uuid = comic.str("uuid").orEmpty()
        if (uuid.isNotBlank()) {
            detailUuidCache[pathWord] = uuid
            client.saveFavoriteCache(pathWord, uuid)
        }
        val groups = results.obj("groups")
        val chapters = loadChapters(pathWord, groups, uuid)
        val cover = comic.str("cover").orEmpty()
        var favorite = false
        if (client.isLoggedIn) {
            favorite = runCatching {
                val query = favoriteQuery(pathWord)
                val value = query?.get("collect")
                value != null && value.text() != "0" && value.text() != "false"
            }.getOrDefault(false)
        }
        ComicDetail(
            id = pathWord,
            title = stripHtml(comic.str("name")) ?: "未命名",
            authors = comic.arr("author")?.mapNotNull { element ->
                when (element) {
                    is JsonObject -> element.str("name")
                    else -> element.text()
                }
            }?.filter { it.isNotBlank() }.orEmpty(),
            description = stripHtml(comic.str("brief")),
            coverUrl = cover,
            pageCount = chapters.size.takeIf { it > 0 },
            views = results.int("popular") ?: comic.int("popular"),
            likes = null,
            commentCount = null,
            tags = comic.arr("theme")?.mapNotNull { (it as? JsonObject)?.str("name") }.orEmpty(),
            works = comic.arr("parodies")?.mapNotNull { (it as? JsonObject)?.str("name") }.orEmpty(),
            actors = emptyList(),
            chapters = chapters,
            related = emptyList(),
            favorite = favorite,
            liked = false,
        )
    }

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = call {
        chapterCache[chapterId]?.let { return@call it }
        val separator = chapterId.indexOf('|')
        if (separator <= 0) throw CopyMangaException(-1, "章节编号无效")
        val pathWord = chapterId.substring(0, separator)
        val uuid = chapterId.substring(separator + 1)
        val root = client.api(
            "GET",
            "/api/v3/comic/${percentEncodeValue(pathWord)}/chapter2/${percentEncodeValue(uuid)}",
        ).obj() ?: throw CopyMangaException(-1, "章节数据异常")
        val results = root.obj("results") ?: root
        if (results.bool("is_lock") == true) {
            throw CopyMangaException(403, "该章节需要登录、付费或暂时不可用")
        }
        val chapter = results.obj("chapter") ?: throw CopyMangaException(-1, "章节不存在")
        val contents = chapter.arr("contents")?.mapNotNull { (it as? JsonObject)?.str("url") }.orEmpty()
        if (contents.isEmpty()) {
            throw CopyMangaException(403, "该章节暂时没有可显示的图片（可能需要登录、付费或线路受限）")
        }
        val words = chapter.arr("words")?.mapNotNull { it.text()?.toIntOrNull() }
        val ordered = if (words != null && words.size == contents.size) {
            val result = arrayOfNulls<String>(contents.size)
            for (i in words.indices) {
                val target = words[i]
                if (target in result.indices) result[target] = contents[i]
            }
            result.filterNotNull().toList().ifEmpty { contents }
        } else contents
        val pages = ordered.mapIndexed { index, url ->
            ReaderPage(
                index = index,
                url = url,
                plan = identityPlan(url),
                headers = CopyMangaImageHeaders,
            )
        }
        val loaded = ReaderChapter(chapterId = chapterId, pages = pages)
        chapterCache[chapterId] = loaded
        loaded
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
        val obj = client.login(username.trim(), password)
        val info = runCatching { client.memberInfo() }.getOrNull()
        val merged = JsonObject(obj.toMutableMap().apply {
            info?.forEach { (k, v) -> if (!containsKey(k) || this[k]?.text().isNullOrBlank()) this[k] = v }
        })
        val userId = merged.str("user_id", "id", "uid") ?: username.trim()
        UserAccount(
            id = userId,
            username = merged.str("username", "nickname", "name") ?: username.trim(),
            avatarUrl = merged.str("photo", "avatar", "headimg"),
            level = merged.int("level", "level_id"),
            levelName = merged.str("level_name", "levelName"),
            exp = merged.int("exp", "exp_value"),
            nextLevelExp = merged.int("nextLevelExp", "next_level_exp"),
            coins = merged.int("coin", "coin_value", "coins"),
            favoriteCount = merged.int("collect_count", "favorite_count", "bookrack_count"),
            favoriteLimit = merged.int("collect_max", "favorite_limit"),
        )
    }

    override fun logout() {
        client.logout()
    }

    override suspend fun favorites(page: Int, order: FavoriteOrder, folderId: String): Outcome<FavoritesPage> = call {
        val ordering = when (order) {
            FavoriteOrder.Added -> "-datetime_modifier"
            FavoriteOrder.Updated -> "-datetime_updated"
        }
        val res = client.api(
            "GET",
            "/api/v3/member/collect/comics",
            query = mapOf(
                "free_type" to "1",
                "limit" to "21",
                "offset" to pageOffset(page, 21).toString(),
                "ordering" to ordering,
            ),
        ).obj()
        val (cards, total) = parseList(res)
        FavoritesPage(ComicPage(cards, total), emptyList())
    }

    private suspend fun favoriteQuery(pathWord: String): JsonObject? {
        val root = client.api(
            "GET",
            "/api/v3/comic2/${percentEncodeValue(pathWord)}/query",
        ).obj() ?: return null
        return root.obj("results")
    }

    private suspend fun resolveUuid(albumId: String): String {
        detailUuidCache[albumId]?.let { return it }
        client.favoriteCache(albumId)?.let { detailUuidCache[albumId] = it; return it }
        val root = loadDetail(albumId)
        val results = root.obj("results") ?: root
        val uuid = results.obj("comic")?.str("uuid") ?: throw CopyMangaException(-1, "无法获取漫画编号")
        detailUuidCache[albumId] = uuid
        client.saveFavoriteCache(albumId, uuid)
        return uuid
    }

    override suspend fun toggleFavorite(albumId: String, current: Boolean): Outcome<Boolean> = call {
        val uuid = resolveUuid(albumId)
        client.api(
            method = "POST",
            path = "/api/v3/member/collect/comic",
            form = mapOf("comic_id" to uuid, "is_collect" to if (current) "0" else "1"),
            allowRetry = false,
        )
        !current
    }

    override suspend fun addFolder(name: String): Outcome<Unit> = Outcome.Err("CoComic 暂不支持自定义收藏夹")
    override suspend fun renameFolder(folderId: String, name: String): Outcome<Unit> = Outcome.Err("CoComic 暂不支持自定义收藏夹")
    override suspend fun deleteFolder(folderId: String): Outcome<Unit> = Outcome.Err("CoComic 暂不支持自定义收藏夹")
    override suspend fun moveToFolder(albumIds: List<String>, folderId: String): Outcome<Unit> = Outcome.Err("CoComic 暂不支持自定义收藏夹")

    override suspend fun like(albumId: String): Outcome<Unit> = Outcome.Ok(Unit)

    override suspend fun watchHistory(page: Int): Outcome<ComicPage> = call {
        val res = client.api(
            "GET",
            "/api/v3/member/browse/comics",
            query = mapOf("free_type" to "1", "limit" to "21", "offset" to pageOffset(page, 21).toString()),
        ).obj()
        val (cards, total) = parseList(res)
        ComicPage(cards, total)
    }

    override suspend fun deleteWatchHistory(albumId: String): Outcome<Unit> = Outcome.Ok(Unit)
    override suspend fun dailyCheckIn(userId: String): Outcome<DailyCheckIn?> = Outcome.Ok(null)
    override suspend fun checkIn(userId: String, dailyId: String): Outcome<String> = Outcome.Err("CoComic 暂不支持签到")
    override suspend fun makeUpCheckIn(userId: String, dailyId: String, date: LocalDate): Outcome<String> = Outcome.Err("CoComic 暂不支持签到")

    override suspend fun comments(albumId: String, page: Int): Outcome<CommentPage> = Outcome.Ok(CommentPage(emptyList(), 0))
    override suspend fun postComment(albumId: String, text: String, replyTo: String?): Outcome<String> = Outcome.Err("CoComic 暂不支持评论")
    override suspend fun tagFavorites(): Outcome<List<String>> = Outcome.Ok(emptyList())
    override suspend fun updateTagFavorites(tags: List<String>, add: Boolean): Outcome<Unit> = Outcome.Err("CoComic 暂不支持标签收藏")
    override suspend fun notifications(kind: NotificationKind, page: Int): Outcome<NotificationPage> = Outcome.Ok(NotificationPage(emptyList(), 0))
    override suspend fun markNotificationRead(id: String): Outcome<Unit> = Outcome.Ok(Unit)

    // ---- LineSource ----

    override suspend fun lines(): Outcome<LineState> = withContext(Dispatchers.Default) {
        Outcome.Ok(
            LineState(
                apiManual = client.manualHost(),
                apiCurrent = client.currentHost(),
                apiHosts = client.apiHostsState(),
                shunt = null,
                shunts = emptyList(),
                imageCurrent = null,
            )
        )
    }

    override suspend fun probeApiHosts(): List<LineProbe> = client.probeHosts()
    override fun useApiHost(host: String?): Outcome<Unit> = client.useApiHost(host)
    override suspend fun useShunt(id: String?): Outcome<Unit> = Outcome.Ok(Unit)

    // ---- ExploreSource ----

    override suspend fun hotTags(): Outcome<List<String>> = call {
        val now = platformCurrentTimeMillis()
        if (hotTagsCache.isNotEmpty() && now - hotTagsAt < 5 * 60_000L) return@call hotTagsCache
        val tags = runCatching {
            val results = client.api("GET", "/api/v3/h5/homeIndex").obj() ?: return@runCatching emptyList()
            val found = mutableListOf<String>()
            fun collect(arr: JsonArray?) {
                arr?.forEach { item ->
                    val obj = item as? JsonObject ?: return@forEach
                    val comic = obj.obj("comic") ?: obj
                    comic.arr("theme")?.forEach { t ->
                        (t as? JsonObject)?.str("name")?.takeIf { it.isNotBlank() }?.let { found += it }
                    }
                }
            }
            collect(results.arr("hotComics"))
            collect(results.arr("newComics"))
            collect(results.arr("rankDayComics"))
            found.distinct().take(12)
        }.getOrDefault(emptyList())
        val finalTags = tags.ifEmpty { listOf("奇幻", "懸疑", "愛情", "校園", "搞笑", "冒險", "科幻", "日常") }
        hotTagsCache = finalTags
        hotTagsAt = now
        finalTags
    }

    override suspend fun copyFilters(): Outcome<CopyMangaFilters> = withContext(Dispatchers.Default) {
        filtersCache?.let { return@withContext Outcome.Ok(it) }
        val parsed = runCatching {
            val results = client.api("GET", "/api/v3/h5/filter/comic/tags", query = mapOf("type" to "1")).obj()
                ?: return@runCatching null
            val themes = results.arr("theme")?.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val name = obj.str("name") ?: return@mapNotNull null
                val value = obj.str("path_word") ?: return@mapNotNull null
                FilterOption(name, value)
            }.orEmpty()
            val top = results.arr("top")?.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val name = obj.str("name") ?: return@mapNotNull null
                val value = obj.str("path_word") ?: return@mapNotNull null
                FilterOption(name, value)
            }.orEmpty()
            val ordering = results.arr("ordering")?.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val name = obj.str("name") ?: return@mapNotNull null
                val value = obj.str("path_word") ?: return@mapNotNull null
                FilterOption(name, value)
            }.orEmpty()
            if (themes.isEmpty()) null else CopyMangaFilters(themes, top, ordering.ifEmpty { fallbackOrdering })
        }.getOrNull() ?: fallbackFilters
        filtersCache = parsed
        Outcome.Ok(parsed)
    }

    private val fallbackOrdering = listOf(
        FilterOption("更新時間", "datetime_updated"),
        FilterOption("熱度", "popular"),
    )

    private val fallbackFilters = CopyMangaFilters(
        themes = listOf(
            FilterOption("愛情", "aiqing"), FilterOption("歡樂向", "huanlexiang"),
            FilterOption("冒險", "maoxian"), FilterOption("百合", "baihe"),
            FilterOption("奇幻", "qihuan"), FilterOption("校园", "xiaoyuan"),
            FilterOption("科幻", "kehuan"), FilterOption("東方", "dongfang"),
            FilterOption("耽美", "danmei"), FilterOption("TL", "teenslove"),
            FilterOption("格鬥", "gedou"), FilterOption("轻小说", "qingxiaoshuo"),
            FilterOption("生活", "shenghuo"), FilterOption("其他", "qita"),
            FilterOption("悬疑", "xuanyi"), FilterOption("萌系", "mengxi"),
            FilterOption("神鬼", "shengui"), FilterOption("职场", "zhichang"),
            FilterOption("治愈", "zhiyu"), FilterOption("节操", "jiecao"),
        ),
        top = listOf(
            FilterOption("日漫", "japan"),
            FilterOption("韓漫", "korea"),
            FilterOption("美漫", "west"),
            FilterOption("已完結", "finish"),
        ),
        ordering = fallbackOrdering,
    )

    override suspend fun novelFilters(): Outcome<CopyMangaFilters> = withContext(Dispatchers.Default) {
        novelFiltersCache?.let { return@withContext Outcome.Ok(it) }
        val parsed = runCatching {
            val results = client.api("GET", "/api/v3/h5/filter/book/tags").obj() ?: return@runCatching null
            val themes = results.arr("theme")?.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val name = obj.str("name") ?: return@mapNotNull null
                val value = obj.str("path_word") ?: return@mapNotNull null
                FilterOption(name, value)
            }.orEmpty()
            val top = results.arr("top")?.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val name = obj.str("name") ?: return@mapNotNull null
                val value = obj.str("path_word") ?: return@mapNotNull null
                FilterOption(name, value)
            }.orEmpty()
            val ordering = results.arr("ordering")?.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val name = obj.str("name") ?: return@mapNotNull null
                val value = obj.str("path_word") ?: return@mapNotNull null
                FilterOption(name, value)
            }.orEmpty()
            if (themes.isEmpty()) null else CopyMangaFilters(themes, top, ordering.ifEmpty { fallbackOrdering })
        }.getOrNull() ?: fallbackFilters
        novelFiltersCache = parsed
        Outcome.Ok(parsed)
    }

    override suspend fun browseNovels(theme: String, top: String, ordering: String, page: Int): Outcome<Paged<NovelCard>> = call {
        val query = linkedMapOf(
            "limit" to "21",
            "offset" to pageOffset(page, 21).toString(),
            "ordering" to if (ordering == "popular") "-popular" else "-datetime_updated",
        )
        if (theme.isNotBlank()) query["theme"] = theme
        if (top.isNotBlank()) query["top"] = top
        val res = client.api("GET", "/api/v3/books", query = query).obj()
        parseNovelPaged(res)
    }

    override suspend fun latest(page: Int): Outcome<ComicPage> = call {
        val res = client.api(
            "GET",
            "/api/v3/comics",
            query = mapOf("free_type" to "0", "limit" to "21", "offset" to pageOffset(page, 21).toString()),
        ).obj()
        val (cards, total) = parseList(res)
        ComicPage(cards, total)
    }

    override suspend fun randomRecommend(): Outcome<ComicPage> = call {
        val offset = kotlin.random.Random.nextInt(0, 200)
        val res = client.api(
            "GET",
            "/api/v3/comics",
            query = mapOf("free_type" to "0", "limit" to "12", "offset" to offset.toString()),
        ).obj()
        val (cards, total) = parseList(res)
        ComicPage(cards, total)
    }

    override suspend fun weekMenu(): Outcome<WeekMenu> = Outcome.Ok(
        WeekMenu(
            issues = listOf(WeekOption("day", "日榜"), WeekOption("week", "周榜"), WeekOption("month", "月榜")),
            kinds = listOf(WeekOption("1", "全部")),
        )
    )

    override suspend fun weekComics(issueId: String, kindId: String, page: Int): Outcome<ComicPage> = call {
        val res = client.api(
            "GET",
            "/api/v3/ranks",
            query = mapOf(
                "type" to kindId.ifBlank { "1" },
                "date_type" to issueId.ifBlank { "week" },
                "limit" to "21",
                "offset" to pageOffset(page, 21).toString(),
            ),
        ).obj()
        val (cards, total) = parseList(res)
        ComicPage(cards, total)
    }

    override suspend fun serials(day: Int, page: Int): Outcome<ComicPage> = latest(page)

    override suspend fun creators(page: Int, query: String): Outcome<Paged<Creator>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun creatorWorks(page: Int, query: String): Outcome<Paged<CreatorWorkCard>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun authorWorks(authorId: String): Outcome<List<CreatorWorkCard>> = Outcome.Ok(emptyList())
    override suspend fun creatorWork(workId: String): Outcome<CreatorWorkView> = Outcome.Err("CoComic 暂不支持创作者专栏")
    private fun parseNovelCard(obj: JsonObject): NovelCard? {
        val id = obj.str("path_word", "uuid") ?: return null
        val authors = obj.arr("author")?.mapNotNull { element ->
            when (element) {
                is JsonObject -> element.str("name")
                else -> element.text()
            }
        }.orEmpty().joinToString(" / ")
        return NovelCard(
            id = id,
            title = stripHtml(obj.str("name")) ?: "未命名",
            author = authors,
            coverUrl = obj.str("cover"),
            lastChapter = obj.str("last_chapter_name") ?: (obj.obj("last_chapter")?.str("name")).orEmpty(),
        )
    }

    private fun parseNovelPaged(root: JsonObject?): Paged<NovelCard> {
        val obj = root ?: return Paged(emptyList(), 0)
        val list = obj.arr("list") ?: JsonArray(emptyList())
        val cards = list.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            parseNovelCard(item.obj("book") ?: item)
        }
        return Paged(cards, obj.int("total") ?: cards.size)
    }

    private suspend fun loadBookDetail(novelId: String): JsonObject {
        val root = client.api("GET", "/api/v3/book/${percentEncodeValue(novelId)}").obj()
            ?: throw CopyMangaException(-1, "轻小说详情数据异常")
        return root
    }

    override suspend fun novels(page: Int, order: String): Outcome<Paged<NovelCard>> = call {
        val res = client.api(
            "GET",
            "/api/v3/books",
            query = mapOf(
                "ordering" to if (order == "mv" || order == "popular") "-popular" else "-datetime_updated",
                "limit" to "21",
                "offset" to pageOffset(page, 21).toString(),
            ),
        ).obj()
        parseNovelPaged(res)
    }

    override suspend fun searchNovels(query: String, page: Int): Outcome<Paged<NovelCard>> = call {
        val res = client.api(
            "GET",
            "/api/v3/search/books",
            query = mapOf(
                "q" to query,
                "q_type" to "",
                "limit" to "21",
                "offset" to pageOffset(page, 21).toString(),
            ),
        ).obj()
        parseNovelPaged(res)
    }

    override suspend fun novel(novelId: String): Outcome<NovelInfo> = call {
        val root = loadBookDetail(novelId)
        val results = root.obj("results") ?: root
        val book = results.obj("book") ?: throw CopyMangaException(-1, "轻小说不存在或已下架")
        val pathWord = book.str("path_word") ?: novelId
        val uuid = book.str("uuid").orEmpty()
        if (uuid.isNotBlank()) client.saveFavoriteCache("book:$pathWord", uuid)
        val volumeRoot = client.api("GET", "/api/v3/book/${percentEncodeValue(pathWord)}/volumes").obj()
        val volumeItems = volumeRoot?.arr("list").orEmpty()
        val chapters = volumeItems.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id") ?: return@mapNotNull null
            NovelChapterItem(
                id = "$pathWord|$id",
                title = stripHtml(obj.str("name")) ?: "卷 $id",
                isNew = false,
            )
        }
        val author = book.arr("author")?.mapNotNull { element ->
            when (element) {
                is JsonObject -> element.str("name")
                else -> element.text()
            }
        }.orEmpty().joinToString(" / ")
        NovelInfo(
            id = pathWord,
            title = stripHtml(book.str("name")) ?: "未命名",
            author = author,
            coverUrl = book.str("cover"),
            description = stripHtml(book.str("brief")),
            tags = book.arr("theme")?.mapNotNull { (it as? JsonObject)?.str("name") }.orEmpty(),
            views = results.int("popular") ?: book.int("popular"),
            likes = null,
            updated = book.str("datetime_updated").orEmpty(),
            status = book.obj("status")?.str("display").orEmpty(),
            chapters = chapters,
            related = emptyList(),
        )
    }

    override suspend fun novelChapter(chapterId: String): Outcome<NovelText> = call {
        volumeTextCache[chapterId]?.let { return@call it }
        val sep = chapterId.indexOf('|')
        if (sep <= 0) throw CopyMangaException(-1, "小说章节编号无效")
        val pathWord = chapterId.substring(0, sep)
        val volumeId = chapterId.substring(sep + 1)
        val root = client.api(
            "GET",
            "/api/v3/book/${percentEncodeValue(pathWord)}/volume/${percentEncodeValue(volumeId)}",
        ).obj() ?: throw CopyMangaException(-1, "小说章节数据异常")
        val results = root.obj("results") ?: root
        if (results.bool("is_lock") == true) {
            throw CopyMangaException(403, "该卷需要登录、付费或暂时不可用")
        }
        val volume = results.obj("volume") ?: throw CopyMangaException(-1, "小说卷不存在")
        val address = volume.str("txt_addr")
        if (address.isNullOrBlank()) throw CopyMangaException(403, "该卷暂时没有可显示的内容")
        val bytes = client.downloadBytes(address)
        val encoding = volume.str("txt_encoding").orEmpty()
        val text = if (encoding.contains("GBK", ignoreCase = true) || encoding.contains("GB2312", ignoreCase = true)) {
            decodeLegacyChineseBytes(bytes)
        } else {
            runCatching { bytes.decodeToString() }.getOrElse { decodeLegacyChineseBytes(bytes) }
        }
        val paragraphs = text.replace("\r\n", "\n").replace('\r', '\n')
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val result = NovelText(
            title = stripHtml(volume.str("name")) ?: "第 $volumeId 卷",
            paragraphs = paragraphs,
        )
        volumeTextCache[chapterId] = result
        result
    }
    override suspend fun articles(page: Int, type: String): Outcome<Paged<ArticleCard>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun article(articleId: String): Outcome<ArticleInfo> = Outcome.Err("CoComic 暂不支持文章")

    // ---- MemberSource ----

    override suspend fun trackedComics(page: Int): Outcome<Paged<TrackedComic>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun toggleTracking(albumId: String): Outcome<String> = Outcome.Err("CoComic 暂不支持追更")
    override suspend fun unreadCount(): Outcome<Int> = Outcome.Ok(0)
    override suspend fun deleteComment(commentId: String, albumId: String): Outcome<String> = Outcome.Err("CoComic 暂不支持评论")
    override suspend fun tagBlock(): Outcome<TagBlockState> = Outcome.Ok(TagBlockState(emptyList(), false, false, null, null, null))
    override suspend fun saveTagBlock(tags: List<String>): Outcome<String> = Outcome.Err("CoComic 暂不支持屏蔽标签")
    override suspend fun register(username: String, email: String, password: String, gender: String): Outcome<String> = Outcome.Err("CoComic 暂不支持注册")
    override suspend fun confirmRegister(username: String, code: String): Outcome<String> = Outcome.Err("CoComic 暂不支持注册")
    override suspend fun forgotPassword(email: String): Outcome<String> = Outcome.Err("CoComic 暂不支持找回密码")
    override suspend fun tasks(kind: TaskKind): Outcome<TaskList> = Outcome.Ok(TaskList(emptyList(), ""))
    override suspend fun applyTask(kind: TaskKind, userId: String, taskId: String): Outcome<String> = Outcome.Err("CoComic 暂不支持任务")
    override suspend fun checkInYears(userId: String): Outcome<List<String>> = Outcome.Ok(emptyList())
    override suspend fun checkInEvents(year: String): Outcome<List<CheckInEvent>> = Outcome.Ok(emptyList())
    override suspend fun officialArchive(albumId: String): Outcome<OfficialArchive> = Outcome.Err("CoComic 暂不支持官方下载")
    override suspend fun novelFavorites(page: Int): Outcome<Paged<NovelCard>> = call {
        val res = client.api(
            "GET",
            "/api/v3/member/collect/books",
            query = mapOf(
                "free_type" to "1",
                "limit" to "21",
                "offset" to pageOffset(page, 21).toString(),
                "ordering" to "-datetime_updated",
            ),
        ).obj()
        parseNovelPaged(res)
    }

    override suspend fun toggleNovelFavorite(novelId: String): Outcome<String> = call {
        val root = loadBookDetail(novelId)
        val book = (root.obj("results") ?: root).obj("book") ?: throw CopyMangaException(-1, "轻小说不存在")
        val uuid = book.str("uuid") ?: throw CopyMangaException(-1, "无法获取轻小说编号")
        val query = runCatching {
            client.api("GET", "/api/v3/book/${percentEncodeValue(novelId)}/query").obj()?.obj("results")
        }.getOrNull()
        val collect = query?.get("collect")
        val currently = collect != null && collect.text() != "0" && collect.text() != "false"
        client.api(
            method = "POST",
            path = "/api/v3/member/collect/book",
            form = mapOf("book_id" to uuid, "is_collect" to if (currently) "0" else "1"),
            allowRetry = false,
        )
        if (currently) "已取消收藏" else "已加入收藏"
    }
    override suspend fun likeArticle(articleId: String): Outcome<String> = Outcome.Err("CoComic 暂不支持文章")
}
