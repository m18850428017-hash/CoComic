package com.jmcomiccu.feature.comic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jmcomiccu.R
import com.jmcomiccu.core.vector
import com.jmcomiccu.comic.SourceId
import com.jmcomiccu.feature.account.LoginDialog
import com.jmcomiccu.feature.account.appAccount
import com.jmcomiccu.feature.account.appContainer
import com.zeroui.kit.compat.stringResource
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok

/** Localized display name of a source. */
@Composable
fun sourceDisplayName(sourceId: SourceId): String = stringResource(
    when (sourceId) {
        SourceId.Jm -> R.string.source_jm
        SourceId.Pica -> R.string.source_pica
        SourceId.Baozimh -> R.string.source_baozimh
        SourceId.Wnacg -> R.string.source_wnacg
        SourceId.Hipmh -> R.string.source_hipmh
        SourceId.Rouman -> R.string.source_rouman
        SourceId.Kmoe -> R.string.source_kmoe
        SourceId.Kmh -> R.string.source_kmh
        SourceId.Mangacc -> R.string.source_mangacc
        SourceId.Mmero -> R.string.source_mmero
        SourceId.Gmh -> R.string.source_gmh
        SourceId.Manga18 -> R.string.source_manga18
        SourceId.Aedex -> R.string.source_aedex
        SourceId.Local -> R.string.source_local
        SourceId.Copy -> R.string.source_copy
    },
)

/** Small pill showing the selected source; tapping opens the quick source switcher. */
@Composable
fun SourceSwitcher(modifier: Modifier = Modifier) {
    val container = appContainer()
    val current by container.currentSource.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(ZeroTheme.colors.card)
            .clickable { open = true }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = sourceDisplayName(current) + " ▾",
            color = ZeroTheme.colors.content,
            fontSize = 14.sp,
            maxLines = 1,
        )
    }
    if (open) {
        ManagedBottomSheet(onDismiss = { open = false }, title = stringResource(R.string.source_switch_title)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
            ) {
                ListSection(title = stringResource(R.string.source_switch_title)) {
                    SourceId.network.forEach { id ->
                        ListRow(
                            title = sourceDisplayName(id),
                            endActions = {
                                if (id == current) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Ok.vector(),
                                        contentDescription = null,
                                        tint = ZeroTheme.colors.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                            onClick = { close { container.switchSource(id) } },
                        )
                    }
                }
            }
        }
    }
}

/** Centered prompt shown when the selected source requires an account before browsing. */
@Composable
fun SourceLoginRequired(sourceId: SourceId, modifier: Modifier = Modifier) {
    var showLogin by remember { mutableStateOf(false) }
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = sourceDisplayName(sourceId),
            color = ZeroTheme.colors.content,
            fontSize = 20.sp,
            maxLines = 1,
        )
        Text(
            text = stringResource(R.string.pica_login_required),
            color = ZeroTheme.colors.contentMuted,
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 10.dp, bottom = 18.dp),
        )
        TextButton(
            text = stringResource(R.string.source_login),
            onClick = { showLogin = true },
        )
    }
    if (showLogin) {
        LoginDialog(onDismiss = { showLogin = false }, sourceId = sourceId)
    }
}

/** True when the source needs a signed-in account before it can fetch content. */
@Composable
fun sourceNeedsLogin(sourceId: SourceId): Boolean {
    val container = appContainer()
    if (!container.capabilities(sourceId).loginRequired) return false
    return appAccount(sourceId) == null
}
