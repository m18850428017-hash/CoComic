package com.jmcomiccu.feature.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.core.vector
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.SourceId
import com.jmcomiccu.feature.account.LoginDialog
import com.jmcomiccu.feature.account.appContainer
import com.jmcomiccu.feature.comic.sourceDisplayName
import com.zeroui.kit.compat.stringResource
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.ZeroPage
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok

private data class ConnectionState(
    val testing: Boolean = false,
    val ok: Boolean? = null,
    val detail: String? = null,
)

/** Source management: default source, connection test and line settings per source. */
@Composable
fun SourceSettingsScreen(onBack: () -> Unit, onLines: () -> Unit) {
    val container = appContainer()
    val current by container.currentSource.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var states by remember { mutableStateOf<Map<SourceId, ConnectionState>>(emptyMap()) }
    val testingText = stringResource(R.string.source_testing)
    val okText = stringResource(R.string.source_connection_ok)

    ZeroPage(title = stringResource(R.string.source_settings), onBack = onBack) {
        SourceId.network.forEach { id ->
            item(key = "source:${id.key}") {
                val state = states[id] ?: ConnectionState()
                ListSection(title = sourceDisplayName(id)) {
                    ListRow(
                        title = stringResource(R.string.source_default),
                        summary = null,
                        endActions = {
                            if (id == current) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Ok.vector(),
                                    contentDescription = null,
                                    tint = ZeroTheme.colors.accent,
                                )
                            }
                        },
                        onClick = { container.switchSource(id) },
                    )
                    ListRow(
                        title = stringResource(R.string.source_connection_test),
                        summary = when {
                            state.testing -> testingText
                            state.ok == true -> state.detail?.let { "$okText · $it" } ?: okText
                            state.ok == false -> stringResource(
                                R.string.source_connection_failed,
                                state.detail.orEmpty().ifBlank { "—" },
                            )
                            else -> null
                        },
                        onClick = {
                            if (!state.testing) {
                                states = states + (id to ConnectionState(testing = true))
                                scope.launch {
                                    val next = when (val outcome = container.serviceFor(id).lines()) {
                                        is Outcome.Ok -> ConnectionState(ok = true, detail = outcome.value.apiCurrent)
                                        is Outcome.Err -> ConnectionState(ok = false, detail = outcome.message)
                                    }
                                    states = states + (id to next)
                                }
                            }
                        },
                    )
                    ListRow(
                        title = stringResource(R.string.source_lines),
                        summary = stringResource(R.string.lines_summary),
                        onClick = {
                            container.switchSource(id)
                            onLines()
                        },
                    )
                }
            }
        }
        item(key = "note") {
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Account management: sign-in status and separate sign-out for every source. */
@Composable
fun AccountSettingsScreen(onBack: () -> Unit) {
    val container = appContainer()
    var loginFor by remember { mutableStateOf<SourceId?>(null) }
    ZeroPage(title = stringResource(R.string.account_settings), onBack = onBack) {
        SourceId.network.forEach { id ->
            item(key = "account:${id.key}") {
                val account by container.accountFor(id).account.collectAsStateWithLifecycle()
                ListSection(title = sourceDisplayName(id)) {
                    ListRow(
                        title = account?.let { stringResource(R.string.source_signed_in, it.username) }
                            ?: stringResource(R.string.source_signed_out),
                        summary = account?.let { listOfNotNull(it.level?.let { level -> "Lv.$level" }, it.levelName).joinToString(" · ") },
                        endActions = {
                            if (account == null) {
                                TextButton(
                                    text = stringResource(R.string.source_login),
                                    onClick = { loginFor = id },
                                )
                            } else {
                                TextButton(
                                    text = stringResource(R.string.source_logout),
                                    onClick = { container.accountFor(id).logout() },
                                )
                            }
                        },
                    )
                }
            }
        }
        item(key = "note") {
            androidx.compose.foundation.layout.Box(Modifier.height(8.dp))
        }
    }
    loginFor?.let { id ->
        LoginDialog(onDismiss = { loginFor = null }, sourceId = id)
    }
}
