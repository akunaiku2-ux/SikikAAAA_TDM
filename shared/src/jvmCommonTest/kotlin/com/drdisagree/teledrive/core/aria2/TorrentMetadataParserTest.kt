package com.drdisagree.teledrive.core.aria2

import org.junit.Assert.assertEquals
import org.junit.Test

class TorrentMetadataParserTest {

    @Test
    fun `parses single file torrent bencode`() {
        val bencode = "d8:announce27:http://tracker.test/ann4:infod6:lengthi1048576e4:name10:ubuntu.isoee"
            .encodeToByteArray()

        val meta = TorrentMetadataParser.parse(bencode)
        assertEquals("ubuntu.iso", meta.name)
        assertEquals(1_048_576L, meta.totalSizeBytes)
        assertEquals(1, meta.files.size)
        assertEquals(1, meta.files[0].index)
        assertEquals("ubuntu.iso", meta.files[0].path)
    }

    @Test
    fun `parses multi file torrent bencode with nested paths`() {
        val bencode = (
            "d4:infod5:filesl" +
                "d6:lengthi500e4:pathl4:docs9:readme.mdee" +
                "d6:lengthi1500e4:pathl3:bin7:app.apkee" +
                "e4:name7:Releaseee"
            ).encodeToByteArray()

        val meta = TorrentMetadataParser.parse(bencode)
        assertEquals("Release", meta.name)
        assertEquals(2000L, meta.totalSizeBytes)
        assertEquals(2, meta.files.size)
        assertEquals(1, meta.files[0].index)
        assertEquals("docs/readme.md", meta.files[0].path)
        assertEquals(500L, meta.files[0].lengthBytes)
        assertEquals(2, meta.files[1].index)
        assertEquals("bin/app.apk", meta.files[1].path)
        assertEquals(1500L, meta.files[1].lengthBytes)
    }
}
