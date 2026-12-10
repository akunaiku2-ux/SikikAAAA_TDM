package com.drdisagree.teledrive.core.aria2

import org.junit.Assert.assertEquals
import org.junit.Test

class ContentDispositionParserTest {

    @Test
    fun `prefers RFC 5987 UTF-8 filename star over plain filename`() {
        val header = """attachment; filename="fallback.mkv"; filename*=UTF-8''My%20Movie%202026%20%5B4K%5D.mkv"""
        assertEquals(
            "My Movie 2026 [4K].mkv",
            ContentDispositionParser.extractFileName(header, "https://cdn.example.com/dl?id=99")
        )
    }

    @Test
    fun `parses standard quoted filename`() {
        val header = """attachment; filename="archive-v1.zip""""
        assertEquals("archive-v1.zip", ContentDispositionParser.extractFileName(header))
    }

    @Test
    fun `falls back to final URL segment and appends MIME extension when missing`() {
        assertEquals(
            "report.pdf",
            ContentDispositionParser.extractFileName(
                contentDisposition = null,
                finalUrl = "https://example.com/files/report?token=abc",
                mimeType = "application/pdf"
            )
        )
    }
}
