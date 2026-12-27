package com.jmcomiccu.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSViewController
import platform.Foundation.NSString
import platform.Foundation.create

@OptIn(ExperimentalForeignApi::class)
actual fun decodeLegacyChineseBytes(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    return runCatching {
        val size = bytes.size
        val data = kotlinx.cinterop.ByteVar.let {
            bytes.usePinned { pinned ->
                platform.Foundation.NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
            }
        }
        val gb = NSString.create(data = data, encoding = 0x80000632UL)
        gb?.toString()
    }.getOrNull() ?: bytes.decodeToString()
}
