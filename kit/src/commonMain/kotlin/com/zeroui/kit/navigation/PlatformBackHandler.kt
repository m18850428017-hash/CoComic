package com.zeroui.kit.navigation

import androidx.compose.runtime.Composable

/** Handles the system back gesture/button on every platform. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)
