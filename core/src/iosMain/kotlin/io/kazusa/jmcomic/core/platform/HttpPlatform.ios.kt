package io.kazusa.jmcomic.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.*

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import com.jmcomiccu.platform.RuntimeProxy
import com.jmcomiccu.platform.RuntimeProxyType
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.websocket.WebSockets

@OptIn(ExperimentalForeignApi::class)
actual fun createPlatformHttpClient(config: HttpEngineConfig): HttpClient = HttpClient(Darwin) {
    followRedirects = config.followRedirects && config.followSslRedirects
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = config.callTimeoutMillis?.takeIf { it > 0 }
            ?: HttpTimeoutConfig.INFINITE_TIMEOUT_MS
        config.connectTimeoutMillis?.takeIf { it > 0 }?.let { connectTimeoutMillis = it }
        config.readTimeoutMillis?.takeIf { it > 0 }?.let { socketTimeoutMillis = it }
    }
    install(ContentEncoding) {
        gzip()
        deflate()
    }
    install(WebSockets)
    engine {
        configureSession {
            HTTPShouldSetCookies = false
            val proxy = config.proxy
            if (proxy != null) {
                connectionProxyDictionary = when (proxy.type) {
                    RuntimeProxyType.Http -> mapOf<Any?, Any?>(
                        "HTTPEnable" to 1,
                        "HTTPProxy" to proxy.host,
                        "HTTPPort" to proxy.port,
                        "HTTPSEnable" to 1,
                        "HTTPSProxy" to proxy.host,
                        "HTTPSPort" to proxy.port,
                    )
                    RuntimeProxyType.Socks5 -> mapOf<Any?, Any?>(
                        "SOCKSEnable" to 1,
                        "SOCKSProxy" to proxy.host,
                        "SOCKSPort" to proxy.port,
                    )
                }
            }
        }
        val proxy = config.proxy
        if (proxy != null && proxy.username.isNotBlank()) {
            handleChallenge { _, _, challenge, completion ->
                val space = challenge.protectionSpace
                val matches = space.host.equals(proxy.host, ignoreCase = true) && space.port == proxy.port.toLong()
                if (matches) {
                    val credential = NSURLCredential.credentialWithUser(
                        user = proxy.username,
                        password = proxy.password,
                        persistence = NSURLCredentialPersistence.NSURLCredentialPersistenceForSession,
                    )
                    completion(
                        NSURLSessionAuthChallengeUseCredential,
                        credential,
                    )
                } else {
                    completion(
                        NSURLSessionAuthChallengePerformDefaultHandling,
                        null,
                    )
                }
            }
        }
    }
}

actual fun secureRandomBytes(size: Int): ByteArray = com.jmcomiccu.platform.secureRandomBytesCompat(size)
