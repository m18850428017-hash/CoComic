package com.jmcomiccu.comic

import com.jmcomiccu.platform.KeyValuePrefs
import com.jmcomiccu.data.DetailedLog
import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformSync
import com.jmcomiccu.platform.RuntimeProxyScope
import com.jmcomiccu.platform.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import kotlin.random.Random

internal const val CopyMangaVersion = "2026.12.25"
internal const val CopyMangaUserAgent = "COPY/3.0.6"
internal const val CopyMangaWebOrigin = "https://www.copy5000.com"
private const val RemoteDomainsUrl = "https://raw.githubusercontent.com/m18850428017-hash/CoComic/main/domains.json"

internal val CopyMangaImageHeaders = mapOf(
    "User-Agent" to CopyMangaUserAgent,
    "Referer" to "$CopyMangaWebOrigin/",
    "Origin" to CopyMangaWebOrigin,
)

internal class CopyMangaException(
    val code: Int,
    message: String,
) : Exception(message) {
    val riskControlled: Boolean
        get() {
            if (code != 210) return false
            val text = message.orEmpty()
            return text.contains("破解") || text.contains("最新APP") ||
                text.contains("風控") || text.contains("风控") ||
                text.contains("访问限制") || text.contains("訪問限制") ||
                text.contains("请求限制") || text.contains("請求限制") ||
                text.contains("操作限制") || text.contains("限制访问") || text.contains("限制訪問")
        }
}

internal fun CopyMangaException.cleanMessage(): String {
    val raw = message.orEmpty().trim()
    val stripped = raw.removePrefix("Error:").trim().trim('"')
    return stripped.ifBlank { raw }
}

internal object CopyMangaJson {
    val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(text: String): JsonElement = json.parseToJsonElement(text)
}

internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject
internal fun JsonElement?.arr(): JsonArray? = this as? JsonArray

internal fun JsonObject.obj(key: String): JsonObject? = this[key].obj()
internal fun JsonObject.arr(key: String): JsonArray? = this[key].arr()

internal fun JsonElement?.text(): String? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.content
}

internal fun JsonObject.str(vararg keys: String): String? {
    for (key in keys) {
        val value = this[key]?.text()
        if (!value.isNullOrBlank()) return value
    }
    return null
}

internal fun JsonObject.int(vararg keys: String): Int? {
    for (key in keys) {
        val p = this[key] as? JsonPrimitive ?: continue
        if (p is JsonNull) continue
        p.intOrNull?.let { return it }
        p.content.toIntOrNull()?.let { return it }
        p.content.toDoubleOrNull()?.let { return it.toInt() }
    }
    return null
}

internal fun JsonObject.bool(vararg keys: String): Boolean? {
    for (key in keys) {
        val p = this[key] as? JsonPrimitive ?: continue
        if (p is JsonNull) continue
        p.booleanOrNull?.let { return it }
        if (p.content == "1") return true
        if (p.content == "0") return false
    }
    return null
}

internal fun stripHtml(text: String?): String {
    if (text.isNullOrBlank()) return ""
    return text
        .replace(Regex("""(?i)<br\s*/?>|</p>|</div>|</h\d>"""), "\n")
        .replace(Regex("""<[^>]+>"""), "")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&amp;", "&")
        .trim()
}

internal fun percentEncodeValue(value: String): String {
    val bytes = value.encodeToByteArray()
    val out = StringBuilder(bytes.size * 3)
    for (b in bytes) {
        val c = b.toInt() and 0xFF
        if ((c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) || (c in '0'.code..'9'.code) ||
            c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code
        ) out.append(c.toChar())
        else {
            out.append('%')
            out.append("0123456789ABCDEF"[c ushr 4])
            out.append("0123456789ABCDEF"[c and 0x0F])
        }
    }
    return out.toString()
}

internal fun base64Encode(text: String): String {
    val bytes = text.encodeToByteArray()
    val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val out = StringBuilder((bytes.size + 2) / 3 * 4)
    var i = 0
    while (i < bytes.size) {
        val b0 = bytes[i].toInt() and 0xFF
        val has1 = i + 1 < bytes.size
        val has2 = i + 2 < bytes.size
        val b1 = if (has1) bytes[i + 1].toInt() and 0xFF else 0
        val b2 = if (has2) bytes[i + 2].toInt() and 0xFF else 0
        val triple = (b0 shl 16) or (b1 shl 8) or b2
        out.append(table[(triple ushr 18) and 63])
        out.append(table[(triple ushr 12) and 63])
        out.append(if (has1) table[(triple ushr 6) and 63] else '=')
        out.append(if (has2) table[triple and 63] else '=')
        i += 3
    }
    return out.toString()
}

class CopyMangaClient(
    private val prefs: KeyValuePrefs,
) {
    private val lock = Any()
    private val rateMutex = Mutex()
    private var lastRequestAt = 0L
    private var token: String? = prefs.getString(KEY_TOKEN)
    private val deviceId: String = prefs.getString(KEY_DEVICE) ?: generateDeviceId().also { prefs.putString(KEY_DEVICE, it) }
    private var manualHost: String? = prefs.getString(KEY_MANUAL)?.takeIf { it.isNotBlank() }
    private var hosts: List<String> = loadHosts()
    private var currentHost: String = prefs.getString(KEY_CURRENT)?.takeIf { it in hosts } ?: hosts.firstOrNull() ?: BuiltInHosts.first()
    private val badUntil = mutableMapOf<String, Long>()
    private val hostLock = Any()

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .proxyScope(RuntimeProxyScope.ZSite)
        .build()

    private val configClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .proxyScope(RuntimeProxyScope.Direct)
        .build()

    init {
        launchRemoteRefresh()
    }

    val isLoggedIn: Boolean get() = !token.isNullOrBlank()

    private fun loadHosts(): List<String> {
        val saved = prefs.getString(KEY_HOSTS)
            ?.split(',')
            ?.map { normalizeHost(it) }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        return (saved + BuiltInHosts).distinct()
    }

    private fun normalizeHost(raw: String): String = raw.trim()
        .removePrefix("https://").removePrefix("http://").trimEnd('/')
        .substringBefore('/')

    private fun generateDeviceId(): String {
        val chars = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        return buildString { repeat(20) { append(chars[Random.nextInt(chars.length)]) } }
    }

    private fun launchRemoteRefresh() {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            runCatching {
                val request = Request.Builder().url(RemoteDomainsUrl).header("User-Agent", "CoComic").get().build()
                val response = configClient.newCall(request).execute()
                response.use {
                    if (!it.isSuccessful) return@launch
                    val root = CopyMangaJson.parse(it.body.string()).obj() ?: return@launch
                    val remote = root.arr("api")?.mapNotNull { e -> e.text()?.let(::normalizeHost)?.takeIf { h -> h.isNotBlank() } }.orEmpty()
                    if (remote.isEmpty()) return@launch
                    platformSync(hostLock) {
                        hosts = (remote + BuiltInHosts).distinct()
                        prefs.putString(KEY_HOSTS, hosts.joinToString(","))
                    }
                }
            }
        }
    }

    private fun candidates(): List<String> {
        val now = platformCurrentTimeMillis()
        return platformSync(hostLock) {
            val manual = manualHost
            if (manual != null) return@platformSync listOf(manual)
            val active = hosts.filter { (badUntil[it] ?: 0L) <= now }
            val ordered = (listOf(currentHost) + active).filter { it in hosts }.distinct()
            if (ordered.isNotEmpty()) ordered else hosts
        }
    }

    private fun markHostOk(host: String) {
        platformSync(hostLock) {
            currentHost = host
            badUntil.remove(host)
            prefs.putString(KEY_CURRENT, host)
        }
    }

    private fun markHostBad(host: String, cooldownMillis: Long) {
        platformSync(hostLock) {
            badUntil[host] = platformCurrentTimeMillis() + cooldownMillis
        }
    }

    suspend fun api(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        form: Map<String, String>? = null,
        auth: Boolean = true,
        allowRetry: Boolean = true,
    ): JsonElement = withContext(Dispatchers.Default) {
        val candidates = candidates()
        var lastError: CopyMangaException? = null
        for ((index, host) in candidates.withIndex()) {
            try {
                val result = apiOnHost(host, method, path, query, form, auth)
                markHostOk(host)
                return@withContext result
            } catch (error: CopyMangaException) {
                DetailedLog.log("HTTP", "FAIL ${method} ${path} on ${host}: code=${error.code} msg=${error.message}")
                lastError = error
                if (error.riskControlled || error.code >= 500) {
                    markHostBad(host, if (error.riskControlled) 10 * 60_000L else 60_000L)
                    if (!allowRetry || index == candidates.lastIndex) throw error
                } else {
                    throw error
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                lastError = CopyMangaException(-1, "网络请求失败：${error.message ?: "请检查网络或代理"}")
                markHostBad(host, 60_000L)
                if (!allowRetry || index == candidates.lastIndex) throw lastError
            }
        }
        throw lastError ?: CopyMangaException(-1, "没有可用线路")
    }

    private suspend fun apiOnHost(
        host: String,
        method: String,
        path: String,
        query: Map<String, String>,
        form: Map<String, String>?,
        auth: Boolean,
    ): JsonElement {
        val params = LinkedHashMap<String, String>()
        params["platform"] = "1"
        params.putAll(query.filterValues { it.isNotEmpty() })
        val queryString = params.entries.joinToString("&") {
            "${percentEncodeValue(it.key)}=${percentEncodeValue(it.value)}"
        }
        val url = "https://$host$path" + if (queryString.isNotEmpty()) "?$queryString" else ""
        val builder = Request.Builder().url(url)
            .header("User-Agent", CopyMangaUserAgent)
            .header("Version", CopyMangaVersion)
            .header("platform", "1")
            .header("webp", "1")
            .header("device", deviceId)
            .header("Accept", "application/json")
            .header("Origin", CopyMangaWebOrigin)
            .header("Referer", "$CopyMangaWebOrigin/")
        if (auth) {
            token?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", "Token $it") }
        }
        if (form != null) {
            val body = FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
            if (method.equals("GET", ignoreCase = true)) builder.get() else builder.method(method, body)
        } else if (method.equals("GET", ignoreCase = true)) {
            builder.get()
        } else {
            builder.method(method, "".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
        }
        val request = builder.build()
        DetailedLog.log(
            "HTTP",
            "REQ ${method} https://${host}${path}?${queryString} auth=${token?.isNotBlank() == true} form=${form?.keys?.joinToString(",").orEmpty()}",
        )
        val response: Response = rateMutex.withLock {
            val now = platformCurrentTimeMillis()
            val wait = MinRequestIntervalMillis - (now - lastRequestAt)
            if (wait > 0) delay(wait)
            lastRequestAt = platformCurrentTimeMillis()
            httpClient.newCall(request).execute()
        }
        return response.use {
            val bodyText = it.body.string()
            DetailedLog.log("HTTP", "RES ${it.code} ${path} body=${bodyText.take(4000)}")
            if (!it.isSuccessful) {
                throw CopyMangaException(it.code, "HTTP ${it.code}")
            }
            val root = runCatching { CopyMangaJson.parse(bodyText).obj() }.getOrNull()
                ?: throw CopyMangaException(-1, "服务器返回了无法解析的内容")
            val code = root.int("code") ?: -1
            val message = root.str("message").orEmpty()
            if (code != 200) throw CopyMangaException(code, message.ifBlank { "请求失败（$code）" })
            root["results"] ?: JsonNull
        }
    }

    suspend fun login(username: String, password: String): JsonObject {
        val salt = Random.nextInt(1000, 10000).toString()
        val encodedPassword = base64Encode("$password-$salt")
        val result = api(
            method = "POST",
            path = "/api/v3/login",
            form = mapOf(
                "username" to username,
                "password" to encodedPassword,
                "salt" to salt,
                "source" to "freeSite",
                "version" to CopyMangaVersion,
                "platform" to "1",
            ),
            auth = false,
            allowRetry = false,
        )
        val obj = result.obj() ?: throw CopyMangaException(-1, "登录返回数据异常")
        val newToken = obj.str("token") ?: throw CopyMangaException(-1, "登录成功但没有返回令牌")
        platformSync(lock) {
            token = newToken
            prefs.putString(KEY_TOKEN, newToken)
        }
        return obj
    }

    suspend fun downloadBytes(url: String): ByteArray = withContext(Dispatchers.Default) {
        val request = Request.Builder().url(url)
            .header("User-Agent", CopyMangaUserAgent)
            .header("Referer", "$CopyMangaWebOrigin/")
            .get()
            .build()
        httpClient.newCall(request).execute().use {
            if (!it.isSuccessful) throw CopyMangaException(it.code, "HTTP ${it.code}")
            it.body.bytes()
        }
    }

    suspend fun memberInfo(): JsonObject? = runCatching {
        api("GET", "/api/v3/member/info").obj()
    }.getOrNull()

    fun logout() {
        platformSync(lock) {
            token = null
            prefs.putString(KEY_TOKEN, null)
        }
    }

    fun saveFavoriteCache(pathWord: String, comicUuid: String) {
        prefs.putString("uuid:$pathWord", comicUuid)
    }

    fun favoriteCache(pathWord: String): String? = prefs.getString("uuid:$pathWord")?.takeIf { it.isNotBlank() }

    fun hosts(): List<String> = platformSync(hostLock) { hosts.toList() }
    fun currentHost(): String? = platformSync(hostLock) { manualHost ?: currentHost }
    fun manualHost(): String? = platformSync(hostLock) { manualHost }

    fun useApiHost(host: String?): Outcome<Unit> {
        platformSync(hostLock) {
            val normalized = host?.trim()?.takeIf { it.isNotBlank() }?.let(::normalizeHost)
            manualHost = normalized
            prefs.putString(KEY_MANUAL, normalized)
            if (normalized != null) {
                currentHost = normalized
                prefs.putString(KEY_CURRENT, normalized)
            }
        }
        return Outcome.Ok(Unit)
    }

    suspend fun probeHosts(): List<LineProbe> = withContext(Dispatchers.Default) {
        hosts().map { host ->
            val started = platformCurrentTimeMillis()
            val latency = runCatching {
                val url = "https://$host/api/v3/system/network21?platform=1"
                val request = Request.Builder().url(url)
                    .header("User-Agent", CopyMangaUserAgent)
                    .header("Version", CopyMangaVersion)
                    .header("platform", "1")
                    .header("Accept", "application/json")
                    .get()
                    .build()
                val response = configClient.newCall(request).execute()
                response.use {
                    if (it.isSuccessful) platformCurrentTimeMillis() - started else null
                }
            }.getOrNull()
            LineProbe(host, latency)
        }
    }

    fun apiHostsState(): List<LineHost> {
        val now = platformCurrentTimeMillis()
        return platformSync(hostLock) {
            hosts.map { host ->
                LineHost(
                    host = host,
                    available = (badUntil[host] ?: 0L) <= now,
                )
            }
        }
    }

    private companion object {
        const val KEY_TOKEN = "copycu.token"
        const val KEY_DEVICE = "copycu.device"
        const val KEY_HOSTS = "copycu.hosts"
        const val KEY_CURRENT = "copycu.current_host"
        const val KEY_MANUAL = "copycu.manual_host"
        const val MinRequestIntervalMillis = 350L
        val BuiltInHosts = listOf(
            "api.copy5000.com",
            "api.copy4000.com",
            "api.copy2000.online",
            "api.copy3000.com",
            "api.copy202601.com",
            "api.mangacopy.com",
            "api.copy-manga.com",
            "api.copymanga.fun",
        )
    }
}
