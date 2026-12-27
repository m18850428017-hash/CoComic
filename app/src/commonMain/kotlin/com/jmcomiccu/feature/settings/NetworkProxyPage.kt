package com.jmcomiccu.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.data.ProxyProfile
import com.jmcomiccu.data.ProxyProtocol
import com.jmcomiccu.data.ZSiteProxyMode
import com.jmcomiccu.platform.platformCurrentTimeMillis
import com.zeroui.kit.components.ArrowPreference
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.DialogButtons
import com.zeroui.kit.components.ListCard
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.SwitchPreference
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme

/** Built-in HTTP/SOCKS5 proxy settings page. */
@Composable
fun NetworkProxyPage(pad: PaddingValues) {
    val controller = LocalAppController.current
    val proxy = controller.observe { it.proxy }
    val selected = proxy.selectedProfile
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ProxyProfile?>(null) }
    var selectingZSite by remember { mutableStateOf(false) }
    var editingZSite by remember { mutableStateOf(false) }

    val zSiteSummary = when (proxy.zSiteMode) {
        ZSiteProxyMode.FollowGlobal -> selected?.let {
            stringResource(R.string.proxy_zsite_follow, it.address)
        } ?: stringResource(R.string.proxy_direct_sub)
        ZSiteProxyMode.Direct -> stringResource(R.string.proxy_direct_sub)
        ZSiteProxyMode.Custom -> proxy.zSiteProfile?.address ?: stringResource(R.string.proxy_direct_sub)
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pad) {
        item { SectionTitle(stringResource(R.string.proxy_title)) }
        item {
            ListCard(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.proxy_enable),
                    checked = proxy.enabled,
                    summary = if (proxy.enabled) {
                        selected?.let { stringResource(R.string.proxy_enable_on, it.address) }
                            ?: stringResource(R.string.proxy_enable_off)
                    } else stringResource(R.string.proxy_enable_off),
                    onCheckedChange = { controller.setProxyEnabled(it) },
                )
                ArrowPreference(
                    title = stringResource(R.string.proxy_zsite),
                    summary = zSiteSummary,
                    onClick = { selectingZSite = true },
                )
            }
        }

        item { SectionTitle(stringResource(R.string.proxy_add)) }
        item {
            ListCard(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                ArrowPreference(
                    title = stringResource(R.string.proxy_direct),
                    summary = stringResource(R.string.proxy_direct_sub),
                    endActions = { Text(if (selected == null) "✓" else "○", color = if (selected == null) ZeroTheme.colors.accent else ZeroTheme.colors.contentMuted) },
                    onClick = { controller.selectProxy(null) },
                )
            }
        }
        items(proxy.profiles, key = { it.id }) { profile ->
            ListCard(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                ArrowPreference(
                    title = profile.label,
                    summary = buildString {
                        append(if (profile.protocol == ProxyProtocol.Http) "HTTP" else "SOCKS5")
                        append(" · ")
                        append(stringResource(if (profile.username.isBlank()) R.string.proxy_no_auth else R.string.proxy_auth))
                    },
                    endActions = {
                        Text(if (profile.id == proxy.selectedId) "✓" else "○", color = if (profile.id == proxy.selectedId) ZeroTheme.colors.accent else ZeroTheme.colors.contentMuted)
                    },
                    onClick = { controller.selectProxy(profile.id) },
                    bottomAction = {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                text = stringResource(R.string.proxy_edit),
                                onClick = { editing = profile },
                                variant = ButtonVariant.Secondary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = stringResource(R.string.proxy_delete),
                                onClick = { controller.removeProxy(profile.id) },
                                variant = ButtonVariant.Secondary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    },
                )
            }
        }
        item {
            ListCard(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                ArrowPreference(
                    title = "+ " + stringResource(R.string.proxy_add),
                    onClick = { adding = true },
                )
            }
        }
        item {
            Text(
                text = stringResource(R.string.proxy_hint),
                color = ZeroTheme.colors.contentMuted,
                style = ZeroTheme.typography.caption,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }

    if (adding || editing != null) {
        ProxyEditorDialog(
            initial = editing,
            onDismiss = { adding = false; editing = null },
            onSave = { profile ->
                if (editing != null) controller.updateProxy(profile) else controller.addProxy(profile)
                adding = false
                editing = null
            },
        )
    }

    if (selectingZSite) {
        ManagedDialog(
            onDismiss = { selectingZSite = false },
            title = stringResource(R.string.proxy_zsite),
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                ZSiteChoice(
                    title = stringResource(R.string.proxy_follow_global),
                    selected = proxy.zSiteMode == ZSiteProxyMode.FollowGlobal,
                ) {
                    close { controller.setZSiteProxy(ZSiteProxyMode.FollowGlobal) }
                }
                ZSiteChoice(
                    title = stringResource(R.string.proxy_direct),
                    summary = stringResource(R.string.proxy_direct_sub),
                    selected = proxy.zSiteMode == ZSiteProxyMode.Direct,
                ) {
                    close { controller.setZSiteProxy(ZSiteProxyMode.Direct) }
                }
                proxy.profiles.forEach { profile ->
                    ZSiteChoice(
                        title = profile.label,
                        summary = "${if (profile.protocol == ProxyProtocol.Http) "HTTP" else "SOCKS5"} · ${profile.address}",
                        selected = proxy.zSiteMode == ZSiteProxyMode.Custom && proxy.zSiteProfileId == profile.id,
                    ) {
                        close { controller.setZSiteProxy(ZSiteProxyMode.Custom, profile.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZSiteChoice(title: String, summary: String? = null, selected: Boolean, onClick: () -> Unit) {
    ArrowPreference(
        title = title,
        summary = summary,
        endActions = { Text(if (selected) "✓" else "○", color = if (selected) ZeroTheme.colors.accent else ZeroTheme.colors.contentMuted) },
        onClick = onClick,
    )
}

@Composable
private fun ProxyEditorDialog(initial: ProxyProfile?, onDismiss: () -> Unit, onSave: (ProxyProfile) -> Unit) {
    val name = rememberTextFieldState(initial?.name.orEmpty())
    val host = rememberTextFieldState(initial?.host.orEmpty())
    val port = rememberTextFieldState(initial?.port?.toString().orEmpty())
    val username = rememberTextFieldState(initial?.username.orEmpty())
    val password = rememberTextFieldState(initial?.password.orEmpty())
    var protocol by remember { mutableStateOf(initial?.protocol ?: ProxyProtocol.Http) }
    val portNumber = port.text.toString().toIntOrNull()
    val valid = host.text.isNotBlank() && portNumber != null && portNumber in 1..65535

    ManagedDialog(
        onDismiss = onDismiss,
        title = stringResource(if (initial == null) R.string.proxy_add else R.string.proxy_edit),
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            TextField(
                state = name,
                label = stringResource(R.string.proxy_name),
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    text = "HTTP",
                    onClick = { protocol = ProxyProtocol.Http },
                    variant = if (protocol == ProxyProtocol.Http) ButtonVariant.Primary else ButtonVariant.Secondary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "SOCKS5",
                    onClick = { protocol = ProxyProtocol.Socks5 },
                    variant = if (protocol == ProxyProtocol.Socks5) ButtonVariant.Primary else ButtonVariant.Secondary,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            TextField(
                state = host,
                label = stringResource(R.string.proxy_host),
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                state = port,
                label = stringResource(R.string.proxy_port),
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                state = username,
                label = stringResource(R.string.proxy_username),
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                state = password,
                label = stringResource(R.string.proxy_password),
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            DialogButtons(
                confirmText = stringResource(R.string.save),
                confirmEnabled = valid,
                onConfirm = {
                    val p = portNumber ?: return@DialogButtons
                    close {
                        onSave(
                            ProxyProfile(
                                id = initial?.id ?: "proxy-${platformCurrentTimeMillis()}",
                                name = name.text.toString().trim(),
                                protocol = protocol,
                                host = host.text.toString().trim(),
                                port = p,
                                username = username.text.toString().trim(),
                                password = password.text.toString(),
                            )
                        )
                    }
                },
                onCancel = { close(onDismiss) },
            )
        }
    }
}
