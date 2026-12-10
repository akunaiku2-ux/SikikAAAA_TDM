package com.drdisagree.teledrive.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class Aria2SourceType {
    HTTP,
    MAGNET,
    TORRENT
}

@Serializable
enum class Aria2DestinationMode {
    SAVE_LOCAL,
    UPLOAD_TO_DRIVE
}

@Serializable
enum class Aria2TaskStatus {
    RESOLVING_METADATA,
    ACTIVE,
    WAITING,
    PAUSED,
    COMPLETED,
    UPLOADING_TO_DRIVE,
    DONE,
    ERROR,
    REMOVED
}

@Serializable
data class Aria2Task(
    val gid: String,
    val source: String,
    val sourceType: Aria2SourceType,
    val fileName: String,
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val downloadSpeedBytesPerSec: Long = 0L,
    val uploadSpeedBytesPerSec: Long = 0L,
    val seeders: Int = 0,
    val peers: Int = 0,
    val status: Aria2TaskStatus = Aria2TaskStatus.WAITING,
    val destinationMode: Aria2DestinationMode = Aria2DestinationMode.SAVE_LOCAL,
    val targetAccountId: String? = null,
    val targetChatId: Long? = null,
    val targetFolderId: Long? = null,
    val encryptUpload: Boolean = false,
    val localPath: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long = 0L
) {
    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}
