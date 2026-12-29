package com.jmcomiccu.comic

import com.jmcomiccu.platform.platformCurrentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/** Base class for scraper sources; unsupported features return safe empty/error outcomes. */
abstract class ScraperComicService : ComicService {
    protected suspend fun <T> runCatchingSource(block: suspend () -> T): Outcome<T> = withContext(Dispatchers.Default) {
        try {
            Outcome.Ok(block())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Outcome.Err(error.message?.trim()?.ifBlank { null } ?: "请求失败")
        }
    }

    override suspend fun homeSections(): Outcome<List<HomeSection>> = Outcome.Err("该图源暂不支持首页")

    override suspend fun sectionPage(section: HomeSection, page: Int): Outcome<ComicPage> =
        if (page <= 1) Outcome.Ok(ComicPage(section.comics, section.comics.size))
        else Outcome.Ok(ComicPage(emptyList(), section.comics.size))

    override suspend fun browse(category: String, order: String, time: String, page: Int): Outcome<ComicPage> =
        Outcome.Err("该图源暂不支持分类")

    override suspend fun search(query: String, order: String, page: Int): Outcome<ComicPage> =
        Outcome.Err("该图源暂不支持搜索")

    override suspend fun detail(albumId: String): Outcome<ComicDetail> = Outcome.Err("该图源暂不支持详情")

    override suspend fun chapter(chapterId: String): Outcome<ReaderChapter> = Outcome.Err("该图源暂不支持阅读")

    override suspend fun login(username: String, password: String): Outcome<UserAccount> =
        Outcome.Err("该图源暂不支持登录")

    override fun logout() = Unit

    override suspend fun favorites(page: Int, order: FavoriteOrder, folderId: String): Outcome<FavoritesPage> =
        Outcome.Err("该图源暂不支持账号收藏")

    override suspend fun toggleFavorite(albumId: String, current: Boolean): Outcome<Boolean> =
        Outcome.Err("该图源暂不支持收藏")

    override suspend fun addFolder(name: String): Outcome<Unit> = Outcome.Err("该图源暂不支持收藏夹")
    override suspend fun renameFolder(folderId: String, name: String): Outcome<Unit> = Outcome.Err("该图源暂不支持收藏夹")
    override suspend fun deleteFolder(folderId: String): Outcome<Unit> = Outcome.Err("该图源暂不支持收藏夹")
    override suspend fun moveToFolder(albumIds: List<String>, folderId: String): Outcome<Unit> =
        Outcome.Err("该图源暂不支持收藏夹")

    override suspend fun like(albumId: String): Outcome<Unit> = Outcome.Err("该图源暂不支持点赞")
    override suspend fun watchHistory(page: Int): Outcome<ComicPage> = Outcome.Err("该图源暂不支持云端历史")
    override suspend fun deleteWatchHistory(albumId: String): Outcome<Unit> = Outcome.Err("该图源暂不支持云端历史")
    override suspend fun dailyCheckIn(userId: String): Outcome<DailyCheckIn?> = Outcome.Ok(null)
    override suspend fun checkIn(userId: String, dailyId: String): Outcome<String> = Outcome.Err("该图源暂不支持签到")
    override suspend fun makeUpCheckIn(userId: String, dailyId: String, date: LocalDate): Outcome<String> =
        Outcome.Err("该图源暂不支持签到")

    override suspend fun comments(albumId: String, page: Int): Outcome<CommentPage> = Outcome.Ok(CommentPage(emptyList(), 0))
    override suspend fun postComment(albumId: String, text: String, replyTo: String?): Outcome<String> =
        Outcome.Err("该图源暂不支持评论")

    override suspend fun tagFavorites(): Outcome<List<String>> = Outcome.Ok(emptyList())
    override suspend fun updateTagFavorites(tags: List<String>, add: Boolean): Outcome<Unit> =
        Outcome.Err("该图源暂不支持标签收藏")
    override suspend fun notifications(kind: NotificationKind, page: Int): Outcome<NotificationPage> =
        Outcome.Ok(NotificationPage(emptyList(), 0))
    override suspend fun markNotificationRead(id: String): Outcome<Unit> = Outcome.Ok(Unit)

    override suspend fun lines(): Outcome<LineState> = Outcome.Err("未配置线路")
    override suspend fun probeApiHosts(): List<LineProbe> = emptyList()
    override fun useApiHost(host: String?): Outcome<Unit> = Outcome.Ok(Unit)
    override suspend fun useShunt(id: String?): Outcome<Unit> = Outcome.Ok(Unit)

    override suspend fun hotTags(): Outcome<List<String>> = Outcome.Ok(emptyList())
    override suspend fun latest(page: Int): Outcome<ComicPage> = browse("", "", "", page)
    override suspend fun randomRecommend(): Outcome<ComicPage> = Outcome.Err("该图源暂不支持随机推荐")
    override suspend fun weekMenu(): Outcome<WeekMenu> = Outcome.Ok(WeekMenu(emptyList(), emptyList()))
    override suspend fun weekComics(issueId: String, kindId: String, page: Int): Outcome<ComicPage> =
        Outcome.Err("该图源暂不支持每周推荐")

    override suspend fun serials(day: Int, page: Int): Outcome<ComicPage> = Outcome.Err("该图源暂不支持连载表")
    override suspend fun creators(page: Int, query: String): Outcome<Paged<Creator>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun creatorWorks(page: Int, query: String): Outcome<Paged<CreatorWorkCard>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun authorWorks(authorId: String): Outcome<List<CreatorWorkCard>> = Outcome.Ok(emptyList())
    override suspend fun creatorWork(workId: String): Outcome<CreatorWorkView> = Outcome.Err("该图源暂不支持创作者专栏")
    override suspend fun novels(page: Int, order: String): Outcome<Paged<NovelCard>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun searchNovels(query: String, page: Int): Outcome<Paged<NovelCard>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun novel(novelId: String): Outcome<NovelInfo> = Outcome.Err("该图源暂不支持轻小说")
    override suspend fun novelChapter(chapterId: String): Outcome<NovelText> = Outcome.Err("该图源暂不支持轻小说")
    override suspend fun articles(page: Int, type: String): Outcome<Paged<ArticleCard>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun article(articleId: String): Outcome<ArticleInfo> = Outcome.Err("该图源暂不支持文章")

    override suspend fun trackedComics(page: Int): Outcome<Paged<TrackedComic>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun toggleTracking(albumId: String): Outcome<String> = Outcome.Err("该图源暂不支持追更")
    override suspend fun unreadCount(): Outcome<Int> = Outcome.Ok(0)
    override suspend fun deleteComment(commentId: String, albumId: String): Outcome<String> = Outcome.Err("该图源暂不支持删除评论")
    override suspend fun tagBlock(): Outcome<TagBlockState> = Outcome.Ok(TagBlockState(emptyList(), false, false, null, null, null))
    override suspend fun saveTagBlock(tags: List<String>): Outcome<String> = Outcome.Err("该图源暂不支持屏蔽标签")
    override suspend fun register(username: String, email: String, password: String, gender: String): Outcome<String> =
        Outcome.Err("该图源暂不支持在此注册")
    override suspend fun confirmRegister(username: String, code: String): Outcome<String> = Outcome.Err("该图源暂不支持在此注册")
    override suspend fun forgotPassword(email: String): Outcome<String> = Outcome.Err("该图源暂不支持找回密码")
    override suspend fun tasks(kind: TaskKind): Outcome<TaskList> = Outcome.Ok(TaskList(emptyList(), ""))
    override suspend fun applyTask(kind: TaskKind, userId: String, taskId: String): Outcome<String> = Outcome.Err("该图源暂不支持任务")
    override suspend fun checkInYears(userId: String): Outcome<List<String>> = Outcome.Ok(emptyList())
    override suspend fun checkInEvents(year: String): Outcome<List<CheckInEvent>> = Outcome.Ok(emptyList())
    override suspend fun officialArchive(albumId: String): Outcome<OfficialArchive> = Outcome.Err("该图源暂不支持官方下载")
    override suspend fun novelFavorites(page: Int): Outcome<Paged<NovelCard>> = Outcome.Ok(Paged(emptyList(), 0))
    override suspend fun toggleNovelFavorite(novelId: String): Outcome<String> = Outcome.Err("该图源暂不支持轻小说")
    override suspend fun likeArticle(articleId: String): Outcome<String> = Outcome.Err("该图源暂不支持文章")

    protected fun simpleLines(host: String, probe: () -> Long?): Outcome<LineState> {
        val latency = probe()
        return Outcome.Ok(
            LineState(
                apiManual = null,
                apiCurrent = host,
                apiHosts = listOf(LineHost(host, latency, available = latency != null)),
                shunt = null,
                shunts = emptyList(),
                imageCurrent = null,
            ),
        )
    }

    protected fun timedProbe(block: () -> Unit): Long? {
        val started = platformCurrentTimeMillis()
        return try {
            block()
            (platformCurrentTimeMillis() - started).coerceAtLeast(0L)
        } catch (_: Exception) {
            null
        }
    }
}
