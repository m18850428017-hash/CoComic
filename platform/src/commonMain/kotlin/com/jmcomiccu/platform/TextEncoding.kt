package com.jmcomiccu.platform

/** Decodes legacy Chinese novel text (GBK/GB18030) with UTF-8 fallback. */
expect fun decodeLegacyChineseBytes(bytes: ByteArray): String
