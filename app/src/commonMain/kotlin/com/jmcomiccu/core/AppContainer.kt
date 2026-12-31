package com.jmcomiccu.core

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.jmcomiccu.BuildConfig
import com.jmcomiccu.comic.AccountSource
import com.jmcomiccu.comic.BaozimhRepository
import com.jmcomiccu.comic.AedexRepository
import com.jmcomiccu.comic.KmhRepository
import com.jmcomiccu.comic.KmoeRepository
import com.jmcomiccu.comic.MangaccRepository
import com.jmcomiccu.comic.Manga18Repository
import com.jmcomiccu.comic.MmeroRepository
import com.jmcomiccu.comic.HipmhRepository
import com.jmcomiccu.comic.RoumanRepository
import com.jmcomiccu.comic.WnacgRepository
import com.jmcomiccu.comic.ComicRepository
import com.jmcomiccu.comic.ComicService
import com.jmcomiccu.comic.ComicSource
import com.jmcomiccu.comic.CopyMangaClient
import com.jmcomiccu.comic.CopyMangaRepository
import com.jmcomiccu.comic.CoverHeaderMap
import com.jmcomiccu.comic.ExploreSource
import com.jmcomiccu.comic.LineSource
import com.jmcomiccu.comic.MemberSource
import com.jmcomiccu.comic.PicaClient
import com.jmcomiccu.comic.PicaRepository
import com.jmcomiccu.comic.ScraperImageHttp
import com.jmcomiccu.comic.SourceCapabilities
import com.jmcomiccu.comic.SourceEntry
import com.jmcomiccu.comic.SourceId
import com.jmcomiccu.comic.SourceRegistry
import com.jmcomiccu.comic.createComicCore
import com.jmcomiccu.data.AccountRepository
import com.jmcomiccu.data.BlockedWords
import com.jmcomiccu.data.CheckInRepository
import com.jmcomiccu.data.ComicLinkRepository
import com.jmcomiccu.data.CredentialVault
import com.jmcomiccu.data.FileTextStore
import com.jmcomiccu.data.KeystoreCredentialVault
import com.jmcomiccu.data.MemoryCredentialVault
import com.jmcomiccu.data.NovelProgressRepository
import com.jmcomiccu.data.ReadingHistoryRepository
import com.jmcomiccu.data.SettingsRepository
import com.jmcomiccu.data.SharedPreferencesSettingsStorage
import com.jmcomiccu.data.SharedPreferencesTextStore
import com.jmcomiccu.data.TextStore
import com.jmcomiccu.data.backup.BackupManager
import com.jmcomiccu.data.download.DownloadExporter
import com.jmcomiccu.data.download.DownloadRepository
import com.jmcomiccu.data.download.DownloadService
import com.jmcomiccu.data.download.HttpPageFetcher
import com.jmcomiccu.data.download.NetworkMonitor
import com.jmcomiccu.data.feed.FeedRepository
import com.jmcomiccu.data.feed.TasteRepository
import com.jmcomiccu.data.local.LocalComicRepository
import com.jmcomiccu.data.shelf.BookshelfRepository
import com.jmcomiccu.data.shelf.NovelShelfRepository
import com.jmcomiccu.data.stats.ReadingTimeRepository
import com.jmcomiccu.data.together.InviteClipboard
import com.jmcomiccu.data.together.TogetherRepository
import com.jmcomiccu.data.together.UdpPeerNetwork
import com.jmcomiccu.data.together.WebSocketRoomTransport
import com.jmcomiccu.feature.widget.ShelfWidget
import com.jmcomiccu.feature.widget.shelfWidgetSummary
import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.AppEnvironment
import io.kazusa.jmcomic.core.platform.child
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Process-wide dependency graph; initialized once by the iOS entry point. */
object AppGraph {
    lateinit var container: AppContainer
        private set

    fun init(context: AppContext): AppContainer {
        if (!::container.isInitialized) container = AppContainer(context)
        return container
    }
}

/** Application-wide dependencies. */
class AppContainer(context: AppContext) {
    private val appContext = context.applicationContext

    val settings: SettingsRepository by lazy {
        SettingsRepository(SharedPreferencesSettingsStorage(appContext)) {
            AppEnvironment.log("Settings", "Stored settings were unreadable; defaults loaded", it)
        }
    }
    val copyClient: CopyMangaClient by lazy {
        CopyMangaClient(appContext.preferences("copycu_state"))
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val blockedWords: BlockedWords by lazy {
        BlockedWords(SharedPreferencesTextStore(appContext, UserPreferences, "blocked_words"))
    }

    /** PicACG client with its own token preferences and HTTP client. */
    val picaClient: PicaClient by lazy {
        PicaClient(appContext.preferences("pica_state"))
    }

    /** JMComic core with its own preferences, cookies, API cache and image pipeline. */
    val jmCore by lazy {
        createComicCore(appContext, { settings.settings.value.contentLanguage })
    }

    private val copyService: ComicService by lazy {
        CopyMangaRepository(
            client = copyClient,
            blockedWords = { blockedWords.words.value },
        )
    }

    private val jmService: ComicService by lazy {
        ComicRepository(
            core = jmCore,
            shuntStore = SharedPreferencesTextStore(appContext, UserPreferences, "jm_image_shunt"),
            blockedWords = { blockedWords.words.value },
        ).also { repository ->
            repository.reauthenticate = { accountFor(SourceId.Jm).refreshSession() }
        }
    }

    private val picaService: ComicService by lazy {
        picaClient.reauthenticate = { accountFor(SourceId.Pica).refreshSession() }
        PicaRepository(
            client = picaClient,
            blockedWords = { blockedWords.words.value },
        )
    }

    private val baozimhService: ComicService by lazy {
        BaozimhRepository(blockedWords = { blockedWords.words.value })
    }

    private val wnacgService: ComicService by lazy {
        WnacgRepository(blockedWords = { blockedWords.words.value })
    }

    private val hipmhService: ComicService by lazy {
        HipmhRepository(blockedWords = { blockedWords.words.value })
    }

    private val roumanService: ComicService by lazy {
        RoumanRepository(blockedWords = { blockedWords.words.value })
    }

    private val kmoeService: ComicService by lazy {
        KmoeRepository(blockedWords = { blockedWords.words.value })
    }

    private val kmhService: ComicService by lazy {
        KmhRepository(blockedWords = { blockedWords.words.value })
    }

    private val mangaccService: ComicService by lazy {
        MangaccRepository(blockedWords = { blockedWords.words.value })
    }

    private val mmeroService: ComicService by lazy {
        MmeroRepository(blockedWords = { blockedWords.words.value })
    }

    private val gmhService: ComicService by lazy {
        BaozimhRepository(
            blockedWords = { blockedWords.words.value },
            sourceId = SourceId.Gmh,
            baseUrl = "https://m.g-mh.org",
            baseHosts = listOf("https://m.g-mh.org", "https://g-mh.org"),
            apiHosts = listOf("https://v2.apikk.top/api/v2", "https://api-get-v3.mgsearcher.com/api/v2"),
            imageHost = "https://c-nd3-1.6wm.top",
        )
    }

    private val manga18Service: ComicService by lazy {
        Manga18Repository(blockedWords = { blockedWords.words.value })
    }

    private val aedexService: ComicService by lazy {
        AedexRepository(blockedWords = { blockedWords.words.value })
    }

    val registry: SourceRegistry by lazy {
        SourceRegistry(
            listOf(
                SourceEntry(SourceId.Copy, copyService, CopyCapabilities),
                SourceEntry(SourceId.Jm, jmService, JmCapabilities),
                SourceEntry(SourceId.Pica, picaService, PicaCapabilities),
                SourceEntry(SourceId.Baozimh, baozimhService, ScraperCapabilities),
                SourceEntry(SourceId.Wnacg, wnacgService, ScraperCapabilities),
                SourceEntry(SourceId.Hipmh, hipmhService, ScraperCapabilities),
                SourceEntry(SourceId.Rouman, roumanService, ScraperCapabilities),
                SourceEntry(SourceId.Kmoe, kmoeService, ScraperCapabilities),
                SourceEntry(SourceId.Kmh, kmhService, ScraperCapabilities),
                SourceEntry(SourceId.Mangacc, mangaccService, ScraperCapabilities),
                SourceEntry(SourceId.Mmero, mmeroService, ScraperCapabilities),
                SourceEntry(SourceId.Gmh, gmhService, ScraperCapabilities),
                SourceEntry(SourceId.Manga18, manga18Service, ScraperCapabilities),
                SourceEntry(SourceId.Aedex, aedexService, ScraperCapabilities),
            ),
        )
    }

    private val mutableSource = MutableStateFlow(SourceId.parse(settings.settings.value.sourceId.key))

    /** Selected network source; every page that depends on the source observes this flow. */
    val currentSource: StateFlow<SourceId> = mutableSource.asStateFlow()

    init {
        scope.launch {
            settings.settings.map { it.sourceId }.distinctUntilChanged().collect { id ->
                val valid = registry.entry(id)?.id ?: SourceId.Copy
                if (mutableSource.value != valid) mutableSource.value = valid
            }
        }
    }

    /** Changes the active source and remembers it in settings. Local comics are not a network source. */
    fun switchSource(id: SourceId) {
        if (registry.entry(id) == null) return
        mutableSource.value = id
        settings.update { it.copy(sourceId = id) }
    }

    /** Service of [id]; unsupported ids fall back to the CopyManga service. */
    fun serviceFor(id: SourceId): ComicService = registry.service(id) ?: copyService

    fun capabilities(id: SourceId): SourceCapabilities = registry.capabilities(id)

    val comics: ComicSource get() = serviceFor(mutableSource.value)
    val accountSource: AccountSource get() = serviceFor(mutableSource.value)
    val lines: LineSource get() = serviceFor(mutableSource.value)
    val explore: ExploreSource get() = serviceFor(mutableSource.value)
    val member: MemberSource get() = serviceFor(mutableSource.value)
    fun comicsFor(id: SourceId): ComicSource = serviceFor(id)
    fun linesFor(id: SourceId): LineSource = serviceFor(id)

    val taste: TasteRepository by lazy {
        TasteRepository(FileTextStore(appContext.filesDir.child("taste_profile.json")), scope, saveDelayMillis = 800L)
    }
    val feed: FeedRepository by lazy { FeedRepository(copyService, copyService, taste) }
    private val copyAccount: AccountRepository by lazy {
        AccountRepository(
            source = serviceFor(SourceId.Copy),
            store = userStore("account"),
            vault = credentialVault("credentials", "credential_key"),
            refreshedAt = userStore("session_refreshed_at"),
        )
    }

    private val jmAccount: AccountRepository by lazy {
        AccountRepository(
            source = serviceFor(SourceId.Jm),
            store = userStore("account_jm"),
            vault = credentialVault("credentials_jm", "credential_key_jm"),
            refreshedAt = userStore("session_refreshed_at_jm"),
        )
    }

    private val picaAccount: AccountRepository by lazy {
        AccountRepository(
            source = serviceFor(SourceId.Pica),
            store = userStore("account_pica"),
            vault = credentialVault("credentials_pica", "credential_key_pica"),
            refreshedAt = userStore("session_refreshed_at_pica"),
        )
    }

    private val scraperAccounts: Map<SourceId, AccountRepository> by lazy {
        SourceId.scraper.associateWith { id ->
            val name = id.key
            AccountRepository(
                source = serviceFor(id),
                store = userStore("account_$name"),
                vault = credentialVault("credentials_$name", "credential_key_$name"),
                refreshedAt = userStore("session_refreshed_at_$name"),
            )
        }
    }

    /** Account repository of [id]; credentials and sessions are stored separately per source. */
    fun accountFor(id: SourceId): AccountRepository = when (id) {
        SourceId.Jm -> jmAccount
        SourceId.Pica -> picaAccount
        in SourceId.scraper -> scraperAccounts.getValue(id)
        else -> copyAccount
    }

    /** Account repository of the selected source. */
    val account: AccountRepository get() = accountFor(mutableSource.value)

    private fun userStore(name: String): TextStore = SharedPreferencesTextStore(appContext, UserPreferences, name)

    private fun credentialVault(storeName: String, keyName: String): CredentialVault =
        if (BuildConfig.DEMO_DATA) MemoryCredentialVault()
        else KeystoreCredentialVault(userStore(storeName), keyName)

    private val copyCheckIn: CheckInRepository by lazy {
        CheckInRepository(
            source = serviceFor(SourceId.Copy),
            account = copyAccount,
            autoEnabled = settings.settings.map { it.autoCheckIn },
            autoStore = userStore("auto_check_in"),
            scope = scope,
        )
    }

    private val jmCheckIn: CheckInRepository by lazy {
        CheckInRepository(
            source = serviceFor(SourceId.Jm),
            account = jmAccount,
            autoEnabled = settings.settings.map { it.autoCheckIn },
            autoStore = userStore("auto_check_in_jm"),
            scope = scope,
        )
    }

    private val picaCheckIn: CheckInRepository by lazy {
        CheckInRepository(
            source = serviceFor(SourceId.Pica),
            account = picaAccount,
            autoEnabled = settings.settings.map { it.autoCheckIn },
            autoStore = userStore("auto_check_in_pica"),
            scope = scope,
        )
    }

    private val scraperCheckIns: Map<SourceId, CheckInRepository> by lazy {
        SourceId.scraper.associateWith { id ->
            CheckInRepository(
                source = serviceFor(id),
                account = accountFor(id),
                autoEnabled = settings.settings.map { it.autoCheckIn },
                autoStore = userStore("auto_check_in_${id.key}"),
                scope = scope,
            )
        }
    }

    /** Check-in repository of [id]. */
    fun checkInFor(id: SourceId): CheckInRepository = when (id) {
        SourceId.Jm -> jmCheckIn
        SourceId.Pica -> picaCheckIn
        in SourceId.scraper -> scraperCheckIns.getValue(id)
        else -> copyCheckIn
    }

    val checkIn: CheckInRepository get() = checkInFor(mutableSource.value)

    val downloads: DownloadRepository by lazy {
        val root = appContext.filesDir.child("downloads")
        DownloadRepository(
            sourceFor = { id -> if (id == SourceId.Local) null else serviceFor(id) },
            fetcherFor = { id ->
                when (id) {
                    SourceId.Jm -> HttpPageFetcher { jmCore.imageHttpClient }
                    SourceId.Pica -> HttpPageFetcher { picaClient.httpClient }
                    in SourceId.scraper -> HttpPageFetcher { ScraperImageHttp }
                    else -> HttpPageFetcher { copyClient.httpClient }
                }
            },
            root = root,
            index = FileTextStore(root.child("index.json")),
            scope = scope,
            pageConcurrency = { settings.settings.value.download.concurrency },
            coverHeaders = CoverHeaderMap,
            networkAllowed = combine(settings.settings.map { it.download.wifiOnly }, network.unmetered) { wifiOnly, unmetered ->
                !wifiOnly || unmetered
            }.stateIn(scope, SharingStarted.Eagerly, !settings.settings.value.download.wifiOnly || network.unmetered.value),
        ).also { DownloadService.watch(appContext, it, scope) }
    }
    val network: NetworkMonitor by lazy { NetworkMonitor() }
    val exporter: DownloadExporter by lazy { DownloadExporter(appContext, downloads, scope) }
    val novelBookshelf: NovelShelfRepository by lazy {
        NovelShelfRepository(SharedPreferencesTextStore(appContext, UserPreferences, "novel_bookshelf"))
    }
    val localComics: LocalComicRepository by lazy {
        LocalComicRepository(FileTextStore(appContext.filesDir.child("local_comics.json")))
    }
    val bookshelf: BookshelfRepository by lazy {
        BookshelfRepository({ id -> if (id == SourceId.Local) null else serviceFor(id) }, bookshelfStore(appContext), scope).also { repository ->
            scope.launch {
                repository.shelf.map(::shelfWidgetSummary).distinctUntilChanged().collect { ShelfWidget.update(appContext, it) }
            }
        }
    }
    val history: ReadingHistoryRepository by lazy {
        ReadingHistoryRepository(SharedPreferencesTextStore(appContext, UserPreferences, "reading_history"))
    }
    val comicLinks: ComicLinkRepository by lazy {
        ComicLinkRepository(SharedPreferencesTextStore(appContext, UserPreferences, "comic_links"))
    }
    val novelProgress: NovelProgressRepository by lazy {
        NovelProgressRepository(SharedPreferencesTextStore(appContext, UserPreferences, "novel_progress"))
    }
    val readingTime: ReadingTimeRepository by lazy {
        ReadingTimeRepository(FileTextStore(appContext.filesDir.child("reading_time.json")), scope)
    }
    val together: TogetherRepository by lazy {
        TogetherRepository(
            transport = WebSocketRoomTransport(),
            savedStore = SharedPreferencesTextStore(appContext, UserPreferences, "together_room"),
            nameStore = SharedPreferencesTextStore(appContext, UserPreferences, "together_name"),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)),
            peerNetwork = UdpPeerNetwork(),
            routeStore = SharedPreferencesTextStore(appContext, UserPreferences, "together_route"),
        )
    }
    val invites: InviteClipboard by lazy {
        InviteClipboard(appContext, SharedPreferencesTextStore(appContext, UserPreferences, "together_clip"))
    }
    val backup: BackupManager by lazy {
        BackupManager(settings, bookshelf, history, taste, appVersion = BuildConfig.VERSION_NAME, readingTime = readingTime)
    }
}

private const val UserPreferences = "user_data"

private val CopyCapabilities = SourceCapabilities(
    favoriteFolders = false,
    comments = false,
    checkIn = false,
    notifications = false,
    tracking = false,
    officialArchive = false,
    copyFilters = true,
    articles = false,
    creators = false,
)

private val JmCapabilities = SourceCapabilities(
    favoriteFolders = true,
    comments = true,
    checkIn = true,
    notifications = true,
    tracking = true,
    officialArchive = true,
    copyFilters = false,
    articles = true,
    creators = true,
)

private val PicaCapabilities = SourceCapabilities(
    favoriteFolders = false,
    comments = true,
    checkIn = false,
    notifications = false,
    tracking = false,
    officialArchive = false,
    copyFilters = false,
    novels = false,
    articles = false,
    creators = false,
    loginRequired = true,
    cloudHistory = false,
)

private val ScraperCapabilities = SourceCapabilities(
    login = false,
    favorites = false,
    favoriteFolders = false,
    comments = false,
    checkIn = false,
    notifications = false,
    tracking = false,
    officialArchive = false,
    copyFilters = false,
    novels = false,
    articles = false,
    creators = false,
    loginRequired = false,
    cloudHistory = false,
)

/** Store of the bookshelf, also read by the home screen widget. */
internal fun bookshelfStore(context: AppContext): TextStore = SharedPreferencesTextStore(context, UserPreferences, "bookshelf")

/** Returns the [VM] of the current store owner, creating it from the [AppContainer]. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: AppContainer.() -> VM,
): VM {
    val container = AppGraph.container
    return viewModel<VM>(
        key = key,
        factory = viewModelFactory {
            initializer { container.create() }
        },
    )
}
