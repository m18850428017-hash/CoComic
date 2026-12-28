package com.zeroui.kit.glass

// Live layer sampling (top bars, panels, popups) flickers on iOS Skia, so use stable fallbacks.
actual val platformLiveBackdropSupported: Boolean = false
