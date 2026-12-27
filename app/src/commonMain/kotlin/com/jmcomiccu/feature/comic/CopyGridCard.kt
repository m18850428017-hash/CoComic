package com.jmcomiccu.feature.comic

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jmcomiccu.comic.ComicCard
import com.jmcomiccu.feature.explore.RemoteImage
import com.zeroui.kit.components.Text
import com.zeroui.kit.theme.ZeroTheme
import kotlin.math.roundToInt

/** 3-column grid comic card: cover, title and author (plus update date / popularity when present). */
@Composable
fun CopyComicGridCard(
    card: ComicCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showMeta: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth().clickable(onClick = onClick)) {
        RemoteImage(
            url = card.coverUrl,
            modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(10.dp)),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = card.title,
            style = ZeroTheme.typography.label,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (card.author.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = card.author,
                style = ZeroTheme.typography.caption,
                color = ZeroTheme.colors.contentMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showMeta && (card.updatedAt != null || card.popularity != null)) {
            Spacer(Modifier.height(3.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                card.updatedAt?.takeIf { it.isNotBlank() }?.let { date ->
                    Text(
                        text = date,
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.contentMuted,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                }
                card.popularity?.let { popular ->
                    Text(
                        text = formatPopularity(popular),
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.accent,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun formatPopularity(value: Int): String = when {
    value >= 10_000 -> "${(value / 1_000.0).roundToInt() / 10.0}w"
    else -> value.toString()
}
