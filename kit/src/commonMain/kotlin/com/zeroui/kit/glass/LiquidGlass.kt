package com.zeroui.kit.glass

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.LocalGlassMode
import com.zeroui.kit.theme.isMaterial

/** True when the platform runtime shader support is available. */
fun isLiquidGlassSupported(): Boolean = top.yukonga.miuix.kmp.material.isRuntimeShaderSupported()

/** Liquid Glass strength multiplier. */
val LocalLiquidIntensity = compositionLocalOf { 1f }

/** True when Liquid Glass is selected, supported and the Miuix style is active. */
@Composable
fun isLiquidEnabled(): Boolean =
    LocalGlassMode.current == GlassMode.Liquid && !isMaterial()

/**
 * Returns a refraction source; null when Liquid Glass is unavailable.
 * With [always] false the source also requires Liquid Glass to be selected in the theme.
 */
@Composable
fun rememberLiquidBackdrop(always: Boolean = false): LiquidBackdrop? {
    if (!platformLiveBackdropSupported) return null
    val usable = if (always) isLiquidGlassSupported() else isLiquidEnabled()
    if (!usable) return null
    val layer = rememberLayerBackdrop()
    return remember(layer) { LiquidBackdrop(layer) }
}

/**
 * Liquid Glass source backed by a static layer recorded once from the page background.
 * Used on platforms where live layer sampling flickers (iOS); the caller records the
 * static background layer, avoiding per-frame re-recording while keeping real glass effects.
 */
@Composable
fun rememberStaticLiquidBackdrop(): LiquidBackdrop? {
    if (!isLiquidEnabled()) return null
    val layer = rememberLayerBackdrop()
    return remember(layer) { LiquidBackdrop(layer) }
}

/** Records this layer into [backdrop]; returns the receiver when it is null. */
fun Modifier.liquidSource(backdrop: LiquidBackdrop?): Modifier =
    if (backdrop == null) this else layerBackdrop(backdrop.layer)

/**
 * Draws a refracting glass surface over [backdrop]; returns the receiver when it is null.
 *
 * @param shape Corner-based shape used by the lens effect.
 * @param tint Color drawn on the glass surface.
 * @param blurRadius Blur of the sampled content.
 * @param refractionHeight Width of the refracting edge.
 * @param refractionAmount Displacement of the refracting edge.
 * @param intensity Multiplier of blur and refraction.
 */
fun Modifier.liquidGlass(
    backdrop: LiquidBackdrop?,
    shape: () -> Shape,
    tint: Color = Color.Unspecified,
    blurRadius: Dp = 8.dp,
    refractionHeight: Dp = 16.dp,
    refractionAmount: Dp = 24.dp,
    intensity: Float = 1f,
): Modifier = liquidGlassOver(
    backdrop = backdrop?.layer,
    shape = shape,
    tint = tint,
    blurRadius = blurRadius,
    refractionHeight = refractionHeight,
    refractionAmount = refractionAmount,
    intensity = intensity,
)

/** Visual variants of the stable glass fallback. */
enum class GlassFallbackStyle { Liquid, Frosted, Hyper }

/** Stable glass surface used when live layer sampling is unavailable (avoids iOS flicker). */
fun Modifier.glassFallback(
    shape: Shape,
    tint: Color,
    elevated: Boolean = true,
    style: GlassFallbackStyle = GlassFallbackStyle.Liquid,
    intensity: Float = 1f,
): Modifier {
    val strength = intensity.coerceIn(0.25f, 2f)
    val elevation = when (style) {
        GlassFallbackStyle.Liquid -> 12.dp
        GlassFallbackStyle.Hyper -> 8.dp
        GlassFallbackStyle.Frosted -> 4.dp
    } * (0.55f + 0.45f * strength).coerceIn(0.5f, 1.5f)
    val base = if (elevated) shadow(elevation, shape, clip = false) else this
    val sheen = when (style) {
        GlassFallbackStyle.Liquid -> listOf(
            Color.White.copy(alpha = 0.28f),
            Color.White.copy(alpha = 0.02f),
            Color(0xFF8FD4FF).copy(alpha = 0.12f),
        )
        GlassFallbackStyle.Hyper -> listOf(
            Color.White.copy(alpha = 0.20f),
            Color.White.copy(alpha = 0.0f),
            Color.White.copy(alpha = 0.05f),
        )
        GlassFallbackStyle.Frosted -> listOf(
            Color.White.copy(alpha = 0.12f),
            Color.White.copy(alpha = 0.0f),
            Color.White.copy(alpha = 0.03f),
        )
    }
    val rim = when (style) {
        GlassFallbackStyle.Liquid -> listOf(
            Color.White.copy(alpha = 0.78f),
            Color.White.copy(alpha = 0.10f),
            Color(0xFF8FD4FF).copy(alpha = 0.42f),
        )
        GlassFallbackStyle.Hyper -> listOf(
            Color.White.copy(alpha = 0.58f),
            Color.White.copy(alpha = 0.08f),
            Color.White.copy(alpha = 0.28f),
        )
        GlassFallbackStyle.Frosted -> listOf(
            Color.White.copy(alpha = 0.38f),
            Color.White.copy(alpha = 0.05f),
            Color.White.copy(alpha = 0.18f),
        )
    }
    val borderWidth = when (style) {
        GlassFallbackStyle.Liquid -> 1.dp
        GlassFallbackStyle.Hyper -> 0.8.dp
        GlassFallbackStyle.Frosted -> 0.6.dp
    }
    val sheenScale = (0.45f + 0.55f * strength).coerceIn(0.35f, 1.45f)
    val rimScale = (0.45f + 0.55f * strength).coerceIn(0.35f, 1.45f)
    val tintAlpha = (tint.alpha * (0.82f + 0.18f * strength)).coerceIn(0f, 1f)
    return base
        .clip(shape)
        .background(tint.copy(alpha = tintAlpha))
        .background(Brush.verticalGradient(sheen.map { it.copy(alpha = (it.alpha * sheenScale).coerceIn(0f, 1f)) }))
        .border(width = borderWidth * (0.7f + 0.3f * strength).coerceIn(0.5f, 1.5f), brush = Brush.linearGradient(rim.map { it.copy(alpha = (it.alpha * rimScale).coerceIn(0f, 1f)) }), shape = shape)
}

/** Applies the stable fallback for [mode]; returns the receiver unchanged when glass is off or Material is active. */
@Composable
fun Modifier.glassFallbackForMode(
    shape: Shape,
    base: Color,
    mode: GlassMode,
    elevated: Boolean = true,
): Modifier {
    if (isMaterial()) return this
    val style = when (mode) {
        GlassMode.Off -> return this
        GlassMode.Frosted -> GlassFallbackStyle.Frosted
        GlassMode.Liquid -> GlassFallbackStyle.Liquid
        GlassMode.Hyper -> GlassFallbackStyle.Hyper
    }
    val alpha = when (style) {
        GlassFallbackStyle.Liquid -> 0.56f
        GlassFallbackStyle.Frosted -> 0.84f
        GlassFallbackStyle.Hyper -> 0.70f
    }
    val intensity = LocalLiquidIntensity.current
    return this.glassFallback(shape, base.copy(alpha = alpha), elevated = elevated, style = style, intensity = intensity)
}

/** [liquidGlass] over any backdrop, with the highlight and shadow exposed. */
internal fun Modifier.liquidGlassOver(
    backdrop: Backdrop?,
    shape: () -> Shape,
    tint: Color = Color.Unspecified,
    blurRadius: Dp = 8.dp,
    refractionHeight: Dp = 16.dp,
    refractionAmount: Dp = 24.dp,
    intensity: Float = 1f,
    highlight: Highlight? = Highlight.Default,
    shadow: Shadow? = Shadow.Default,
): Modifier {
    if (backdrop == null) {
        val fallback = if (tint.isSpecified) tint else Color.White.copy(alpha = 0.55f)
        return this.glassFallback(shape(), fallback, style = GlassFallbackStyle.Liquid, intensity = intensity)
    }
    return drawBackdrop(
        backdrop = backdrop,
        shape = shape,
        effects = {
            vibrancy()
            blur(blurRadius.toPx() * intensity)
            lens(refractionHeight.toPx() * intensity, refractionAmount.toPx() * intensity)
        },
        highlight = highlight?.let { { it } },
        shadow = shadow?.let { { it } },
        onDrawSurface = if (tint.isSpecified) {
            { drawRect(tint) }
        } else {
            null
        },
    )
}
