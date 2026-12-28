package com.jmcomiccu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.zeroui.kit.compat.ProvidePlatformConfiguration
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.comic.buildImageLoader
import com.jmcomiccu.comic.installImageLoader
import com.jmcomiccu.core.AppGraph
import com.jmcomiccu.data.HomeBackground
import com.jmcomiccu.data.agreementAccepted
import com.jmcomiccu.data.LocaleHelper
import com.jmcomiccu.data.toThemeSettings
import com.jmcomiccu.feature.main.LaunchRequests
import com.jmcomiccu.feature.settings.AppController
import com.jmcomiccu.feature.settings.LocalAppController
import com.jmcomiccu.feature.settings.LocalAppearanceExtras
import com.jmcomiccu.feature.settings.LocalMonetEnabled
import com.jmcomiccu.platform.appContext
import com.jmcomiccu.platform.coilPlatformContext
import com.zeroui.kit.AppLanguage
import com.zeroui.kit.LanguageState
import com.zeroui.kit.StringRegistry
import com.zeroui.kit.components.HighRefreshRateEffect
import com.zeroui.kit.components.LocalRefreshRatePreference
import com.zeroui.kit.glass.OverlayHost
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Initializes global services before the first composition. */
fun initializeApp() {
    StringRegistry.registerAppStrings { id, language, args -> AppStrings.resolve(id, language, args) }
    appContext.installStringLookup { id, args -> AppStrings.resolve(id, LanguageState.current, args) ?: "" }
    val container = AppGraph.init(appContext)
    LocaleHelper.apply(container.settings.settings.value.language)
    installImageLoader(buildImageLoader(container, appContext.cacheDir))
    registerPlatformDrawables()
    com.jmcomiccu.data.DetailedLog.log("APP", "init version=${BuildConfig.VERSION_NAME} device=${com.jmcomiccu.platform.AppEnvironment.deviceModel} os=${com.jmcomiccu.platform.AppEnvironment.osVersion}")
    com.jmcomiccu.data.DetailedLog.log("APP", "homeBackground='${container.settings.settings.value.homeBackground}' glass=${container.settings.settings.value.glassMode}")
    if (container.settings.settings.value.crashLog) {
        com.jmcomiccu.data.CrashLogger.install(appContext, true)
    }
}

/** Root composition shared by the iOS host controller. */
@Composable
fun AppContent() {
    val container = AppGraph.container
    val settingsState = container.settings.settings.collectAsStateWithLifecycle()
    val settings = settingsState.value
    val backgroundSeed = remember { mutableIntStateOf(0) }
    LaunchedEffect(settings.homeBackground) {
        backgroundSeed.intValue = withContext(Dispatchers.Default) {
            HomeBackground.cachedSeed(appContext, settings.homeBackground)
        }
    }
    LaunchedEffect(settings.language) {
        LocaleHelper.apply(settings.language)
    }
    HighRefreshRateEffect(settings.extras.refreshRate)
    val controller = remember(container) {
        AppController(
            settingsState = settingsState,
            backgroundSeedState = backgroundSeed,
            update = container.settings::update,
            reset = container.settings::resetAppearance,
        )
    }
    ProvidePlatformConfiguration {
    ZeroTheme(settings.toThemeSettings(backgroundSeed.intValue)) {
        CompositionLocalProvider(
            LocalAppController provides controller,
            LocalAppearanceExtras provides settings.extras,
            LocalMonetEnabled provides settings.monet,
            LocalRefreshRatePreference provides settings.extras.refreshRate,
        ) {
            OverlayHost {
                AppRoot(
                    agreementAccepted = settings.agreementAccepted,
                    setupPending = settings.setupPending,
                    pageTransition = settings.extras.pageTransition,
                )
            }
        }
    }
    }
}
