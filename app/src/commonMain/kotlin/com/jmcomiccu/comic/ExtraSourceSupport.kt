package com.jmcomiccu.comic

import com.jmcomiccu.platform.KeyValuePrefs
import com.jmcomiccu.platform.RuntimeProxyScope
import com.jmcomiccu.platform.TimeUnit
import com.jmcomiccu.platform.platformSync
import io.kazusa.jmcomic.core.image.ImagePlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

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

    fun get(url: String, headers: Map<String, String> = emptyMap()): SimpleResponse {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        return execute(builder)
    }

    fun postForm(url: String, form: String, headers: Map<String, String> = emptyMap()): SimpleResponse {
        val builder = Request.Builder()
            .url(url)
            .post(form.toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType()))
        headers.forEach { (k, v) -> builder.header(k, v) }
        return execute(builder)
    }

    fun postJson(url: String, json: String, headers: Map<String, String> = emptyMap()): SimpleResponse {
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

internal fun extraIdentityPlan(url: String): ImagePlan {
    val filename = url.substringAfterLast('/').substringBefore('?')
    val extension = filename.substringAfterLast('.', "").takeIf { it.isNotBlank() }
    return ImagePlan(
        sourceUrl = url,
        albumId = 0,
        scrambleId = 0,
        filename = filename.ifBlank { "page.jpg" },
        extension = extension,
        displayFilename = filename.ifBlank { "page" },
        isGif = extension.equals("gif", ignoreCase = true),
        segmentCount = 1,
        cacheKey = url.hashCode().toString(),
    )
}

internal fun extraCall(block: () -> Unit) {
    // marker helper kept for readability; repositories use their own withContext wrapper
}
