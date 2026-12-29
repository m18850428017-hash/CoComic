package com.jmcomiccu.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.Image
import coil3.PlatformContext
import coil3.toBitmap
import io.kazusa.jmcomic.core.image.ImagePipeline
import java.io.ByteArrayOutputStream
import java.io.File
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor

actual fun decodeImageBitmap(bytes: ByteArray, maxSide: Int): ImageBitmap? = runCatching {
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
    val scaled = if (maxSide > 0 && maxOf(bitmap.width, bitmap.height) > maxSide) {
        val scale = maxSide.toFloat() / maxOf(bitmap.width, bitmap.height)
        val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(bitmap, w, h, true).also { if (it !== bitmap) bitmap.recycle() }
    } else bitmap
    scaled.asImageBitmap()
}.getOrNull()

actual fun encodeImageBitmap(image: ImageBitmap, png: Boolean, quality: Int): ByteArray? = runCatching {
    val bitmap = image.asAndroidBitmap()
    val out = ByteArrayOutputStream()
    val ok = if (png) bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    else bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), out)
    if (ok) out.toByteArray() else null
}.getOrNull()

actual fun blurImageBitmap(image: ImageBitmap, level: Int): ImageBitmap? = runCatching {
    val source = image.asAndroidBitmap()
    val width = source.width
    val height = source.height
    if (width <= 0 || height <= 0) return@runCatching null
    val sigma = when (level) {
        1 -> width / 40f
        2 -> width / 18f
        else -> width / 10f
    }.coerceAtLeast(1f)
    val radius = (sigma * 0.55f).toInt().coerceIn(1, 30)
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val temp = IntArray(width * height)
    repeat(2) {
        boxBlurHorizontal(pixels, temp, width, height, radius)
        boxBlurVertical(temp, pixels, width, height, radius)
    }
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    output.setPixels(pixels, 0, width, 0, 0, width, height)
    output.asImageBitmap()
}.getOrNull()

private fun boxBlurHorizontal(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
    val div = radius * 2 + 1
    for (y in 0 until height) {
        val row = y * width
        var r = 0; var g = 0; var b = 0
        for (i in -radius..radius) {
            val p = src[row + i.coerceIn(0, width - 1)]
            r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
        }
        for (x in 0 until width) {
            dst[row + x] = (0xFF shl 24) or ((r / div) shl 16) or ((g / div) shl 8) or (b / div)
            val out = src[row + (x - radius).coerceIn(0, width - 1)]
            val inn = src[row + (x + radius + 1).coerceIn(0, width - 1)]
            r += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
            g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
            b += (inn and 0xFF) - (out and 0xFF)
        }
    }
}

private fun boxBlurVertical(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
    val div = radius * 2 + 1
    for (x in 0 until width) {
        var r = 0; var g = 0; var b = 0
        for (i in -radius..radius) {
            val p = src[i.coerceIn(0, height - 1) * width + x]
            r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
        }
        for (y in 0 until height) {
            dst[y * width + x] = (0xFF shl 24) or ((r / div) shl 16) or ((g / div) shl 8) or (b / div)
            val out = src[(y - radius).coerceIn(0, height - 1) * width + x]
            val inn = src[(y + radius + 1).coerceIn(0, height - 1) * width + x]
            r += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
            g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
            b += (inn and 0xFF) - (out and 0xFF)
        }
    }
}

actual fun decodeOriginalCoilBitmap(bytes: ByteArray): coil3.Bitmap? = runCatching {
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()

actual fun decodeScrambledCoilBitmap(bytes: ByteArray, segmentCount: Int, targetWidth: Int): coil3.Bitmap? = runCatching {
    val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
    val width = source.width
    val height = source.height
    if (width <= 0 || height <= 0) return@runCatching null
    val restored = restoreRows(source, segmentCount)
    if (targetWidth in 1 until width) {
        val scale = targetWidth.toFloat() / width
        val targetHeight = (height * scale).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(restored, targetWidth, targetHeight, true)
    } else restored
}.getOrNull()

actual fun restoreScrambledJpeg(bytes: ByteArray, segmentCount: Int, quality: Int): ByteArray? = runCatching {
    val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
    val restored = restoreRows(source, segmentCount)
    val out = ByteArrayOutputStream()
    if (restored.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), out)) out.toByteArray() else null
}.getOrNull()

private fun restoreRows(source: Bitmap, segmentCount: Int): Bitmap {
    val width = source.width
    val height = source.height
    if (height <= 0 || segmentCount <= 1) return source
    val moves = ImagePipeline().restoreMoves(height, segmentCount)
    if (moves.isEmpty()) return source
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    for (move in moves) {
        val src = Rect(0, move.sourceY, width, move.sourceY + move.height)
        val dst = Rect(0, move.targetY, width, move.targetY + move.height)
        canvas.drawBitmap(source, src, dst, paint)
    }
    if (output !== source) source.recycle()
    return output
}

actual fun encodeCoilBitmapToJpeg(bitmap: coil3.Bitmap, quality: Int): ByteArray? = runCatching {
    val out = ByteArrayOutputStream()
    if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), out)) out.toByteArray() else null
}.getOrNull()

actual val coilPlatformContext: PlatformContext get() = AndroidHost.appContext

actual fun coilImageEdgeColor(image: Image): Int? = runCatching {
    val bitmap = image.toBitmap()
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return@runCatching null
    com.jmcomiccu.feature.reader.edgeColor(width, height) { x, y -> bitmap.getPixel(x, y) }
}.getOrNull()


actual fun extractPdfJpegs(bytes: ByteArray, maxWidth: Int): List<ByteArray>? = runCatching {
    val tmp = File.createTempFile("cocom ic-pdf", ".pdf")
    try {
        tmp.writeBytes(bytes)
        ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val result = ArrayList<ByteArray>(renderer.pageCount)
                for (index in 0 until renderer.pageCount) {
                    renderer.openPage(index).use { page ->
                        val scale = if (maxWidth > 0 && page.width > maxWidth) maxWidth.toFloat() / page.width else 1f
                        val width = (page.width * scale).toInt().coerceAtLeast(1)
                        val height = (page.height * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val out = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                        bitmap.recycle()
                        result += out.toByteArray()
                    }
                }
                result
            }
        }
    } finally {
        tmp.delete()
    }
}.getOrNull()
