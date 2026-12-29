package com.jmcomiccu.comic

import coil3.Bitmap
import coil3.ImageLoader
import coil3.PlatformContext
import com.jmcomiccu.platform.coilPlatformContext
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.Options
import coil3.size.Dimension
import coil3.size.Size
import coil3.size.pxOrElse
import com.jmcomiccu.core.AppGraph
import com.jmcomiccu.data.DetailedLog
import com.jmcomiccu.data.ImageQuality
import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.IOException
import com.jmcomiccu.platform.decodeOriginalCoilBitmap
import com.jmcomiccu.platform.decodeScrambledCoilBitmap
import io.kazusa.jmcomic.core.download.ImageHttpHeaders
import io.kazusa.jmcomic.core.image.ImagePlan
import io.kazusa.jmcomic.core.protocol.JmxProtocolConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.buffer
import okio.use

/** Request headers of album covers. */
val CoverHeaderMap: Map<String, String> = mapOf(
    "User-Agent" to CopyMangaUserAgent,
    "Accept" to "image/avif,image/webp,image/apng,image/*,*/*;q=0.8",
    "Referer" to "$CopyMangaWebOrigin/",
)

private val CoverHeaders: NetworkHeaders = CoverHeaderMap.toNetworkHeaders()

/** True when [url] points at an image host of the JMComic source. */
internal fun isJmImageUrl(url: String): Boolean {
    val host = url.toHttpUrlOrNull()?.host ?: return false
    return runCatching { AppGraph.container.jmCore.imageHostRegistry.knows(host) }.getOrDefault(false)
}

/** True when [url] points at an image host seen in PicACG API responses. */
internal fun isPicaImageUrl(url: String): Boolean {
    val host = url.toHttpUrlOrNull()?.host ?: return false
    return runCatching { AppGraph.container.picaClient.isKnownImageHost(host) }.getOrDefault(false)
}

/** Image request of an album cover; [placeholderUrl] names a cached cover shown while it loads. */
fun coverRequest(context: AppContext, url: String, placeholderUrl: String? = null): ImageRequest {
    val jm = isJmImageUrl(url)
    val pica = !jm && isPicaImageUrl(url)
    val extraSource = if (!jm && !pica) ExtraImageHosts.sourceFor(url) else null
    val headers = when {
        jm -> {
            val host = url.toHttpUrlOrNull()?.host
            ImageHttpHeaders.default(refererHost = host).toNetworkHeaders()
        }
        pica -> mapOf("User-Agent" to PicaWebUserAgent).toNetworkHeaders()
        extraSource != null -> ExtraImageHosts.headersFor(extraSource).toNetworkHeaders()
        else -> CoverHeaders
    }
    val prefix = when {
        jm -> "jm:"
        pica -> "pica:"
        extraSource != null -> "${extraSource.key}:"
        else -> ""
    }
    return ImageRequest.Builder(coilPlatformContext)
        .data(url)
        .httpHeaders(headers)
        .memoryCacheKey("cover:$prefix$url")
        .placeholderMemoryCacheKey("cover:$prefix${placeholderUrl ?: url}")
        .diskCacheKey("$prefix$url")
        .crossfade(true)
        .build()
}

/**
 * Image request of a reader page.
 *
 * Scrambled pages are restored by [ScrambledDecoderFactory].
 */
fun readerPageRequest(
    context: AppContext,
    page: ReaderPage,
    viewportWidthPx: Int,
    retryKey: Int,
    placeholderWidthPx: Int? = null,
    quality: ImageQuality = ImageQuality.High,
): ImageRequest {
    // High quality keeps the original source resolution so text and line art stay sharp on retina screens.
    val original = quality == ImageQuality.High
    val width = if (original) 0 else scaledWidth(viewportWidthPx, quality)
    val placeholder = placeholderWidthPx?.let { scaledWidth(it, quality) }
    val builder = ImageRequest.Builder(coilPlatformContext)
        .data(page.url)
        .httpHeaders(page.headers.toNetworkHeaders())
        .crossfade(false)
        .memoryCacheKey(readerMemoryKey(page, if (original) -1 else width, retryKey))
        .placeholderMemoryCacheKey(placeholder?.let { readerMemoryKey(page, it, retryKey) })
        .diskCacheKey("${page.sourceId.key}:${page.plan.cacheKey}:v2")
        .size(
            if (original) Size(Dimension.Undefined, Dimension.Undefined)
            else Size(width, Dimension.Undefined)
        )
    if (page.plan.requiresRestore) {
        builder.decoderFactory(ScrambledDecoderFactory(page.plan))
    } else {
        builder.decoderFactory(FullSizeDecoderFactory(page.url))
    }
    return builder.build()
}

private fun scaledWidth(widthPx: Int, quality: ImageQuality): Int =
    if (quality == ImageQuality.High) widthPx else (widthPx * quality.scale).toInt().coerceAtLeast(1)

private fun Map<String, String>.toNetworkHeaders(): NetworkHeaders =
    NetworkHeaders.Builder().apply { forEach { (key, value) -> set(key, value) } }.build()

/** Decodes the image and restores its row segments with Skia on iOS. */
private class ScrambledDecoder(
    private val source: ImageSource,
    private val options: Options,
    private val plan: ImagePlan,
) : Decoder {
    override suspend fun decode(): DecodeResult = withContext(Dispatchers.Default) {
        val bytes = source.source().use { it.readByteArray() }
        val requested = options.size.width.pxOrElse { 0 }
        val bitmap = decodeScrambledCoilBitmap(bytes, plan.segmentCount, requested)
            ?: error("scrambled image decode failed")
        DecodeResult(image = bitmap.asImage(), isSampled = false)
    }
}

private class ScrambledDecoderFactory(private val plan: ImagePlan) : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? =
        if (plan.requiresRestore) ScrambledDecoder(result.source, options, plan) else null

    override fun equals(other: Any?): Boolean = other is ScrambledDecoderFactory && other.plan == plan

    override fun hashCode(): Int = plan.hashCode()
}

/** Decodes reader pages at original resolution, bypassing Coil's target-size sampling. */
private class FullSizeDecoder(
    private val source: ImageSource,
    private val url: String,
) : Decoder {
    override suspend fun decode(): DecodeResult = withContext(Dispatchers.Default) {
        val bytes = source.source().use { it.readByteArray() }
        val bitmap = decodeOriginalCoilBitmap(bytes)
            ?: error("original image decode failed")
        com.jmcomiccu.data.DetailedLog.log("READER", "decode ${bitmap.width}x${bitmap.height} bytes=${bytes.size} url=$url")
        DecodeResult(image = bitmap.asImage(), isSampled = false)
    }
}

private class FullSizeDecoderFactory(private val url: String) : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder =
        FullSizeDecoder(result.source, url)

    override fun equals(other: Any?): Boolean = other is FullSizeDecoderFactory && other.url == url
    override fun hashCode(): Int = url.hashCode()
}

/** Reads local file:// reader pages and covers. */
class LocalFileFetcher(private val path: String) : Fetcher {
    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.Default) {
        runCatching {
            val file = path.toPath()
            val bytes = FileSystem.SYSTEM.source(file).buffer().use { it.readByteArray() }
            SourceFetchResult(
                source = ImageSource(
                    source = Buffer().apply { write(bytes) },
                    fileSystem = FileSystem.SYSTEM,
                ),
                mimeType = null,
                dataSource = DataSource.DISK,
            )
        }.getOrNull()
    }

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val value = data.toString()
            if (!value.startsWith("file://")) return null
            return LocalFileFetcher(value.removePrefix("file://"))
        }
    }
}

/** Fetches http(s) images through the shared core client with image-host routing/failover. */
class NetworkImageFetcher(
    private val clientProvider: (String) -> OkHttpClient,
    private val url: String,
    private val headers: NetworkHeaders,
) : Fetcher {
    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.Default) {
        val builder = Request.Builder().url(url).get()
        headers.asMap().forEach { (name, values) ->
            values.forEachIndexed { index, value ->
                if (index == 0) builder.header(name, value) else builder.addHeader(name, value)
            }
        }
        val response = clientProvider(url).newCall(builder.build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            val bytes = it.body.bytes()
            SourceFetchResult(
                source = ImageSource(
                    source = Buffer().apply { write(bytes) },
                    fileSystem = okio.FileSystem.SYSTEM,
                ),
                mimeType = it.body.contentType()?.toString(),
                dataSource = DataSource.NETWORK,
            )
        }
    }

    class Factory(private val clientProvider: (String) -> OkHttpClient) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val scheme = data.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return null
            return NetworkImageFetcher(clientProvider, data.toString(), options.httpHeaders)
        }
    }
}

private fun readerMemoryKey(page: ReaderPage, widthPx: Int, retryKey: Int): String =
    "${page.sourceId.key}:${page.plan.cacheKey}:reader:${page.plan.segmentCount}:$widthPx:$retryKey"
