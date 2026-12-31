package com.jmcomiccu.comic

/** Decodes standard or URL-safe base64; whitespace and padding are ignored. */
internal fun decodeBase64Bytes(input: String): ByteArray {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val out = ArrayList<Byte>(input.length * 3 / 4 + 4)
    var buffer = 0
    var bits = 0
    for (raw in input) {
        val ch = when (raw) {
            '-' -> '+'
            '_' -> '/'
            else -> raw
        }
        if (ch == '=' || ch == '\n' || ch == '\r' || ch == ' ' || ch == '\t') continue
        val value = alphabet.indexOf(ch)
        if (value < 0) throw Exception("无效的 Base64 数据")
        buffer = (buffer shl 6) or value
        bits += 6
        if (bits >= 8) {
            bits -= 8
            out.add(((buffer ushr bits) and 0xFF).toByte())
        }
    }
    return out.toByteArray()
}

internal fun decodeBase64Text(input: String): String = decodeBase64Bytes(input).decodeToString()

internal fun newSourcePages(
    urls: List<String>,
    sourceId: SourceId,
    segmentCount: Int = 1,
): List<ReaderPage> {
    val headers = ExtraImageHosts.headersFor(sourceId)
    return urls.mapIndexed { index, url ->
        ExtraImageHosts.remember(sourceId, url)
        ReaderPage(
            index = index,
            url = url,
            plan = extraIdentityPlan(url, segmentCount),
            headers = headers,
            sourceId = sourceId,
        )
    }
}

/** Decrypts Aedex's packed chapter list (base64 + FNV-1a/XOR stream keyed by "<id>~<slug>"). */
internal fun decodeAedexPacked(packed: String, slug: String, id: String): String {
    val data = decodeBase64Bytes(packed)
    val seed = "$id~$slug"
    var hash = 0x811c9dc5.toInt()
    for (ch in seed) {
        hash = hash xor ch.code
        hash *= 0x1000193
    }
    if (hash == 0) hash = 0x9e3779b9.toInt()
    val bytes = ByteArray(data.size)
    for (index in data.indices) {
        hash = hash xor (hash shl 13)
        hash = hash xor (hash ushr 17)
        hash = hash xor (hash shl 5)
        val key = (hash ushr 8) and 0xFF
        bytes[index] = ((data[index].toInt() and 0xFF) xor key).toByte()
    }
    return bytes.decodeToString()
}

/** Returns the substring of the balanced JSON array starting at [start] (which must point at '['). */
internal fun balancedJsonArray(text: String, start: Int): String? {
    if (start !in text.indices || text[start] != '[') return null
    var depth = 0
    var inString = false
    var escaped = false
    for (index in start until text.length) {
        val ch = text[index]
        if (inString) {
            if (escaped) escaped = false
            else if (ch == '\\') escaped = true
            else if (ch == '"') inString = false
            continue
        }
        when (ch) {
            '"' -> inString = true
            '[' -> depth++
            ']' -> {
                depth--
                if (depth == 0) return text.substring(start, index + 1)
            }
        }
    }
    return null
}

internal fun decodeRscText(rawHtml: String): String = buildString {
    val regex = Regex("""self\.__next_f\.push\(\[1,"(.*?)"\]\)""", RegexOption.DOT_MATCHES_ALL)
    regex.findAll(rawHtml).forEach { match ->
        val escaped = match.groupValues[1]
        val unescaped = try {
            CopyMangaJson.parse("\"$escaped\"").let { it as? kotlinx.serialization.json.JsonPrimitive }?.content
                ?: escaped
        } catch (_: Exception) {
            escaped.replace("\\\"", "\"").replace("\\n", "\n")
        }
        append(unescaped).append('\n')
    }
}
