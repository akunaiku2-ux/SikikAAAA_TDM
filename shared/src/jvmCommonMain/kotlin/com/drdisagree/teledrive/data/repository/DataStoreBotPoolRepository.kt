package com.drdisagree.teledrive.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.drdisagree.teledrive.core.crypto.CredentialCipher
import com.drdisagree.teledrive.domain.model.BotPoolSettings
import com.drdisagree.teledrive.domain.model.BotWorkerConfig
import com.drdisagree.teledrive.domain.model.BotWorkerStatus
import com.drdisagree.teledrive.domain.repository.BotPoolRepository
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class DataStoreBotPoolRepository(
    private val dataStore: DataStore<Preferences>,
    private val credentialCipher: CredentialCipher,
    private val json: Json = Json { ignoreUnknownKeys = true }
) : BotPoolRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _allBots = MutableStateFlow<List<BotWorkerConfig>>(emptyList())
    private val _settings = MutableStateFlow(BotPoolSettings())
    override val settings: StateFlow<BotPoolSettings> = _settings.asStateFlow()

    init {
        scope.launch {
            dataStore.data.collectLatest { prefs ->
                val raw = prefs[KEY_BOTS_JSON].orEmpty()
                _allBots.value = if (raw.isBlank()) {
                    emptyList()
                } else {
                    runCatching { json.decodeFromString<List<BotWorkerConfig>>(raw) }
                        .getOrDefault(emptyList())
                }
                _settings.value = BotPoolSettings(
                    maxActiveBots = (prefs[KEY_MAX_ACTIVE_BOTS] ?: 2).coerceIn(1, 4),
                    strictBotOnlyMode = prefs[KEY_STRICT_BOT_ONLY] ?: false
                )
            }
        }
    }

    override fun observeBots(accountId: String, chatId: Long): Flow<List<BotWorkerConfig>> =
        _allBots.map { list -> list.filter { it.accountId == accountId && it.chatId == chatId } }

    override suspend fun getBots(accountId: String, chatId: Long): List<BotWorkerConfig> =
        _allBots.value.filter { it.accountId == accountId && it.chatId == chatId }

    override suspend fun addBots(
        accountId: String,
        chatId: Long,
        rawTokens: List<String>
    ): List<BotWorkerConfig> {
        val cleaned = rawTokens
            .map { it.trim() }
            .filter { it.isNotBlank() && it.contains(':') }
            .distinct()
        if (cleaned.isEmpty()) return emptyList()

        val created = cleaned.map { token ->
            val encrypted = Base64.getEncoder().encodeToString(
                credentialCipher.encrypt(token.encodeToByteArray())
            )
            BotWorkerConfig(
                botId = UUID.randomUUID().toString(),
                accountId = accountId,
                chatId = chatId,
                tokenEncrypted = encrypted,
                enabled = true,
                status = BotWorkerStatus.UNVERIFIED
            )
        }
        updateBots { current -> current + created }
        return created
    }

    override suspend fun updateBotStatus(
        botId: String,
        status: BotWorkerStatus,
        username: String?,
        displayName: String?,
        cooldownUntilMs: Long
    ) {
        updateBots { current ->
            current.map { bot ->
                if (bot.botId == botId) {
                    bot.copy(
                        status = status,
                        username = username ?: bot.username,
                        displayName = displayName ?: bot.displayName,
                        cooldownUntilMs = cooldownUntilMs
                    )
                } else {
                    bot
                }
            }
        }
    }

    override suspend fun setBotEnabled(botId: String, enabled: Boolean) {
        updateBots { current ->
            current.map { bot -> if (bot.botId == botId) bot.copy(enabled = enabled) else bot }
        }
    }

    override suspend fun removeBot(botId: String) {
        updateBots { current -> current.filterNot { it.botId == botId } }
    }

    override suspend fun decryptToken(bot: BotWorkerConfig): String {
        val bytes = Base64.getDecoder().decode(bot.tokenEncrypted)
        return credentialCipher.decrypt(bytes).decodeToString()
    }

    override suspend fun updateSettings(settings: BotPoolSettings) {
        dataStore.edit { prefs ->
            prefs[KEY_MAX_ACTIVE_BOTS] = settings.boundedMaxActiveBots
            prefs[KEY_STRICT_BOT_ONLY] = settings.strictBotOnlyMode
        }
    }

    private suspend fun updateBots(transform: (List<BotWorkerConfig>) -> List<BotWorkerConfig>) {
        dataStore.edit { prefs ->
            val raw = prefs[KEY_BOTS_JSON].orEmpty()
            val current = if (raw.isBlank()) {
                emptyList()
            } else {
                runCatching { json.decodeFromString<List<BotWorkerConfig>>(raw) }
                    .getOrDefault(emptyList())
            }
            prefs[KEY_BOTS_JSON] = json.encodeToString(transform(current))
        }
    }

    companion object {
        private val KEY_BOTS_JSON = stringPreferencesKey("bot_pool_workers_json")
        private val KEY_MAX_ACTIVE_BOTS = intPreferencesKey("bot_pool_max_active")
        private val KEY_STRICT_BOT_ONLY = booleanPreferencesKey("bot_pool_strict_only")
    }
}
