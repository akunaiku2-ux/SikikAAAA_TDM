package com.drdisagree.teledrive.core.telegram

import com.drdisagree.teledrive.domain.model.BotVerificationResult
import kotlinx.coroutines.flow.Flow

/**
 * Pure domain boundary for the Channel Admin Multi-Bot Pool.
 * No TDLib types may ever cross this interface.
 */
interface BotPoolClient {

    suspend fun verifyBot(
        accountId: String,
        chatId: Long,
        botId: String,
        botToken: String,
        credentials: TelegramCredentials
    ): BotVerificationResult

    fun uploadDocumentWithBot(
        accountId: String,
        chatId: Long,
        localPath: String,
        fileName: String,
        mimeType: String,
        caption: String,
        thumbnailPath: String? = null
    ): Flow<TelegramUploadEvent>

    fun downloadDocumentWithBot(
        accountId: String,
        chatId: Long,
        messageId: Long
    ): Flow<TelegramDownloadEvent>

    suspend fun downloadFileRangeWithBot(
        accountId: String,
        chatId: Long,
        messageId: Long,
        offset: Long,
        limit: Long
    ): ByteArray

    suspend fun shutdownIdleBots()
}
