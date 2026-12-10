package com.drdisagree.teledrive.core.aria2

/**
 * Pure Kotlin RFC 5987 / RFC 6266 Content-Disposition & URL filename resolver.
 */
object ContentDispositionParser {

    private val FILENAME_STAR_REGEX =
        Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8''|ISO-8859-1''|[^']*''|)([^;]+)""", RegexOption.IGNORE_CASE)
    private val FILENAME_REGEX =
        Regex("""filename\s*=\s*(?:"([^"]+)"|'([^']+)'|([^;\s]+))""", RegexOption.IGNORE_CASE)

    fun extractFileName(
        contentDisposition: String?,
        finalUrl: String? = null,
        mimeType: String? = null
    ): String {
        val fromHeader = parseHeader(contentDisposition)
        if (!fromHeader.isNullOrBlank()) {
            return sanitizeFileName(fromHeader)
        }
        val fromUrl = parseUrlFileName(finalUrl)
        if (!fromUrl.isNullOrBlank()) {
            return sanitizeFileName(appendExtensionIfMissing(fromUrl, mimeType))
        }
        val ext = mimeToExtension(mimeType)
        return if (ext != null) "download.$ext" else "download.bin"
    }

    fun parseHeader(contentDisposition: String?): String? {
        if (contentDisposition.isNullOrBlank()) return null

        // Prefer RFC 5987 filename*= (UTF-8 percent-encoded)
        FILENAME_STAR_REGEX.find(contentDisposition)?.let { match ->
            val raw = match.groupValues[1].trim().trim('"', '\'')
            val decoded = percentDecodeUtf8(raw)
            if (decoded.isNotBlank()) return decoded
        }

        // Fallback to standard filename=
        FILENAME_REGEX.find(contentDisposition)?.let { match ->
            val raw = match.groupValues[1].ifBlank {
                match.groupValues[2].ifBlank { match.groupValues[3] }
            }.trim()
            if (raw.isNotBlank()) return percentDecodeUtf8(raw)
        }

        return null
    }

    fun parseUrlFileName(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val withoutQuery = url.substringBefore('?').substringBefore('#').trimEnd('/')
        val segment = withoutQuery.substringAfterLast('/', "")
        if (segment.isBlank() || segment.contains("://")) return null
        return percentDecodeUtf8(segment)
    }

    fun percentDecodeUtf8(input: String): String {
        if (!input.contains('%')) return input
        val out = ByteArray(input.length)
        var outLen = 0
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '%' && i + 2 < input.length) {
                val hex = input.substring(i + 1, i + 3)
                val byteVal = hex.toIntOrNull(16)
                if (byteVal != null) {
                    out[outLen++] = byteVal.toByte()
                    i += 3
                    continue
                }
            }
            val utf8 = c.toString().encodeToByteArray()
            for (b in utf8) {
                if (outLen < out.size) out[outLen++] = b
            }
            i++
        }
        return out.copyOf(outLen).decodeToString()
    }

    private fun sanitizeFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\').trim()
        return base.replace(Regex("""[\u0000-\u001F<>:"|?*]"""), "_").ifBlank { "download.bin" }
    }

    private fun appendExtensionIfMissing(fileName: String, mimeType: String?): String {
        if (fileName.contains('.') && fileName.substringAfterLast('.').length in 1..6) {
            return fileName
        }
        val ext = mimeToExtension(mimeType) ?: return fileName
        return "$fileName.$ext"
    }

    private fun mimeToExtension(mimeType: String?): String? {
        val clean = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return null
        return when (clean) {
            "application/pdf" -> "pdf"
            "application/zip" -> "zip"
            "application/x-bittorrent" -> "torrent"
            "application/vnd.android.package-archive" -> "apk"
            "video/mp4" -> "mp4"
            "video/x-matroska" -> "mkv"
            "audio/mpeg" -> "mp3"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> null
        }
    }
}
