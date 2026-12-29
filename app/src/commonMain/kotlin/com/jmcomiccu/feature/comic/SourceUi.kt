package com.jmcomiccu.feature.comic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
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
import com.jmcomiccu.feature.account.appContainer
import com.zeroui.kit.compat.stringResource
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.ManagedBottomSheet
import com.zeroui.kit.components.Text
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok

/** Localized display name of a source. */
@Composable
fun sourceDisplayName(sourceId: SourceId): String = stringResource(
    when (sourceId) {
        SourceId.Jm -> R.string.source_jm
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
