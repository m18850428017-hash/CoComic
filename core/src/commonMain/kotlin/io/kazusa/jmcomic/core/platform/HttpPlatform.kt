package io.kazusa.jmcomic.core.platform

import io.ktor.client.HttpClient
import com.jmcomiccu.platform.RuntimeProxy

data class HttpEngineConfig(
    val connectTimeoutMillis: Long? = null,
    val readTimeoutMillis: Long? = null,
    val writeTimeoutMillis: Long? = null,
    val callTimeoutMillis: Long? = null,
    val followRedirects: Boolean = true,
    val followSslRedirects: Boolean = true,
    val retryOnConnectionFailure: Boolean = true,
    val proxy: RuntimeProxy? = null,
)

expect fun createPlatformHttpClient(config: HttpEngineConfig): HttpClient

expect fun secureRandomBytes(size: Int): ByteArray
