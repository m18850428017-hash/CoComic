package com.jmcomiccu.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.*
import platform.Foundation.create

@OptIn(ExperimentalForeignApi::class)
actual fun decodeLegacyChineseBytes(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    val decoded = runCatching {
        val data: NSData = bytes.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
        }
        (NSString.create(data = data, encoding = 0x80000632UL) as String?)
    }.getOrNull()
    return decoded ?: bytes.decodeToString()
}
