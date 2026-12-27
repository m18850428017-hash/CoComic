package com.jmcomiccu.data

import com.jmcomiccu.platform.NetworkProxyRuntime
import com.jmcomiccu.platform.RuntimeProxy
import com.jmcomiccu.platform.RuntimeProxyType
import kotlinx.serialization.Serializable

/** Proxy protocol configured in the app. */
@Serializable
enum class ProxyProtocol { Http, Socks5 }

/** One saved proxy profile. */
@Serializable
data class ProxyProfile(
    val id: String,
    val name: String = "",
    val protocol: ProxyProtocol = ProxyProtocol.Http,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = "",
) {
    val label: String get() = name.ifBlank { "$host:$port" }
    val address: String get() = "$host:$port"

    fun toRuntime(): RuntimeProxy = RuntimeProxy(
        type = when (protocol) {
            ProxyProtocol.Http -> RuntimeProxyType.Http
            ProxyProtocol.Socks5 -> RuntimeProxyType.Socks5
        },
        host = host.trim(),
        port = port,
        username = username.trim(),
        password = password,
    )
}

/** How the comic source picks its proxy. */
@Serializable
enum class ZSiteProxyMode { FollowGlobal, Direct, Custom }

/** Built-in network proxy settings, stored locally only. */
@Serializable
data class NetworkProxySettings(
    val enabled: Boolean = false,
    val profiles: List<ProxyProfile> = emptyList(),
    val selectedId: String? = null,
    val zSiteMode: ZSiteProxyMode = ZSiteProxyMode.FollowGlobal,
    val zSiteProfileId: String? = null,
) {
    val selectedProfile: ProxyProfile? get() = profiles.firstOrNull { it.id == selectedId }
    val zSiteProfile: ProxyProfile? get() = profiles.firstOrNull { it.id == zSiteProfileId }
}

/** Pushes the current settings into the native HTTP stack; requests pick it up immediately. */
fun NetworkProxySettings.applyToRuntime() {
    val selected = selectedProfile
    val global = if (enabled) selected?.toRuntime() else null
    val zSite = when {
        !enabled -> null
        zSiteMode == ZSiteProxyMode.Direct -> null
        zSiteMode == ZSiteProxyMode.Custom -> zSiteProfile?.toRuntime() ?: global
        else -> global
    }
    NetworkProxyRuntime.update(global, zSite)
}
