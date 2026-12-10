package com.drdisagree.teledrive.core.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AccountDirectoryLayoutTest {

    @Test
    fun `default account preserves legacy db and keystore names`() {
        assertEquals("teledrive.db", AccountDirectoryLayout.roomDbName(AccountDirectoryLayout.DEFAULT_ACCOUNT_ID))
        assertEquals("settings", AccountDirectoryLayout.datastoreName(AccountDirectoryLayout.DEFAULT_ACCOUNT_ID))
        assertEquals("teledrive_master_key", AccountDirectoryLayout.keystoreAlias(AccountDirectoryLayout.DEFAULT_ACCOUNT_ID))
    }

    @Test
    fun `distinct accounts receive strictly isolated directories and identifiers`() {
        val base = "/data/user/0/com.custom.teledrive/files"
        val accA = "acc-alpha"
        val accB = "acc-beta"

        assertNotEquals(
            AccountDirectoryLayout.tdlibDbDir(base, accA),
            AccountDirectoryLayout.tdlibDbDir(base, accB)
        )
        assertNotEquals(
            AccountDirectoryLayout.tdlibFilesDir(base, accA),
            AccountDirectoryLayout.tdlibFilesDir(base, accB)
        )
        assertEquals("$base/tdlib/acc-alpha/db", AccountDirectoryLayout.tdlibDbDir(base, accA))
        assertEquals("$base/tdlib/acc-alpha/files", AccountDirectoryLayout.tdlibFilesDir(base, accA))
        assertEquals("$base/tdlib/acc-alpha/bots/bot1", AccountDirectoryLayout.botTdlibDir(base, accA, "bot1"))
        assertEquals("teledrive_acc-alpha.db", AccountDirectoryLayout.roomDbName(accA))
        assertEquals("settings_acc-alpha", AccountDirectoryLayout.datastoreName(accA))
        assertEquals("teledrive_key_acc-alpha", AccountDirectoryLayout.keystoreAlias(accA))
        assertEquals("backup_acc-alpha", AccountDirectoryLayout.workName("backup", accA))
    }
}
