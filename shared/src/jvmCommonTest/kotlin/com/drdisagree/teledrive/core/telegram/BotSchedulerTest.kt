package com.drdisagree.teledrive.core.telegram

import com.drdisagree.teledrive.domain.model.BotWorkerConfig
import com.drdisagree.teledrive.domain.model.BotWorkerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotSchedulerTest {

    private fun bot(id: String, status: BotWorkerStatus = BotWorkerStatus.ADMIN_READY) =
        BotWorkerConfig(
            botId = id,
            accountId = "acc1",
            chatId = -100123L,
            tokenEncrypted = "enc_$id",
            username = "bot_$id",
            enabled = true,
            status = status
        )

    @Test
    fun `round robin distributes across healthy admin bots`() {
        var now = 1_000L
        val scheduler = BotScheduler { now }
        val bots = listOf(bot("b1"), bot("b2"), bot("b3"))

        val first = scheduler.selectBot(bots, maxActiveBots = 3)
        val second = scheduler.selectBot(bots, maxActiveBots = 3)
        val third = scheduler.selectBot(bots, maxActiveBots = 3)

        assertNotNull(first)
        assertNotNull(second)
        assertNotNull(third)
        assertEquals(setOf("b1", "b2", "b3"), setOf(first!!.botId, second!!.botId, third!!.botId))
    }

    @Test
    fun `flood wait puts bot in cooldown and fails over immediately`() {
        var now = 10_000L
        val scheduler = BotScheduler { now }
        val bots = listOf(bot("b1"), bot("b2"))

        val chosen = scheduler.selectBot(bots, maxActiveBots = 2)!!
        scheduler.recordFloodWait(chosen.botId, retryAfterSeconds = 30)

        val failover = scheduler.selectBot(bots, maxActiveBots = 2)
        assertNotNull(failover)
        assertTrue(failover!!.botId != chosen.botId)
        assertEquals(30L, scheduler.remainingCooldownSeconds(chosen.botId))

        // After cooldown expires, bot is eligible again
        now += 31_000L
        assertEquals(0L, scheduler.remainingCooldownSeconds(chosen.botId))
    }

    @Test
    fun `parses flood wait seconds from TDLib error strings`() {
        assertEquals(42L, BotScheduler.parseFloodWaitSeconds("Too Many Requests: retry after 42"))
        assertEquals(15L, BotScheduler.parseFloodWaitSeconds("FLOOD_WAIT_15"))
        assertNull(BotScheduler.parseFloodWaitSeconds("CHAT_ADMIN_REQUIRED"))
    }

    @Test
    fun `strict bot only mode controls user session fallback`() {
        val scheduler = BotScheduler()
        assertTrue(scheduler.shouldFallbackToUser(selectedBot = null, strictBotOnlyMode = false))
        assertFalse(scheduler.shouldFallbackToUser(selectedBot = null, strictBotOnlyMode = true))
        assertFalse(scheduler.shouldFallbackToUser(selectedBot = bot("b1"), strictBotOnlyMode = false))
    }
}
