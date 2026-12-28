package com.jmcomiccu.platform

import java.nio.charset.Charset

actual fun decodeLegacyChineseBytes(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    return runCatching { String(bytes, Charset.forName("GB18030")) }.getOrElse { bytes.decodeToString() }
}
