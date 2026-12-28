package io.kazusa.jmcomic.core.image

import io.kazusa.jmcomic.core.result.JmxError
import io.kazusa.jmcomic.core.result.JmxResult

actual fun defaultImageRowCodec(): ImageRowCodec = object : ImageRowCodec {
    override fun decode(bytes: ByteArray, contentType: String?): JmxResult<DecodedImageRows> =
        JmxResult.Failure(JmxError.Decode("Android core image row codec is not used by the app"))

    override fun encode(image: DecodedImageRows, sourceContentType: String?): JmxResult<RestoredImageBytes> =
        JmxResult.Failure(JmxError.Decode("Android core image row codec is not used by the app"))
}
