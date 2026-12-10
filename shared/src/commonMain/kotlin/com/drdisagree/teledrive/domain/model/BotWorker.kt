package com.drdisagree.teledrive.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class BotWorkerStatus {
    UNVERIFIED,
    ADMIN_READY,
    NOT_IN_CHANNEL,
    MISSING_ADMIN_RIGHTS,
    INVALID_TOKEN,
    COOLDOWN
}

@Serializable
data class BotWorkerConfig(
    val botId: String,
    val accountId: String,
    val chatId: Long,
    val tokenEncrypted: String,
    val username: String? = null,
    val displayName: String? = null,
    val enabled: Boolean = true,
    val status: BotWorkerStatus = BotWorkerStatus.UNVERIFIED,
    val cooldownUntilMs: Long = 0L
) {
    val label: String
        get() = username?.let { "@$it" } ?: displayName?.takeIf { it.isNotBlank() } ?: "Bot ${botId.take(6)}"
}

@Serializable
data class BotPoolSettings(
    val maxActiveBots: Int = 2,
    val strictBotOnlyMode: Boolean = false
) {
    val boundedMaxActiveBots: Int
        get() = maxActiveBots.coerceIn(1, 4)
}

data class BotVerificationResult(
    val status: BotWorkerStatus,
    val botUserId: Long? = null,
    val username: String? = null,
    val displayName: String? = null,
    val errorMessage: String? = null
)
