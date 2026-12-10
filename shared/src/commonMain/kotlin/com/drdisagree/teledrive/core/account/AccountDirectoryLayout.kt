package com.drdisagree.teledrive.core.account

/**
 * Pure path & identifier layout guaranteeing strict per-account isolation across
 * TDLib directories, Room databases, DataStore preferences, Keystore aliases, and WorkManager jobs.
 */
object AccountDirectoryLayout {

    const val DEFAULT_ACCOUNT_ID = "default"

    fun sanitizeId(accountId: String): String {
        val cleaned = accountId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_")
        require(cleaned.isNotBlank()) { "accountId must not be blank" }
        return cleaned
    }

    fun tdlibRootDir(baseFilesDir: String, accountId: String): String {
        val id = sanitizeId(accountId)
        return "${baseFilesDir.trimEnd('/')}/tdlib/$id"
    }

    fun tdlibDbDir(baseFilesDir: String, accountId: String): String =
        "${tdlibRootDir(baseFilesDir, accountId)}/db"

    fun tdlibFilesDir(baseFilesDir: String, accountId: String): String =
        "${tdlibRootDir(baseFilesDir, accountId)}/files"

    fun botTdlibDir(baseFilesDir: String, accountId: String, botId: String): String {
        val safeBot = sanitizeId(botId)
        return "${tdlibRootDir(baseFilesDir, accountId)}/bots/$safeBot"
    }

    fun roomDbName(accountId: String): String {
        val id = sanitizeId(accountId)
        return if (id == DEFAULT_ACCOUNT_ID) "teledrive.db" else "teledrive_$id.db"
    }

    fun datastoreName(accountId: String): String {
        val id = sanitizeId(accountId)
        return if (id == DEFAULT_ACCOUNT_ID) "settings" else "settings_$id"
    }

    fun keystoreAlias(accountId: String): String {
        val id = sanitizeId(accountId)
        return if (id == DEFAULT_ACCOUNT_ID) "teledrive_master_key" else "teledrive_key_$id"
    }

    fun workName(baseWorkName: String, accountId: String): String {
        val id = sanitizeId(accountId)
        return if (id == DEFAULT_ACCOUNT_ID) baseWorkName else "${baseWorkName}_$id"
    }
}
