package com.drdisagree.teledrive.core.aria2

import android.os.StatFs
import java.io.File

/**
 * Guards against disk-full stalls on large >2 GB downloads/splits (Issue #165)
 * by checking available space >= requiredBytes * 1.25 before starting.
 */
object DiskSpaceGuard {

    const val SAFETY_FACTOR = 1.25

    fun hasSufficientSpace(directory: File, requiredBytes: Long): Boolean {
        if (requiredBytes <= 0L) return true
        val target = if (directory.exists()) directory else directory.parentFile ?: return true
        val stat = StatFs(target.absolutePath)
        val available = stat.availableBytes
        val needed = (requiredBytes * SAFETY_FACTOR).toLong()
        return available >= needed
    }
}
