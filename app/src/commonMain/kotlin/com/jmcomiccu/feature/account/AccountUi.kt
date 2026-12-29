package com.jmcomiccu.feature.account

import androidx.compose.runtime.Composable
import com.zeroui.kit.compat.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.comic.SourceId
import com.jmcomiccu.comic.UserAccount
import com.jmcomiccu.core.AppContainer

/** Application container of the current context. */
@Composable
internal fun appContainer(): AppContainer = com.jmcomiccu.core.AppGraph.container

/** Selected network source, observed so pages recompose when it changes. */
@Composable
fun appSourceId(): SourceId = appContainer().currentSource.collectAsStateWithLifecycle().value

/** Signed-in account of [sourceId] (the selected source when null); null when signed out. */
@Composable
fun appAccount(sourceId: SourceId? = null): UserAccount? {
    val container = appContainer()
    val id = sourceId ?: appSourceId()
    return container.accountFor(id).account.collectAsStateWithLifecycle().value
}
