package com.jmcomiccu.comic

import com.jmcomiccu.data.DetailedLog
import com.jmcomiccu.platform.KeyValuePrefs
import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.RuntimeProxyScope
import com.jmcomiccu.platform.TimeUnit
import com.jmcomiccu.platform.platformSync
import io.kazusa.jmcomic.core.crypto.JmxHash
import kotlinx.coroutines.delay
import io.kazusa.jmcomic.core.image.ImagePlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

internal fun isExtraImageUrl(url: String): Boolean = ExtraImageHosts.sourceFor(url) != null

internal const val ExtraBrowserUa =
    "Mozilla/5.0 (Linux; Android 13; SM-S9080) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

/** Image hosts of the scraper sources mapped to their source, used for cache and header routing. */
internal object ExtraImageHosts {
    private val lock = Any()
    private val hosts = mutableMapOf<String, SourceId>()
    private val referers = mutableMapOf<SourceId, String>()

    fun remember(sourceId: SourceId, url: String?) {
        val host = url?.toHttpUrlOrNull()?.host?.lowercase()?.ifBlank { null } ?: return
        platformSync(lock) { hosts[host] = sourceId }
    }

    fun rememberReferer(sourceId: SourceId, referer: String) {
        platformSync(lock) { referers[sourceId] = referer.trimEnd('/') + "/" }
    }

    fun sourceFor(url: String): SourceId? {
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return null
        return platformSync(lock) { hosts[host] }
    }

    fun headersFor(sourceId: SourceId): Map<String, String> = when (sourceId) {
        SourceId.Wnacg -> mapOf(
            "User-Agent" to ExtraBrowserUa,
            "Referer" to refererOf(sourceId, "https://www.wnacg.com/"),
        )
        SourceId.Baozimh -> mapOf(
            "User-Agent" to ExtraBrowserUa,
            "Referer" to refererOf(sourceId, "https://baozimh.org/"),
        )
        SourceId.Hipmh -> mapOf(
            "User-Agent" to ExtraBrowserUa,
            "Referer" to refererOf(sourceId, "https://m.hipmh.com/"),
        )
        SourceId.Rouman -> mapOf(
            "User-Agent" to ExtraBrowserUa,
            "Referer" to refererOf(sourceId, "https://rouman5.com/"),
        )
        SourceId.Kmoe -> mapOf("User-Agent" to ExtraBrowserUa, "Referer" to refererOf(sourceId, "https://koz.moe/"))
        SourceId.Kmh -> mapOf("User-Agent" to ExtraBrowserUa, "Referer" to refererOf(sourceId, "https://kmh001.com/"))
        SourceId.Mangacc -> mapOf("User-Agent" to ExtraBrowserUa, "Referer" to refererOf(sourceId, "https://manga.cc.cd/"))
        SourceId.Mmero -> mapOf("User-Agent" to ExtraBrowserUa, "Referer" to refererOf(sourceId, "https://mmjuice.xyz/"))
        SourceId.Gmh -> mapOf("User-Agent" to ExtraBrowserUa, "Referer" to refererOf(sourceId, "https://m.g-mh.org/"))
        SourceId.Manga18 -> mapOf("User-Agent" to ExtraBrowserUa, "Referer" to refererOf(sourceId, "https://manga18.club/"))
        SourceId.Aedex -> mapOf("User-Agent" to ExtraBrowserUa, "Referer" to refererOf(sourceId, "https://aedexnox.com/"))
        else -> emptyMap()
    }

    private fun refererOf(sourceId: SourceId, fallback: String): String =
        platformSync(lock) { referers[sourceId] } ?: fallback
}

internal data class SimpleResponse(
    val status: Int,
    val body: String,
    val url: String,
    val setCookies: List<String>,
) {
    val ok: Boolean get() = status in 200..299
}

/** Small synchronous HTTP helper for HTML/API scraper sources; call from a background dispatcher. */
internal class SimpleHttpClient(
    private val userAgent: String = ExtraBrowserUa,
    private val cookiePrefs: KeyValuePrefs? = null,
    private val cookieKey: String = "cookies",
) {
    private val cookieLock = Any()
    private val cookies: MutableMap<String, String> = linkedMapOf<String, String>().apply {
        cookiePrefs?.getString(cookieKey)
            ?.split('\n')
            ?.mapNotNull { line ->
                val i = line.indexOf('\t')
                if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
            }
            ?.forEach { (k, v) -> put(k, v) }
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .proxyScope(RuntimeProxyScope.ZSite)
        .build()

    fun hasCookies(): Boolean = platformSync(cookieLock) { cookies.isNotEmpty() }

    fun clearCookies() {
        platformSync(cookieLock) {
            cookies.clear()
            cookiePrefs?.putString(cookieKey, null)
        }
    }

    private fun cookieHeader(): String? = platformSync(cookieLock) {
        cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }.ifBlank { null }
    }

    private fun saveCookies(headers: List<String>) {
        if (headers.isEmpty()) return
        val changed = mutableListOf<Pair<String, String>>()
        val removed = mutableListOf<String>()
        headers.forEach { raw ->
            val first = raw.substringBefore(';').trim()
            val name = first.substringBefore('=').trim()
            val value = first.substringAfter('=', "").trim()
            if (name.isNotEmpty()) {
                if (value.isEmpty() || raw.contains("Max-Age=0", ignoreCase = true)) removed.add(name)
                else changed.add(name to value)
            }
        }
        platformSync(cookieLock) {
            removed.forEach { cookies.remove(it) }
            changed.forEach { (k, v) -> cookies[k] = v }
            cookiePrefs?.putString(
                cookieKey,
                cookies.entries.joinToString("\n") { "${it.key}\t${it.value}" }.ifBlank { null },
            )
        }
    }

    private fun execute(builder: Request.Builder): SimpleResponse {
        val cookie = cookieHeader()
        builder.header("User-Agent", userAgent)
        if (cookie != null) builder.header("Cookie", cookie)
        val request = builder.build()
        return try {
            client.newCall(request).execute().use { response: Response ->
                val text = response.body.string()
                val setCookies = response.headers("Set-Cookie")
                saveCookies(setCookies)
                SimpleResponse(response.code, text, request.url.toString(), setCookies)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw Exception("网络请求失败：${error.message ?: "请检查网络或代理"}")
        }
    }

    fun get(url: String, headers: Map<String, String> = emptyMap(), tag: String = "scraper"): SimpleResponse {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        val started = platformCurrentTimeMillis()
        DetailedLog.log("HTTP", "REQ [$tag] GET $url")
        return try {
            val response = execute(builder)
            val elapsed = platformCurrentTimeMillis() - started
            DetailedLog.log(
                "HTTP",
                "RES [$tag] ${response.status} ${elapsed}ms $url body=${response.body.replace('\n', ' ').take(320)}",
            )
            response
        } catch (error: Exception) {
            val elapsed = platformCurrentTimeMillis() - started
            DetailedLog.log("HTTP", "ERR [$tag] ${elapsed}ms $url ${error.message.orEmpty().take(160)}")
            throw error
        }
    }

    fun postForm(url: String, form: String, headers: Map<String, String> = emptyMap(), tag: String = "scraper"): SimpleResponse {
        val builder = Request.Builder()
            .url(url)
            .post(form.toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType()))
        headers.forEach { (k, v) -> builder.header(k, v) }
        return execute(builder)
    }

    fun postJson(url: String, json: String, headers: Map<String, String> = emptyMap(), tag: String = "scraper"): SimpleResponse {
        val builder = Request.Builder()
            .url(url)
            .post(json.toRequestBody("application/json; charset=UTF-8".toMediaType()))
        headers.forEach { (k, v) -> builder.header(k, v) }
        return execute(builder)
    }
}

// ---- Lightweight HTML helpers (regex based, sufficient for the server-rendered pages) ----

internal fun htmlDecode(value: String): String = value
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#34;", "\"")
    .replace("&#39;", "'")
    .replace("&apos;", "'")
    .replace("&nbsp;", " ")
    .replace("&#124;", "|")

internal fun htmlText(html: String?): String {
    if (html.isNullOrBlank()) return ""
    val noBlocks = html.replace(Regex("(?is)<script\\b[^>]*>.*?</script>|<style\\b[^>]*>.*?</style>"), " ")
    return htmlDecode(noBlocks.replace(Regex("<[^>]+>"), " "))
        .replace(Regex("\\s+"), " ")
        .trim()
}

internal fun htmlAttr(tag: String, name: String): String? {
    val pattern = Regex("""(?i)\b${Regex.escape(name)}\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
    val match = pattern.find(tag) ?: return null
    val raw = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() || match.value.endsWith("\"\"") || match.value.endsWith("''") }
        ?: match.groupValues[1].ifEmpty { match.groupValues[2].ifEmpty { match.groupValues[3] } }
    return htmlDecode(raw).trim()
}

internal fun htmlTags(html: String, tag: String): List<String> =
    Regex("""(?is)<$tag\b[^>]*>""").findAll(html).map { it.value }.toList()

internal fun htmlElements(html: String, tag: String): List<Pair<String, String>> {
    val pattern = Regex("""(?is)<$tag\b[^>]*>(.*?)</$tag>""")
    return pattern.findAll(html).map { match ->
        val whole = match.value
        val openEnd = whole.indexOf('>') + 1
        val open = whole.substring(0, openEnd)
        open to match.groupValues[1]
    }.toList()
}

internal fun decodeSlashEscapes(value: String): String = value.replace("\\/", "/")

internal fun cleanAbsoluteUrl(raw: String?): String? {
    val value = raw?.trim()?.ifBlank { null } ?: return null
    return when {
        value.startsWith("//") -> "https:$value"
        value.startsWith("http://") || value.startsWith("https://") -> value
        else -> null
    }
}

internal fun extraIdentityPlan(url: String, segmentCount: Int = 1): ImagePlan {
    val filename = url.substringAfterLast('/').substringBefore('?')
    val extension = filename.substringAfterLast('.', "").takeIf { it.isNotBlank() }
    val gif = extension.equals("gif", ignoreCase = true)
    return ImagePlan(
        sourceUrl = url,
        albumId = 0,
        scrambleId = 0,
        filename = filename.ifBlank { "page.jpg" },
        extension = extension,
        displayFilename = filename.ifBlank { "page" },
        isGif = gif,
        segmentCount = if (gif) 0 else segmentCount.coerceAtLeast(1),
        cacheKey = JmxHash.md5Hex(url),
    )
}

/** Shared HTTP client for the four scraper sources (connection/TLS reuse). */
internal val ScraperHttp: SimpleHttpClient by lazy { SimpleHttpClient(userAgent = ExtraBrowserUa) }

/**
 * GET with retries and optional alternate URLs. The primary URL is tried first, then
 * fallbacks are cycled on connection resets/timeouts/retryable status codes.
 */
internal suspend fun SimpleHttpClient.getResilient(
    primaryUrl: String,
    fallbackUrls: List<String> = emptyList(),
    headers: Map<String, String> = emptyMap(),
    tag: String = "scraper",
    attempts: Int = 4,
): SimpleResponse {
    val candidates = (listOf(primaryUrl) + fallbackUrls).distinct().filter { it.isNotBlank() }
    if (candidates.isEmpty()) throw Exception("请求地址为空")
    var lastError: Exception? = null
    var lastResponse: SimpleResponse? = null
    for (attempt in 0 until attempts.coerceAtLeast(1)) {
        val url = candidates[attempt % candidates.size]
        try {
            val response = withContext(Dispatchers.Default) { get(url, headers, tag) }
            lastResponse = response
            if (response.ok || (response.status in 400..499 && response.status != 429)) return response
            lastError = Exception("请求失败（${response.status}）")
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            lastError = error
        }
        if (attempt < attempts - 1) {
            val wait = 180L * (attempt + 1)
            DetailedLog.log("HTTP", "RETRY [$tag] attempt=${attempt + 2} wait=${wait}ms ${lastError?.message.orEmpty().take(120)}")
            delay(wait)
        }
    }
    lastResponse?.let { return it }
    throw lastError ?: Exception("请求失败")
}

/** Small TTL LRU cache used by the scraper sources for home/detail responses. */
internal class TimedLruCache<K : Any, V : Any>(
    private val maxEntries: Int,
    private val ttlMillis: Long,
    private val clock: () -> Long = { platformCurrentTimeMillis() },
) {
    private val lock = Any()
    private val entries = LinkedHashMap<K, Pair<Long, V>>()

    fun get(key: K): V? = platformSync(lock) {
        val entry = entries[key]
        if (entry != null && clock() - entry.first <= ttlMillis) entry.second else {
            if (entry != null) entries.remove(key)
            null
        }
    }

    fun put(key: K, value: V) {
        platformSync(lock) {
            entries.remove(key)
            entries[key] = clock() to value
            while (entries.size > maxEntries) {
                val oldest = entries.keys.firstOrNull() ?: break
                entries.remove(oldest)
            }
        }
    }
}

/**
 * Image client for the scraper sources with retry and Hipmh CDN host failover.
 * Hipmh images are served by both hip-cf-1 and hip-tx-1 with interchangeable paths.
 */
internal val ScraperImageHttp: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .proxyScope(RuntimeProxyScope.ZSite)
        .addInterceptor(object : Interceptor {
            override fun intercept(chain: Interceptor.Chain): Response {
                val request = chain.request()
                val original = request.url.toString()
                val candidates = imageCandidateUrls(original)
                var lastError: Exception? = null
                for ((index, candidate) in candidates.withIndex()) {
                    try {
                        val next = if (candidate == original) request else request.newBuilder().url(candidate).build()
                        val response = chain.proceed(next)
                        if (response.isSuccessful) {
                            if (candidate.contains("c2.2thewash.com")) {
                                val raw = response.use { it.body?.bytes() ?: ByteArray(0) }
                                val decoded = runCatching { decodeBase64Bytes(raw.decodeToString().trim()) }.getOrNull()
                                if (decoded != null && decoded.isNotEmpty()) {
                                    return Response.Builder()
                                        .request(next)
                                        .protocol(response.protocol)
                                        .code(response.code)
                                        .message(response.message)
                                        .headers(
                                            response.headers.newBuilder()
                                                .removeAll("Content-Encoding")
                                                .removeAll("Content-Length")
                                                .removeAll("Content-Type")
                                                .add("Content-Type", "image/jpeg")
                                                .build(),
                                        )
                                        .body(decoded.toResponseBody("image/jpeg".toMediaType()))
                                        .build()
                                }
                                return Response.Builder()
                                    .request(next)
                                    .protocol(response.protocol)
                                    .code(502)
                                    .message("Mmero image decode failed")
                                    .body(ByteArray(0).toResponseBody("application/octet-stream".toMediaType()))
                                    .build()
                            }
                            return response
                        }
                        if (index == candidates.lastIndex) return response
                        response.close()
                        lastError = Exception("图片请求失败（${response.code}）")
                    } catch (error: Exception) {
                        lastError = error
                    }
                    if (index < candidates.lastIndex) {
                        DetailedLog.log("HTTP", "RETRY [image] attempt=${index + 2} ${lastError?.message.orEmpty().take(100)}")
                    }
                }
                throw lastError ?: Exception("图片请求失败")
            }
        })
        .build()
}

private fun imageCandidateUrls(url: String): List<String> {
    val httpsPrefix = "https://"
    if (!url.startsWith(httpsPrefix)) return listOf(url, url, url)
    val rest = url.removePrefix(httpsPrefix)
    val host = rest.substringBefore('/')
    val path = rest.substringAfter('/', "")
    val alternate = when (host) {
        "hip-cf-1.s3imgs.top" -> "hip-tx-1.s3imgs.top"
        "hip-tx-1.s3imgs.top" -> "hip-cf-1.s3imgs.top"
        else -> null
    }
    if (alternate != null && path.isNotEmpty()) {
        val second = "https://$alternate/$path"
        // Prefer quick retries on the selected host before falling back to the slow alternate.
        return listOf(url, url, url, second, second)
    }
    return listOf(url, url, url)
}

internal fun extraCall(block: () -> Unit) {
    // marker helper kept for readability; repositories use their own withContext wrapper
}
