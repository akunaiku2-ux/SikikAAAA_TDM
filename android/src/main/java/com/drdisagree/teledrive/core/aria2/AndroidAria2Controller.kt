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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class AndroidAria2Controller(
    private val context: Context
) : Aria2Controller {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null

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
        ensurePolling()
        task
    }.onFailure { e ->
        SafeLog.e(TAG, "Failed to add Aria2 download", e)
    }

    override suspend fun pause(gid: String) {
        runCatching { Aria2EngineService.activeClient?.pause(gid) }
        _tasks.update { list ->
            list.map { if (it.gid == gid) it.copy(status = Aria2TaskStatus.PAUSED, downloadSpeedBytesPerSec = 0L) else it }
        }
    }

    override suspend fun resume(gid: String) {
        runCatching { Aria2EngineService.activeClient?.unpause(gid) }
        _tasks.update { list ->
            list.map { if (it.gid == gid) it.copy(status = Aria2TaskStatus.ACTIVE) else it }
        }
        ensurePolling()
    }

    override suspend fun remove(gid: String) {
        runCatching { Aria2EngineService.activeClient?.remove(gid) }
        _tasks.update { list -> list.filterNot { it.gid == gid } }
    }

    private fun ensurePolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            while (isActive) {
                val activeTasks = _tasks.value.filter {
                    it.status == Aria2TaskStatus.ACTIVE ||
                        it.status == Aria2TaskStatus.RESOLVING_METADATA ||
                        it.status == Aria2TaskStatus.WAITING
                }
                if (activeTasks.isEmpty()) break
                val client = Aria2EngineService.activeClient
                if (client != null) {
                    activeTasks.forEach { task ->
                        runCatching { client.tellStatus(task.gid) }
                            .onSuccess { obj ->
                                val statusStr = obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                val totalLen = obj["totalLength"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                                    ?: task.totalBytes
                                val completedLen = obj["completedLength"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                                    ?: task.downloadedBytes
                                val speed = obj["downloadSpeed"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                                val errMsg = obj["errorMessage"]?.jsonPrimitive?.contentOrNull
                                    ?.takeIf { it.isNotBlank() }
                                val resolvedPath = obj["files"]?.jsonArray?.firstOrNull()
                                    ?.jsonObject?.get("path")?.jsonPrimitive?.contentOrNull
                                val resolvedName = resolvedPath?.takeIf { it.isNotBlank() }
                                    ?.let { File(it).name }
                                    ?.takeIf { it.isNotBlank() }
                                    ?: task.fileName
                                val mappedStatus = when (statusStr) {
                                    "active" -> Aria2TaskStatus.ACTIVE
                                    "waiting" -> Aria2TaskStatus.WAITING
                                    "paused" -> Aria2TaskStatus.PAUSED
                                    "complete" -> Aria2TaskStatus.COMPLETED
                                    "error" -> Aria2TaskStatus.ERROR
                                    "removed" -> Aria2TaskStatus.REMOVED
                                    else -> task.status
                                }
                                _tasks.update { list ->
                                    list.map { existing ->
                                        if (existing.gid == task.gid) {
                                            existing.copy(
                                                fileName = resolvedName,
                                                totalBytes = totalLen.coerceAtLeast(0L),
                                                downloadedBytes = completedLen.coerceAtLeast(0L),
                                                downloadSpeedBytesPerSec = speed.coerceAtLeast(0L),
                                                status = mappedStatus,
                                                errorMessage = errMsg,
                                                localPath = resolvedPath ?: existing.localPath
                                            )
                                        } else {
                                            existing
                                        }
                                    }
                                }
                            }
                    }
                }
                delay(1500L)
            }
        }
    }

    private suspend fun ensureEngineStarted(): Aria2JsonRpcClient {
        Aria2EngineService.activeClient?.let { existing ->
            if (runCatching { existing.getVersion() }.isSuccess) return existing
        }
        val intent = Intent(context, Aria2EngineService::class.java)
        ContextCompat.startForegroundService(context, intent)
        repeat(40) {
            val client = Aria2EngineService.activeClient
            if (client != null && runCatching { client.getVersion() }.isSuccess) {
                return client
            }
            delay(150L)
        }
        error("Aria2 engine failed to start in time")
    }

    companion object {
        private const val TAG = "AndroidAria2Controller"
    }
}
