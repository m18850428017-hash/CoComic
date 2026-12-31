package com.jmcomiccu.feature.web

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.jmcomiccu.platform.PlatformWebView
import com.zeroui.kit.components.ZeroPageFrame

/** Full-screen embedded browser for sources whose chapters must be read on their website. */
@Composable
fun WebReaderScreen(
    url: String,
    title: String,
    onBack: () -> Unit,
) {
    ZeroPageFrame(title = title.ifBlank { "Aedex" }, onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            PlatformWebView(url, Modifier.fillMaxSize())
        }
    }
}
