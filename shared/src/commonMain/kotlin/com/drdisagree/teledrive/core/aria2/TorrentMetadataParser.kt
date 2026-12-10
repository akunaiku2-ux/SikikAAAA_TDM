package com.drdisagree.teledrive.core.aria2

data class TorrentFileEntry(
    val index: Int, // 1-based index matching aria2 --select-file
    val path: String,
    val lengthBytes: Long
)

data class TorrentMetadata(
    val name: String,
    val totalSizeBytes: Long,
    val files: List<TorrentFileEntry>,
    val announce: String? = null
)

/**
 * Pure Kotlin Bencode parser for .torrent files.
 * Supports both single-file and multi-file torrents without external dependencies.
 */
object TorrentMetadataParser {

    fun parse(bytes: ByteArray): TorrentMetadata {
        val reader = BencodeReader(bytes)
        val root = reader.readValue() as? Map<*, *>
            ?: throw IllegalArgumentException("Invalid torrent: root is not a bencode dictionary")

        val announce = (root["announce"] as? ByteArray)?.decodeToString()
        val info = root["info"] as? Map<*, *>
            ?: throw IllegalArgumentException("Invalid torrent: missing 'info' dictionary")

        val name = (info["name.utf-8"] as? ByteArray)?.decodeToString()
            ?: (info["name"] as? ByteArray)?.decodeToString()
            ?: "Unknown Torrent"

        val multiFiles = info["files"] as? List<*>
        return if (multiFiles != null) {
            val entries = multiFiles.mapIndexedNotNull { idx, item ->
                val dict = item as? Map<*, *> ?: return@mapIndexedNotNull null
                val length = (dict["length"] as? Long) ?: return@mapIndexedNotNull null
                val pathParts = (dict["path.utf-8"] as? List<*> ?: dict["path"] as? List<*>)
                    ?.mapNotNull { (it as? ByteArray)?.decodeToString() }
                    ?: return@mapIndexedNotNull null
                TorrentFileEntry(
                    index = idx + 1,
                    path = pathParts.joinToString("/"),
                    lengthBytes = length
                )
            }
            TorrentMetadata(
                name = name,
                totalSizeBytes = entries.sumOf { it.lengthBytes },
                files = entries,
                announce = announce
            )
        } else {
            val length = (info["length"] as? Long)
                ?: throw IllegalArgumentException("Invalid torrent: missing 'length' in single-file info")
            TorrentMetadata(
                name = name,
                totalSizeBytes = length,
                files = listOf(TorrentFileEntry(index = 1, path = name, lengthBytes = length)),
                announce = announce
            )
        }
    }

    private class BencodeReader(private val data: ByteArray) {
        private var pos = 0

        fun readValue(): Any {
            if (pos >= data.size) throw IllegalArgumentException("Unexpected EOF in bencode")
            return when (data[pos].toInt().toChar()) {
                'i' -> readInt()
                'l' -> readList()
                'd' -> readDict()
                in '0'..'9' -> readBytes()
                else -> throw IllegalArgumentException("Unexpected bencode token at $pos")
            }
        }

        private fun readInt(): Long {
            pos++ // skip 'i'
            val start = pos
            while (pos < data.size && data[pos].toInt().toChar() != 'e') pos++
            if (pos >= data.size) throw IllegalArgumentException("Unterminated bencode int")
            val value = data.copyOfRange(start, pos).decodeToString().toLong()
            pos++ // skip 'e'
            return value
        }

        private fun readBytes(): ByteArray {
            val start = pos
            while (pos < data.size && data[pos].toInt().toChar() != ':') pos++
            if (pos >= data.size) throw IllegalArgumentException("Unterminated bencode string length")
            val len = data.copyOfRange(start, pos).decodeToString().toInt()
            pos++ // skip ':'
            if (pos + len > data.size) throw IllegalArgumentException("Truncated bencode byte string")
            val slice = data.copyOfRange(pos, pos + len)
            pos += len
            return slice
        }

        private fun readList(): List<Any> {
            pos++ // skip 'l'
            val result = mutableListOf<Any>()
            while (pos < data.size && data[pos].toInt().toChar() != 'e') {
                result += readValue()
            }
            if (pos >= data.size) throw IllegalArgumentException("Unterminated bencode list")
            pos++ // skip 'e'
            return result
        }

        private fun readDict(): Map<String, Any> {
            pos++ // skip 'd'
            val result = LinkedHashMap<String, Any>()
            while (pos < data.size && data[pos].toInt().toChar() != 'e') {
                val key = readBytes().decodeToString()
                val value = readValue()
                result[key] = value
            }
            if (pos >= data.size) throw IllegalArgumentException("Unterminated bencode dict")
            pos++ // skip 'e'
            return result
        }
    }
}
