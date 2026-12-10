package com.drdisagree.teledrive.core.aria2

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.drdisagree.teledrive.core.common.SafeLog
import com.drdisagree.teledrive.domain.model.Aria2DestinationMode
import com.drdisagree.teledrive.domain.model.Aria2SourceType
import com.drdisagree.teledrive.domain.model.Aria2Task
import com.drdisagree.teledrive.domain.model.Aria2TaskStatus
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class AndroidAria2Controller(
    private val context: Context
) : Aria2Controller {

    private val _tasks = MutableStateFlow<List<Aria2Task>>(emptyList())
    override val tasks: StateFlow<List<Aria2Task>> = _tasks.asStateFlow()

    override suspend fun addDownload(
        source: String,
        destinationMode: Aria2DestinationMode,
        encryptUpload: Boolean
    ): Result<Aria2Task> = runCatching {
        val client = ensureEngineStarted()
        val isMagnet = source.startsWith("magnet:", ignoreCase = true)
        val sourceType = if (isMagnet) Aria2SourceType.MAGNET else Aria2SourceType.HTTP

        val preflight = if (!isMagnet) {
            runCatching { HttpPreflightResolver.resolve(source) }.getOrNull()
        } else {
            null
        }

        val stagingDir = File(context.filesDir, "aria2_staging").apply { mkdirs() }
        val expectedSize = preflight?.contentLengthBytes ?: 0L
        if (expectedSize > 0L && !DiskSpaceGuard.hasSufficientSpace(stagingDir, expectedSize)) {
            error("Insufficient storage space (need at least 1.25x file size)")
        }

        val options = buildMap {
            if (preflight?.fileName != null) {
                put("out", preflight.fileName)
            }
        }
        val gid = client.addUri(listOf(preflight?.finalUrl ?: source), options)
        val task = Aria2Task(
            gid = gid,
            source = source,
            sourceType = sourceType,
            fileName = preflight?.fileName ?: if (isMagnet) "Resolving magnet metadata..." else "download",
            totalBytes = expectedSize.coerceAtLeast(0L),
            status = if (isMagnet) Aria2TaskStatus.RESOLVING_METADATA else Aria2TaskStatus.ACTIVE,
            destinationMode = destinationMode,
            encryptUpload = encryptUpload,
            createdAt = System.currentTimeMillis()
        )
        _tasks.update { listOf(task) + it.filterNot { existing -> existing.gid == gid } }
        task
    }.onFailure { e ->
        SafeLog.e(TAG, "Failed to add Aria2 download", e)
    }

    override suspend fun pause(gid: String) {
        runCatching { Aria2EngineService.activeClient?.pause(gid) }
        _tasks.update { list ->
            list.map { if (it.gid == gid) it.copy(status = Aria2TaskStatus.PAUSED) else it }
        }
    }

    override suspend fun resume(gid: String) {
        runCatching { Aria2EngineService.activeClient?.unpause(gid) }
        _tasks.update { list ->
            list.map { if (it.gid == gid) it.copy(status = Aria2TaskStatus.ACTIVE) else it }
        }
    }

    override suspend fun remove(gid: String) {
        runCatching { Aria2EngineService.activeClient?.remove(gid) }
        _tasks.update { list -> list.filterNot { it.gid == gid } }
    }

    private suspend fun ensureEngineStarted(): Aria2JsonRpcClient {
        Aria2EngineService.activeClient?.let { return it }
        val intent = Intent(context, Aria2EngineService::class.java)
        ContextCompat.startForegroundService(context, intent)
        repeat(30) {
            Aria2EngineService.activeClient?.let { return it }
            delay(150L)
        }
        error("Aria2 engine failed to start in time")
    }

    companion object {
        private const val TAG = "AndroidAria2Controller"
    }
}
