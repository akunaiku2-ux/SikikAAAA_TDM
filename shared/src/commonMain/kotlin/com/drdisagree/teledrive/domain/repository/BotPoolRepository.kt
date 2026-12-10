package com.drdisagree.teledrive.domain.repository

import com.drdisagree.teledrive.domain.model.BotPoolSettings
import com.drdisagree.teledrive.domain.model.BotWorkerConfig
import com.drdisagree.teledrive.domain.model.BotWorkerStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface BotPoolRepository {
    val settings: StateFlow<BotPoolSettings>

    fun observeBots(accountId: String, chatId: Long): Flow<List<BotWorkerConfig>>

    suspend fun getBots(accountId: String, chatId: Long): List<BotWorkerConfig>

    suspend fun addBots(accountId: String, chatId: Long, rawTokens: List<String>): List<BotWorkerConfig>

    suspend fun updateBotStatus(
        botId: String,
        status: BotWorkerStatus,
        username: String? = null,
        displayName: String? = null,
        cooldownUntilMs: Long = 0L
    )

    suspend fun setBotEnabled(botId: String, enabled: Boolean)

    suspend fun removeBot(botId: String)

    suspend fun decryptToken(bot: BotWorkerConfig): String

    suspend fun updateSettings(settings: BotPoolSettings)
}
