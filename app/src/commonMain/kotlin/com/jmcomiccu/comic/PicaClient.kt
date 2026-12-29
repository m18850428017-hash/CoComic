package com.jmcomiccu.comic

import com.jmcomiccu.data.DetailedLog
import com.jmcomiccu.platform.KeyValuePrefs
import com.jmcomiccu.platform.RuntimeProxyScope
import com.jmcomiccu.platform.TimeUnit
import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.jmcomiccu.platform.platformSync
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.encodeUtf8
import kotlin.random.Random

internal class PicaException(
    val status: Int,
    message: String,
    val errorCode: String? = null,
) : Exception(message)

/** HTTP client for PicACG: signs every request and keeps the session token in its own preferences. */
class PicaClient(private val prefs: KeyValuePrefs) {
    private val lock = Any()

    @Volatile
    private var tokenValue: String? = prefs.getString(KeyToken)?.takeIf { it.isNotBlank() }

    private val imageHosts = mutableSetOf<String>()

    /** Signs in again with saved credentials after a 401; returns true when the request may be retried. */
    var reauthenticate: (suspend () -> Boolean)? = null

    val token: String? get() = tokenValue

    val isLoggedIn: Boolean get() = !tokenValue.isNullOrBlank()

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .proxyScope(RuntimeProxyScope.ZSite)
        .build()

    companion object {
        private const val ApiBase = "https://picaapi.picacomic.com"
        private const val ApiKey = "C69BAF41DA5ABD1FFEDC6D2FEA56B"
        private const val SignatureSecret = "~d}\$Q7\$eIni=V)9\\RK/P.RM4;9[7|@/CA}b~OW!3?EV`:<>M7pddUBL5n|0/*Cn"
        private const val AppVersion = "2.2.1.3.3.4"
        private const val AppBuildVersion = "45"
        private const val ApiVersion = "v1.4.1"
        private const val KeyToken = "token"
        private const val KeyImageHosts = "image_hosts"

        internal fun jsonBody(vararg pairs: Pair<String, String?>): String =
            JsonObject(pairs.mapNotNull { (k, v) -> v?.let { k to JsonPrimitive(it) } }.toMap()).toString()
    }

    init {
        prefs.getString(KeyImageHosts)
            ?.split(',')
            ?.mapNotNull { it.trim().lowercase().ifBlank { null } }
            ?.let { imageHosts.addAll(it) }
    }

    fun updateToken(value: String?) {
        val clean = value?.trim()?.ifBlank { null }
        tokenValue = clean
        prefs.putString(KeyToken, clean)
    }

    fun logout() = updateToken(null)

    fun rememberImageHost(host: String?) {
        val clean = host?.trim()?.lowercase()?.ifBlank { null } ?: return
        platformSync(lock) {
            if (imageHosts.add(clean)) {
                prefs.putString(KeyImageHosts, imageHosts.joinToString(","))
            }
        }
    }

    fun isKnownImageHost(host: String): Boolean =
        platformSync(lock) { host.trim().lowercase() in imageHosts }

    private fun nonce(): String {
        val alphabet = "0123456789abcdef"
        return buildString(32) { repeat(32) { append(alphabet[Random.nextInt(alphabet.length)]) } }
    }

    /** HMAC-SHA256 signature of path+time+nonce+method+apiKey, lowercased, keyed by the fixed PicACG secret. */
    private fun signature(pathWithQuery: String, time: String, nonce: String, method: String): String {
        val message = (pathWithQuery + time + nonce + method + ApiKey).lowercase()
        return SignatureSecret.encodeUtf8().hmacSha256(message.encodeUtf8()).hex()
    }

    private fun headers(method: String, pathWithQuery: String, token: String?): Map<String, String> {
        val time = (platformCurrentTimeMillis() / 1000L).toString()
        val nonce = nonce()
        return mapOf(
            "api-key" to ApiKey,
            "accept" to "application/vnd.picacomic.com.v1+json",
            "app-channel" to "3",
            "authorization" to token.orEmpty(),
            "time" to time,
            "nonce" to nonce,
            "app-version" to AppVersion,
            "app-uuid" to "defaultUuid",
            "image-quality" to "original",
            "app-platform" to "android",
            "app-build-version" to AppBuildVersion,
            "Content-Type" to "application/json; charset=UTF-8",
            "user-agent" to "okhttp/3.8.1",
            "version" to ApiVersion,
            "Host" to "picaapi.picacomic.com",
            "signature" to signature(pathWithQuery, time, nonce, method.uppercase()),
        )
    }

    suspend fun get(pathWithQuery: String, retryOnAuth: Boolean = true): JsonObject =
        request("GET", pathWithQuery, null, retryOnAuth)

    suspend fun post(pathWithQuery: String, body: String = "{}", retryOnAuth: Boolean = true): JsonObject =
        request("POST", pathWithQuery, body, retryOnAuth)

    private suspend fun request(
        method: String,
        pathWithQuery: String,
        body: String?,
        retryOnAuth: Boolean,
    ): JsonObject = withContext(Dispatchers.Default) {
        val needsAuth = !pathWithQuery.startsWith("auth/")
        val token = tokenValue
        if (needsAuth && token.isNullOrBlank()) {
            throw PicaException(401, "请先登录哔咔漫画账号")
        }
        val url = "$ApiBase/$pathWithQuery"
        val request = Request.Builder()
            .url(url)
            .apply { headers(method, pathWithQuery, token).forEach { (k, v) -> header(k, v) } }
            .apply {
                if (method.equals("GET", ignoreCase = true)) get()
                else post((body ?: "{}").toRequestBody("application/json; charset=UTF-8".toMediaType()))
            }
            .build()
        DetailedLog.log("HTTP", "REQ [pica] $method ${redact(pathWithQuery)} auth=${token?.isNotBlank() == true}")
        val response = try {
            httpClient.newCall(request).execute()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw PicaException(-1, "网络请求失败：${error.message ?: "请检查网络或代理"}")
        }
        response.use {
            val text = it.body.string()
            DetailedLog.log("HTTP", "RES [pica] ${it.code} ${redact(pathWithQuery)} body=${text.take(1200)}")
            val root = runCatching { CopyMangaJson.parse(text).obj() }.getOrNull()
            val code = root?.int("code") ?: it.code
            val message = root?.str("message").orEmpty()
            if (it.code == 401 || code == 401) {
                if (retryOnAuth && needsAuth && reauthenticate?.invoke() == true) {
                    return@use retryRequest(method, pathWithQuery, body)
                }
                throw PicaException(401, message.ifBlank { "登录已失效，请重新登录" }, root?.str("error"))
            }
            if (!it.isSuccessful || code != 200) {
                throw PicaException(code, message.ifBlank { "请求失败（$code）" }, root?.str("error"))
            }
            root ?: throw PicaException(-1, "服务器返回了无法解析的内容")
        }
    }

    private suspend fun retryRequest(method: String, pathWithQuery: String, body: String?): JsonObject =
        request(method, pathWithQuery, body, retryOnAuth = false)

    /** Checks reachability of the PicACG API host; a 401 still proves the host answered. */
    suspend fun probe(): Long = withContext(Dispatchers.Default) {
        val started = platformCurrentTimeMillis()
        val pathWithQuery = "keywords"
        val request = Request.Builder()
            .url("$ApiBase/$pathWithQuery")
            .apply { headers("GET", pathWithQuery, tokenValue).forEach { (k, v) -> header(k, v) } }
            .get()
            .build()
        try {
            httpClient.newCall(request).execute().use { it.code }
        } catch (error: Exception) {
            throw PicaException(-1, "网络请求失败：${error.message ?: "请检查网络或代理"}")
        }
        (platformCurrentTimeMillis() - started).coerceAtLeast(0L)
    }

    private fun redact(path: String): String = path

}
