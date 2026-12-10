package com.drdisagree.teledrive.core.aria2

import com.drdisagree.teledrive.domain.model.Aria2DestinationMode
import com.drdisagree.teledrive.domain.model.Aria2Task
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface Aria2Controller {
    val tasks: StateFlow<List<Aria2Task>>

    suspend fun addDownload(
        source: String,
        destinationMode: Aria2DestinationMode = Aria2DestinationMode.SAVE_LOCAL,
        encryptUpload: Boolean = false
    ): Result<Aria2Task>

    suspend fun pause(gid: String)

    suspend fun resume(gid: String)

    suspend fun remove(gid: String)
}

/** Fallback no-op controller for platforms without bundled native aria2c (e.g. Desktop). */
class NoOpAria2Controller : Aria2Controller {
    private val _tasks = MutableStateFlow<List<Aria2Task>>(emptyList())
    override val tasks: StateFlow<List<Aria2Task>> = _tasks.asStateFlow()

    override suspend fun addDownload(
        source: String,
        destinationMode: Aria2DestinationMode,
        encryptUpload: Boolean
    ): Result<Aria2Task> = Result.failure(UnsupportedOperationException("Aria2 is only available on Android"))

    override suspend fun pause(gid: String) = Unit
    override suspend fun resume(gid: String) = Unit
    override suspend fun remove(gid: String) = Unit
}
