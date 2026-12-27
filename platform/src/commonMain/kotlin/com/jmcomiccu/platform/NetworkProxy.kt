package com.jmcomiccu.platform

/** Proxy protocols supported by the built-in network proxy. */
enum class RuntimeProxyType { Http, Socks5 }

/** Active proxy endpoint used by the platform HTTP stack. */
data class RuntimeProxy(
    val type: RuntimeProxyType,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = "",
)

/** Which traffic set a client belongs to. Only comic-source traffic uses the in-app proxy. */
enum class RuntimeProxyScope { ZSite, Direct }

data class RuntimeProxySnapshot(
    val generation: Long,
    val proxy: RuntimeProxy?,
)

/**
 * Process-wide proxy configuration snapshot. Settings update it through [update];
 * HTTP clients read it lazily and rebuild their platform session when [generation] changes.
 */
object NetworkProxyRuntime {
    private val lock = Any()
    private var generation: Long = 0L
    private var global: RuntimeProxy? = null
    private var zSite: RuntimeProxy? = null

    fun update(global: RuntimeProxy?, zSite: RuntimeProxy?) {
        platformSync(lock) {
            if (this.global != global || this.zSite != zSite) {
                this.global = global
                this.zSite = zSite
                generation++
            }
        }
    }

    fun snapshot(scope: RuntimeProxyScope): RuntimeProxySnapshot = platformSync(lock) {
        val proxy = when (scope) {
            RuntimeProxyScope.ZSite -> zSite
            RuntimeProxyScope.Direct -> null
        }
        RuntimeProxySnapshot(generation, proxy)
    }
}
