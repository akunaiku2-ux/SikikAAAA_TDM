package com.drdisagree.teledrive.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class AccountAuthStatus {
    PENDING_AUTH,
    READY,
    REAUTH_NEEDED
}

@Serializable
data class AccountProfile(
    val accountId: String,
    val apiId: Int,
    val apiHashEncrypted: String,
    val authStatus: AccountAuthStatus = AccountAuthStatus.PENDING_AUTH,
    val telegramUserId: Long? = null,
    val displayName: String = "",
    val username: String? = null,
    val phoneNumber: String? = null,
    val avatarPath: String? = null,
    val createdAt: Long = 0L,
    val lastActiveAt: Long = 0L
) {
    val maskedApiId: String
        get() {
            val raw = apiId.toString()
            return if (raw.length <= 4) raw else "${raw.take(2)}•••${raw.takeLast(2)}"
        }

    val label: String
        get() = displayName.ifBlank {
            username?.let { "@$it" }
                ?: phoneNumber?.takeIf { it.isNotBlank() }
                ?: "Account ($maskedApiId)"
        }
}
