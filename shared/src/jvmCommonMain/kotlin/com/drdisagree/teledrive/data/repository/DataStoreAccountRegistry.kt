package com.drdisagree.teledrive.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.drdisagree.teledrive.core.account.AccountDirectoryLayout
import com.drdisagree.teledrive.core.crypto.CredentialCipher
import com.drdisagree.teledrive.domain.model.AccountAuthStatus
import com.drdisagree.teledrive.domain.model.AccountProfile
import com.drdisagree.teledrive.domain.repository.AccountRegistry
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class DataStoreAccountRegistry(
    private val dataStore: DataStore<Preferences>,
    private val credentialCipher: CredentialCipher,
    private val json: Json = Json { ignoreUnknownKeys = true }
) : AccountRegistry {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _accounts = MutableStateFlow<List<AccountProfile>>(emptyList())
    override val accounts: StateFlow<List<AccountProfile>> = _accounts.asStateFlow()

    private val _activeAccountId = MutableStateFlow(AccountDirectoryLayout.DEFAULT_ACCOUNT_ID)
    override val activeAccountId: StateFlow<String> = _activeAccountId.asStateFlow()

    private val _activeAccount = MutableStateFlow<AccountProfile?>(null)
    override val activeAccount: StateFlow<AccountProfile?> = _activeAccount.asStateFlow()

    init {
        scope.launch {
            dataStore.data.collectLatest { prefs ->
                val raw = prefs[KEY_ACCOUNTS_JSON].orEmpty()
                val parsed = if (raw.isBlank()) {
                    emptyList()
                } else {
                    runCatching { json.decodeFromString<List<AccountProfile>>(raw) }
                        .getOrDefault(emptyList())
                }
                val activeId = prefs[KEY_ACTIVE_ACCOUNT_ID]
                    ?: parsed.firstOrNull()?.accountId
                    ?: AccountDirectoryLayout.DEFAULT_ACCOUNT_ID
                _accounts.value = parsed
                _activeAccountId.value = activeId
                _activeAccount.value = parsed.firstOrNull { it.accountId == activeId }
            }
        }
    }

    override suspend fun saveOrUpdatePendingAccount(
        apiId: Int,
        apiHash: String,
        phoneNumber: String?,
        existingAccountId: String?
    ): AccountProfile {
        val now = System.currentTimeMillis()
        val encryptedHash = encryptString(apiHash)
        val id = existingAccountId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        lateinit var saved: AccountProfile
        updateRegistry { current ->
            val existing = current.firstOrNull { it.accountId == id }
            saved = if (existing != null) {
                existing.copy(
                    apiId = apiId,
                    apiHashEncrypted = encryptedHash,
                    phoneNumber = phoneNumber ?: existing.phoneNumber,
                    authStatus = AccountAuthStatus.PENDING_AUTH,
                    lastActiveAt = now
                )
            } else {
                AccountProfile(
                    accountId = id,
                    apiId = apiId,
                    apiHashEncrypted = encryptedHash,
                    authStatus = AccountAuthStatus.PENDING_AUTH,
                    phoneNumber = phoneNumber,
                    createdAt = now,
                    lastActiveAt = now
                )
            }
            val next = current.filterNot { it.accountId == id } + saved
            next to id
        }
        return saved
    }

    override suspend fun markAccountReady(
        accountId: String,
        telegramUserId: Long,
        displayName: String,
        username: String?,
        phoneNumber: String?,
        avatarPath: String?
    ) {
        val now = System.currentTimeMillis()
        updateRegistry { current ->
            val next = current.map { profile ->
                if (profile.accountId == accountId) {
                    profile.copy(
                        authStatus = AccountAuthStatus.READY,
                        telegramUserId = telegramUserId,
                        displayName = displayName,
                        username = username,
                        phoneNumber = phoneNumber ?: profile.phoneNumber,
                        avatarPath = avatarPath ?: profile.avatarPath,
                        lastActiveAt = now
                    )
                } else {
                    profile
                }
            }
            next to accountId
        }
    }

    override suspend fun markAccountReauthNeeded(accountId: String) {
        updateRegistry { current ->
            val next = current.map { profile ->
                if (profile.accountId == accountId) {
                    profile.copy(authStatus = AccountAuthStatus.REAUTH_NEEDED)
                } else {
                    profile
                }
            }
            next to _activeAccountId.value
        }
    }

    override suspend fun updateAccountCredentials(
        accountId: String,
        apiId: Int,
        apiHash: String
    ) {
        val encryptedHash = encryptString(apiHash)
        updateRegistry { current ->
            val next = current.map { profile ->
                if (profile.accountId == accountId) {
                    profile.copy(
                        apiId = apiId,
                        apiHashEncrypted = encryptedHash
                    )
                } else {
                    profile
                }
            }
            next to _activeAccountId.value
        }
    }

    override suspend fun decryptApiHash(account: AccountProfile): String {
        val bytes = Base64.getDecoder().decode(account.apiHashEncrypted)
        return credentialCipher.decrypt(bytes).decodeToString()
    }

    override suspend fun switchAccount(accountId: String) {
        val now = System.currentTimeMillis()
        updateRegistry { current ->
            val next = current.map { profile ->
                if (profile.accountId == accountId) {
                    profile.copy(lastActiveAt = now)
                } else {
                    profile
                }
            }
            next to accountId
        }
    }

    override suspend fun removeAccount(accountId: String) {
        updateRegistry { current ->
            val next = current.filterNot { it.accountId == accountId }
            val nextActive = if (_activeAccountId.value == accountId) {
                next.firstOrNull()?.accountId ?: AccountDirectoryLayout.DEFAULT_ACCOUNT_ID
            } else {
                _activeAccountId.value
            }
            next to nextActive
        }
    }

    private fun encryptString(plain: String): String {
        val encrypted = credentialCipher.encrypt(plain.encodeToByteArray())
        return Base64.getEncoder().encodeToString(encrypted)
    }

    private suspend fun updateRegistry(
        transform: (List<AccountProfile>) -> Pair<List<AccountProfile>, String>
    ) {
        dataStore.edit { prefs ->
            val raw = prefs[KEY_ACCOUNTS_JSON].orEmpty()
            val current = if (raw.isBlank()) {
                emptyList()
            } else {
                runCatching { json.decodeFromString<List<AccountProfile>>(raw) }
                    .getOrDefault(emptyList())
            }
            val (nextAccounts, nextActiveId) = transform(current)
            prefs[KEY_ACCOUNTS_JSON] = json.encodeToString(nextAccounts)
            prefs[KEY_ACTIVE_ACCOUNT_ID] = nextActiveId
        }
    }

    companion object {
        private val KEY_ACCOUNTS_JSON = stringPreferencesKey("multi_accounts_registry_json")
        private val KEY_ACTIVE_ACCOUNT_ID = stringPreferencesKey("multi_accounts_active_id")
    }
}
