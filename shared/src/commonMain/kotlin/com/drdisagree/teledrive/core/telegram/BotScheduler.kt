package com.drdisagree.teledrive.core.telegram

import com.drdisagree.teledrive.domain.model.BotWorkerConfig
import com.drdisagree.teledrive.domain.model.BotWorkerStatus

/**
 * Pure Kotlin scheduler for Channel Admin Multi-Bot Pool.
 * Assigns transfers/chunks using least-loaded + round-robin across healthy ADMIN_READY bots,
 * enforces bounded active bot concurrency (1..4), and handles instant FLOOD_WAIT 429 failover.
 */
class BotScheduler(
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val inFlightCounts = mutableMapOf<String, Int>()
    private val cooldownUntilMs = mutableMapOf<String, Long>()
    private var roundRobinCursor = 0

    @Synchronized
    fun selectBot(
        candidates: List<BotWorkerConfig>,
        maxActiveBots: Int = 2,
        excludeBotIds: Set<String> = emptySet()
    ): BotWorkerConfig? {
        val now = nowMsProvider()
        val limit = maxActiveBots.coerceIn(1, 4)
        val healthy = candidates.filter { bot ->
            bot.enabled &&
                bot.botId !in excludeBotIds &&
                (bot.status == BotWorkerStatus.ADMIN_READY || bot.status == BotWorkerStatus.COOLDOWN) &&
                !isInCooldownLocked(bot, now)
        }
        if (healthy.isEmpty()) return null

        // Respect bounded active pool: prefer already-active bots if we're at the concurrency cap
        val activeIds = inFlightCounts.filterValues { it > 0 }.keys
        val pool = if (activeIds.size >= limit) {
            healthy.filter { it.botId in activeIds }.ifEmpty { healthy.take(limit) }
        } else {
            healthy
        }

        val minLoad = pool.minOf { inFlightCounts[it.botId] ?: 0 }
        val leastLoaded = pool.filter { (inFlightCounts[it.botId] ?: 0) == minLoad }
        val index = Math.floorMod(roundRobinCursor++, leastLoaded.size)
        val chosen = leastLoaded[index]
        inFlightCounts[chosen.botId] = (inFlightCounts[chosen.botId] ?: 0) + 1
        return chosen
    }

    @Synchronized
    fun releaseBot(botId: String) {
        val current = inFlightCounts[botId] ?: return
        if (current <= 1) {
            inFlightCounts.remove(botId)
        } else {
            inFlightCounts[botId] = current - 1
        }
    }

    @Synchronized
    fun recordFloodWait(botId: String, retryAfterSeconds: Long) {
        val safeSeconds = retryAfterSeconds.coerceAtLeast(1L)
        cooldownUntilMs[botId] = nowMsProvider() + safeSeconds * 1000L
        releaseBot(botId)
    }

    @Synchronized
    fun remainingCooldownSeconds(botId: String): Long {
        val until = cooldownUntilMs[botId] ?: return 0L
        val remaining = (until - nowMsProvider()) / 1000L
        return remaining.coerceAtLeast(0L)
    }

    @Synchronized
    fun activeBotCount(): Int = inFlightCounts.count { it.value > 0 }

    fun shouldFallbackToUser(selectedBot: BotWorkerConfig?, strictBotOnlyMode: Boolean): Boolean =
        selectedBot == null && !strictBotOnlyMode

    private fun isInCooldownLocked(bot: BotWorkerConfig, now: Long): Boolean {
        val runtimeCooldown = cooldownUntilMs[bot.botId] ?: 0L
        val effective = maxOf(runtimeCooldown, bot.cooldownUntilMs)
        return effective > now
    }

    companion object {
        private val FLOOD_WAIT_REGEX =
            Regex("""(?:FLOOD_WAIT_|retry after\s+)(\d+)""", RegexOption.IGNORE_CASE)

        fun parseFloodWaitSeconds(errorMessage: String?): Long? {
            if (errorMessage.isNullOrBlank()) return null
            return FLOOD_WAIT_REGEX.find(errorMessage)?.groupValues?.getOrNull(1)?.toLongOrNull()
        }
    }
}
