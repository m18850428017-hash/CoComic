package com.jmcomiccu.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Embedded web view used for sites whose reader must run in a browser context. */
@Composable
expect fun PlatformWebView(url: String, modifier: Modifier = Modifier)
