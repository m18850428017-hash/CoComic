package com.zeroui.kit.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberLiquidLayerBackdrop
import com.zeroui.kit.theme.CardMaterial
import com.zeroui.kit.theme.LocalBlurEnabled
import com.zeroui.kit.theme.isMaterial
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import kotlin.math.max
import kotlin.math.roundToInt
import com.kyant.backdrop.backdrops.LayerBackdrop as LiquidLayerBackdrop

/**
 * Image drawn behind a page.
 *
 * @property dim Opacity of the veil over the image in percent.
 * @property cards Material of default cards on the image.
 */
@Immutable
class PageBackground(val bitmap: ImageBitmap, val dim: Int, val cards: CardMaterial)

/** Background of the current page; null draws none. */
val LocalPageBackground = staticCompositionLocalOf<PageBackground?> { null }

/**
 * Sampling layers for cards on a page background; both null means translucent cards.
 *
 * @property hyper True when cards over [blur] use the HyperOS 4 glass.
 */
class CardGlass(
    val blur: BlurBackdrop? = null,
    val liquid: LiquidBackdrop? = null,
    val hyper: Boolean = false,
    val backdrop: Backdrop? = null,
)

/** Card material of the current page; null draws opaque cards. */
val LocalCardGlass = staticCompositionLocalOf<CardGlass?> { null }

/** Draws [bg] with crop scaling and a [veil] overlay. */
fun DrawScope.drawPageBackground(bg: PageBackground, veil: Color) {
    val image = bg.bitmap
    if (image.width <= 0 || image.height <= 0 || size.width <= 0f || size.height <= 0f) return
    val scale = max(size.width / image.width, size.height / image.height)
    val w = (image.width * scale).roundToInt()
    val h = (image.height * scale).roundToInt()
    clipRect {
        drawImage(
            image = image,
            dstOffset = IntOffset(((size.width - w) / 2f).roundToInt(), ((size.height - h) / 2f).roundToInt()),
            dstSize = IntSize(w, h),
            filterQuality = FilterQuality.Low,
        )
        if (bg.dim > 0) drawRect(veil.copy(alpha = bg.dim / 100f))
    }
}

/** A sampling layer recorded once when the page background changes, instead of on every draw. */
@Stable
private class StaticLayerBackdrop(val layer: GraphicsLayer) : Backdrop {
    var coordinates: LayoutCoordinates? by mutableStateOf(null)

    override val isCoordinatesDependent: Boolean = true

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) {
        val source = this@StaticLayerBackdrop.coordinates ?: return
        val target = coordinates ?: return
        withTransform({
            val offset = try {
                source.localPositionOf(target)
            } catch (_: Exception) {
                target.positionInWindow() - source.positionInWindow()
            }
            translate(-offset.x, -offset.y)
        }) {
            drawLayer(layer)
        }
    }
}

private class BackgroundRecord {
    var size: IntSize? = null
    var bg: PageBackground? = null
    var base: Color? = null
}

/** Provides the card sampling layer for [content]. */
@Composable
internal fun PageGlassHost(bg: PageBackground, base: Color, content: @Composable () -> Unit) {
    val usable = shaderUsable() && !isMaterial()
    val blurEnabled = LocalBlurEnabled.current
    val hyper = isHyperGlass()
    when {
        usable && bg.cards == CardMaterial.Liquid && isLiquidEnabled() -> {
            val layer = rememberGraphicsLayer()
            val backdrop = remember(layer) { StaticLayerBackdrop(layer) }
            val record = remember { BackgroundRecord() }
            Box(Modifier.fillMaxSize()) {
                key(bg, base) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .onGloballyPositioned { backdrop.coordinates = it }
                            .drawBehind {
                                val target = IntSize(size.width.roundToInt(), size.height.roundToInt())
                                if (record.size != target || record.bg !== bg || record.base != base) {
                                    layer.record(target) {
                                        drawRect(base)
                                        drawPageBackground(bg, base)
                                    }
                                    record.size = target
                                    record.bg = bg
                                    record.base = base
                                }
                                drawLayer(layer)
                            },
                    )
                }
                CompositionLocalProvider(LocalCardGlass provides CardGlass(backdrop = backdrop), content = content)
            }
        }
        usable && (bg.cards == CardMaterial.Blur && blurEnabled || bg.cards == CardMaterial.Hyper && hyper) -> {
            val layer = rememberLayerBackdrop(onDrawUnderlay = {
                drawRect(base)
                drawPageBackground(bg, base)
            })
            val backdrop = remember(layer) { BlurBackdrop(layer) }
            Box(Modifier.fillMaxSize()) {
                key(bg, base) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .drawBehind {
                                drawRect(base)
                                drawPageBackground(bg, base)
                            }
                            .layerBackdrop(layer)
                    )
                }
                CompositionLocalProvider(
                    LocalCardGlass provides CardGlass(blur = backdrop, hyper = bg.cards == CardMaterial.Hyper),
                    content = content,
                )
            }
        }
        else -> CompositionLocalProvider(LocalCardGlass provides CardGlass(), content = content)
    }
}
