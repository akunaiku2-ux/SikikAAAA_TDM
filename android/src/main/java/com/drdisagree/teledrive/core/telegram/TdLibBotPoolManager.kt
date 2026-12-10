package com.drdisagree.teledrive.core.telegram

import android.content.Context
import android.os.Build
import com.drdisagree.teledrive.BuildConfig
import com.drdisagree.teledrive.core.account.AccountDirectoryLayout
import com.drdisagree.teledrive.core.common.SafeLog
import com.drdisagree.teledrive.domain.model.BotVerificationResult
import com.drdisagree.teledrive.domain.model.BotWorkerConfig
import com.drdisagree.teledrive.domain.model.BotWorkerStatus
import com.drdisagree.teledrive.domain.repository.BotPoolRepository
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

/**
 * Channel Admin Multi-Bot Pool powered purely by TDLib MTProto (2 GB per message).
 * Lives strictly inside core/telegram; no TDLib types ever leave this package.
 */
class TdLibBotPoolManager(
    private val context: Context,
    private val botPoolRepository: BotPoolRepository,
    private val scheduler: BotScheduler = BotScheduler()
) : BotPoolClient {

    private data class BotSession(
        val botId: String,
        val client: Client,
        val readyDeferred: CompletableDeferred<Unit>,
        @Volatile var lastUsedMs: Long = System.currentTimeMillis()
    )

    private val sessions = ConcurrentHashMap<String, BotSession>()
    private val poolMutex = Mutex()

    override suspend fun verifyBot(
        accountId: String,
        chatId: Long,
        botId: String,
        botToken: String,
        credentials: TelegramCredentials
    ): BotVerificationResult {
        return try {
            val session = getOrStartBotSession(accountId, botId, botToken, credentials)
            withTimeout(AUTH_TIMEOUT_MS) { session.readyDeferred.await() }
            val me = sendTd<TdApi.User>(session.client, TdApi.GetMe())
            val username = me.usernames?.activeUsernames?.firstOrNull()
            val displayName = listOfNotNull(me.firstName, me.lastName)
                .joinToString(" ")
                .trim()

            val status = try {
                val member = sendTd<TdApi.ChatMember>(
                    session.client,
                    TdApi.GetChatMember(chatId, TdApi.MessageSenderUser(me.id))
                )
                when (member.status) {
                    is TdApi.ChatMemberStatusAdministrator,
                    is TdApi.ChatMemberStatusCreator -> BotWorkerStatus.ADMIN_READY
                    is TdApi.ChatMemberStatusLeft,
                    is TdApi.ChatMemberStatusBanned -> BotWorkerStatus.NOT_IN_CHANNEL
                    else -> BotWorkerStatus.MISSING_ADMIN_RIGHTS
                }
            } catch (e: Exception) {
                SafeLog.w(TAG, "Bot chat member check failed for $botId: ${e.message}")
                BotWorkerStatus.NOT_IN_CHANNEL
            }

            botPoolRepository.updateBotStatus(
                botId = botId,
                status = status,
                username = username,
                displayName = displayName
            )
            BotVerificationResult(
                status = status,
                botUserId = me.id,
                username = username,
                displayName = displayName
            )
        } catch (e: Exception) {
            SafeLog.e(TAG, "Bot verification failed for $botId", e)
            botPoolRepository.updateBotStatus(botId = botId, status = BotWorkerStatus.INVALID_TOKEN)
            BotVerificationResult(
                status = BotWorkerStatus.INVALID_TOKEN,
                errorMessage = e.message
            )
        }
    }

    override fun uploadDocumentWithBot(
        accountId: String,
        chatId: Long,
        localPath: String,
        fileName: String,
        mimeType: String,
        caption: String,
        thumbnailPath: String?
    ): Flow<TelegramUploadEvent> = channelFlow {
        val candidates = botPoolRepository.getBots(accountId, chatId)
        val settings = botPoolRepository.settings.value
        val tried = mutableSetOf<String>()
        var lastError: Throwable? = null

        while (true) {
            val bot = scheduler.selectBot(
                candidates = candidates,
                maxActiveBots = settings.boundedMaxActiveBots,
                excludeBotIds = tried
            ) ?: break
            tried += bot.botId
            try {
                val session = sessions[bot.botId]
                    ?: error("Bot ${bot.label} session not initialized; verify bot first")
                session.lastUsedMs = System.currentTimeMillis()
                val inputFile = TdApi.InputFileLocal(localPath)
                val formattedCaption = TdApi.FormattedText(caption, emptyArray())
                val thumb = thumbnailPath?.let { TdApi.InputThumbnail(TdApi.InputFileLocal(it), 0, 0) }
                val content = TdApi.InputMessageDocument(inputFile, thumb, true, formattedCaption)
                val sent = sendTd<TdApi.Message>(
                    session.client,
                    TdApi.SendMessage(chatId, null, null, null, null, content)
                )
                val doc = (sent.content as? TdApi.MessageDocument)?.document
                val remoteId = doc?.document?.remote?.id.orEmpty()
                val remoteUniqueId = doc?.document?.remote?.uniqueId.orEmpty()
                val size = doc?.document?.size ?: File(localPath).length()
                trySend(
                    TelegramUploadEvent.Completed(
                        RemoteDocument(
                            chatId = chatId,
                            messageId = sent.id,
                            remoteFileId = remoteId,
                            uniqueFileId = remoteUniqueId,
                            fileName = fileName,
                            mimeType = mimeType,
                            sizeBytes = size,
                            caption = caption,
                            dateSeconds = sent.date
                        )
                    )
                )
                scheduler.releaseBot(bot.botId)
                return@channelFlow
            } catch (e: Exception) {
                lastError = e
                val retryAfter = BotScheduler.parseFloodWaitSeconds(e.message)
                if (retryAfter != null) {
                    scheduler.recordFloodWait(bot.botId, retryAfter)
                    botPoolRepository.updateBotStatus(
                        botId = bot.botId,
                        status = BotWorkerStatus.COOLDOWN,
                        cooldownUntilMs = System.currentTimeMillis() + retryAfter * 1000L
                    )
                    SafeLog.w(TAG, "Bot ${bot.label} hit FLOOD_WAIT ${retryAfter}s, failing over")
                } else {
                    scheduler.releaseBot(bot.botId)
                }
            }
        }
        throw lastError ?: IllegalStateException("No healthy channel admin bots available")
    }

    override fun downloadDocumentWithBot(
        accountId: String,
        chatId: Long,
        messageId: Long
    ): Flow<TelegramDownloadEvent> = channelFlow {
        val candidates = botPoolRepository.getBots(accountId, chatId)
        val settings = botPoolRepository.settings.value
        val tried = mutableSetOf<String>()
        var lastError: Throwable? = null

        while (true) {
            val bot = scheduler.selectBot(
                candidates = candidates,
                maxActiveBots = settings.boundedMaxActiveBots,
                excludeBotIds = tried
            ) ?: break
            tried += bot.botId
            try {
                val session = sessions[bot.botId]
                    ?: error("Bot ${bot.label} session not initialized")
                session.lastUsedMs = System.currentTimeMillis()
                // Resolve session-local File.id via GetMessage(chatId, messageId)
                val message = sendTd<TdApi.Message>(session.client, TdApi.GetMessage(chatId, messageId))
                val doc = (message.content as? TdApi.MessageDocument)?.document
                    ?: error("Message $messageId does not contain a document")
                val downloaded = sendTd<TdApi.File>(
                    session.client,
                    TdApi.DownloadFile(doc.document.id, 32, 0L, 0L, true)
                )
                trySend(
                    TelegramDownloadEvent.Completed(
                        localPath = downloaded.local.path,
                        sizeBytes = downloaded.size
                    )
                )
                scheduler.releaseBot(bot.botId)
                return@channelFlow
            } catch (e: Exception) {
                lastError = e
                val retryAfter = BotScheduler.parseFloodWaitSeconds(e.message)
                if (retryAfter != null) {
                    scheduler.recordFloodWait(bot.botId, retryAfter)
                } else {
                    scheduler.releaseBot(bot.botId)
                }
            }
        }
        throw lastError ?: IllegalStateException("No healthy channel admin bots available for download")
    }

    override suspend fun downloadFileRangeWithBot(
        accountId: String,
        chatId: Long,
        messageId: Long,
        offset: Long,
        limit: Long
    ): ByteArray {
        val candidates = botPoolRepository.getBots(accountId, chatId)
        val settings = botPoolRepository.settings.value
        val bot = scheduler.selectBot(candidates, settings.boundedMaxActiveBots)
            ?: error("No healthy channel admin bots available for streaming")
        try {
            val session = sessions[bot.botId]
                ?: error("Bot ${bot.label} session not initialized")
            session.lastUsedMs = System.currentTimeMillis()
            val message = sendTd<TdApi.Message>(session.client, TdApi.GetMessage(chatId, messageId))
            val doc = (message.content as? TdApi.MessageDocument)?.document
                ?: error("Message $messageId does not contain a document")
            sendTd<TdApi.File>(
                session.client,
                TdApi.DownloadFile(doc.document.id, 32, offset, limit, true)
            )
            val part = sendTd<TdApi.FilePart>(
                session.client,
                TdApi.ReadFilePart(doc.document.id, offset, limit)
            )
            return part.data
        } catch (e: Exception) {
            val retryAfter = BotScheduler.parseFloodWaitSeconds(e.message)
            if (retryAfter != null) {
                scheduler.recordFloodWait(bot.botId, retryAfter)
            }
            throw e
        } finally {
            scheduler.releaseBot(bot.botId)
        }
    }

    override suspend fun shutdownIdleBots() {
        poolMutex.withLock {
            val now = System.currentTimeMillis()
            val idle = sessions.values.filter { now - it.lastUsedMs > IDLE_TIMEOUT_MS }
            idle.forEach { session ->
                runCatching { session.client.send(TdApi.Close()) { } }
                sessions.remove(session.botId)
            }
        }
    }

    private suspend fun getOrStartBotSession(
        accountId: String,
        botId: String,
        botToken: String,
        credentials: TelegramCredentials
    ): BotSession = poolMutex.withLock {
        sessions[botId]?.let {
            it.lastUsedMs = System.currentTimeMillis()
            return it
        }
        val maxActive = botPoolRepository.settings.value.boundedMaxActiveBots
        if (sessions.size >= maxActive) {
            val oldest = sessions.values.minByOrNull { it.lastUsedMs }
            if (oldest != null) {
                runCatching { oldest.client.send(TdApi.Close()) { } }
                sessions.remove(oldest.botId)
            }
        }

        val ready = CompletableDeferred<Unit>()
        val botRoot = AccountDirectoryLayout.botTdlibDir(context.filesDir.absolutePath, accountId, botId)
        File(botRoot, "db").mkdirs()
        File(botRoot, "files").mkdirs()

        lateinit var clientRef: Client
        clientRef = Client.create(
            { update ->
                if (update is TdApi.UpdateAuthorizationState) {
                    when (update.authorizationState) {
                        is TdApi.AuthorizationStateWaitTdlibParameters -> {
                            val params = TdApi.SetTdlibParameters().apply {
                                useTestDc = false
                                databaseDirectory = "$botRoot/db"
                                filesDirectory = "$botRoot/files"
                                databaseEncryptionKey = ByteArray(0)
                                useFileDatabase = true
                                useChatInfoDatabase = true
                                useMessageDatabase = false
                                useSecretChats = false
                                apiId = credentials.apiId
                                apiHash = credentials.apiHash
                                systemLanguageCode = Locale.getDefault().language.ifBlank { "en" }
                                deviceModel = Build.MODEL
                                systemVersion = Build.VERSION.RELEASE
                                applicationVersion = BuildConfig.VERSION_NAME
                            }
                            clientRef.send(params) { }
                        }
                        is TdApi.AuthorizationStateWaitPhoneNumber -> {
                            clientRef.send(TdApi.CheckAuthenticationBotToken(botToken)) { res ->
                                if (res is TdApi.Error && !ready.isCompleted) {
                                    ready.completeExceptionally(
                                        IllegalStateException("Bot auth error ${res.code}: ${res.message}")
                                    )
                                }
                            }
                        }
                        is TdApi.AuthorizationStateReady -> {
                            if (!ready.isCompleted) ready.complete(Unit)
                        }
                        is TdApi.AuthorizationStateClosed -> {
                            if (!ready.isCompleted) {
                                ready.completeExceptionally(IllegalStateException("Bot client closed"))
                            }
                        }
                        else -> Unit
                    }
                }
            },
            { e -> SafeLog.e(TAG, "Bot update error ($botId)", e) },
            { e -> SafeLog.e(TAG, "Bot TDLib error ($botId)", e) }
        )

        val session = BotSession(botId = botId, client = clientRef, readyDeferred = ready)
        sessions[botId] = session
        session
    }

    private suspend inline fun <reified T : TdApi.Object> sendTd(
        client: Client,
        function: TdApi.Function<*>
    ): T = suspendCancellableCoroutine { cont ->
        client.send(function) { obj ->
            if (!cont.isActive) return@send
            when (obj) {
                is T -> cont.resume(obj)
                is TdApi.Error -> cont.resumeWithException(
                    IllegalStateException("TDLib error ${obj.code}: ${obj.message}")
                )
                else -> cont.resumeWithException(
                    IllegalStateException("Unexpected TDLib response: ${obj::class.simpleName}")
                )
            }
        }
    }

    companion object {
        private const val TAG = "TdLibBotPoolManager"
        private const val AUTH_TIMEOUT_MS = 30_000L
        private const val IDLE_TIMEOUT_MS = 5 * 60_000L
    }
}
