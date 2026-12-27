package com.jmcomiccu.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSString

@OptIn(ExperimentalForeignApi::class)
actual fun decodeLegacyChineseBytes(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    return runCatching {
        val data = bytes.usePinned { pinned ->
            platform.Foundation.NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
        }
        NSString.create(data = data, encoding = 0x80000632UL)?.toString()
    }.getOrNull() ?: bytes.decodeToString()
}
