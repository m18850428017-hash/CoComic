package com.jmcomiccu.platform

import java.security.SecureRandom

actual fun secureRandomBytesCompat(size: Int): ByteArray =
    ByteArray(size).also { SecureRandom().nextBytes(it) }
