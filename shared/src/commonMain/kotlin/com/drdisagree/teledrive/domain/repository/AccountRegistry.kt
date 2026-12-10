package com.drdisagree.teledrive.domain.repository

import com.drdisagree.teledrive.domain.model.AccountProfile
import kotlinx.coroutines.flow.StateFlow

interface AccountRegistry {
    val accounts: StateFlow<List<AccountProfile>>
    val activeAccountId: StateFlow<String>
    val activeAccount: StateFlow<AccountProfile?>

    /**
     * Immediately persists an account entry as PENDING_AUTH on login attempt so credentials
     * and isolated TDLib paths are preserved even if the user exits mid-OTP/2FA/QR.
     */
    suspend fun saveOrUpdatePendingAccount(
        apiId: Int,
        apiHash: String,
        phoneNumber: String? = null,
        existingAccountId: String? = null
    ): AccountProfile

    suspend fun markAccountReady(
        accountId: String,
        telegramUserId: Long,
        displayName: String,
        username: String?,
        phoneNumber: String?,
        avatarPath: String?
    )

    suspend fun markAccountReauthNeeded(accountId: String)

    suspend fun updateAccountCredentials(
        accountId: String,
        apiId: Int,
        apiHash: String
    )

    suspend fun decryptApiHash(account: AccountProfile): String

    suspend fun switchAccount(accountId: String)

    suspend fun removeAccount(accountId: String)
}
