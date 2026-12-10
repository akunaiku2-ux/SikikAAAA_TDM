package com.drdisagree.teledrive.core.aria2

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class HttpPreflightResult(
    val finalUrl: String,
    val fileName: String,
    val contentLengthBytes: Long,
    val mimeType: String?
)

/**
 * Resolves real filename (via RFC 5987 Content-Disposition or redirected URL) and Content-Length
 * using HTTP HEAD with automatic fallback to GET Range: bytes=0-0.
 */
object HttpPreflightResolver {

    suspend fun resolve(rawUrl: String): HttpPreflightResult = withContext(Dispatchers.IO) {
        val head = runCatching { probe(rawUrl, method = "HEAD", rangeZero = false) }.getOrNull()
        if (head != null && head.contentLengthBytes >= 0L) {
            return@withContext head
        }
        probe(rawUrl, method = "GET", rangeZero = true)
    }

    private fun probe(rawUrl: String, method: String, rangeZero: Boolean): HttpPreflightResult {
        var currentUrl = rawUrl
        var redirects = 0
        while (redirects < 8) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "TeleDrive/Aria2")
                if (rangeZero) {
                    setRequestProperty("Range", "bytes=0-0")
                }
            }
            try {
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location") ?: break
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                val disposition = conn.getHeaderField("Content-Disposition")
                val mimeType = conn.contentType?.substringBefore(';')?.trim()
                val contentRange = conn.getHeaderField("Content-Range")
                val totalLength = parseContentRangeTotal(contentRange)
                    ?: conn.contentLengthLong.takeIf { it >= 0L }
                    ?: -1L
                val fileName = ContentDispositionParser.extractFileName(
                    contentDisposition = disposition,
                    finalUrl = currentUrl,
                    mimeType = mimeType
                )
                return HttpPreflightResult(
                    finalUrl = currentUrl,
                    fileName = fileName,
                    contentLengthBytes = totalLength,
                    mimeType = mimeType
                )
            } finally {
                conn.disconnect()
            }
        }
        return HttpPreflightResult(
            finalUrl = currentUrl,
            fileName = ContentDispositionParser.extractFileName(null, currentUrl, null),
            contentLengthBytes = -1L,
            mimeType = null
        )
    }

    private fun parseContentRangeTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val total = header.substringAfterLast('/', "").trim()
        return if (total == "*") null else total.toLongOrNull()
    }
}
