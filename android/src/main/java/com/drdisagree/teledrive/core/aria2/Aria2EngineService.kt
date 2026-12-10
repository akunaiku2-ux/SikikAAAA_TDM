package com.drdisagree.teledrive.core.aria2

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.drdisagree.teledrive.R
import com.drdisagree.teledrive.core.common.SafeLog
import java.io.File
import java.net.ServerSocket
import java.security.SecureRandom
import java.util.Base64

/**
 * ForegroundService hosting native arm64-v8a libaria2c.so bound strictly to 127.0.0.1
 * with an ephemeral port and per-session random --rpc-secret.
 */
class Aria2EngineService : Service() {

    private var process: Process? = null
    private var rpcClient: Aria2JsonRpcClient? = null
    private var rpcPort: Int = 0
    private var rpcSecret: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotification()
        if (process?.isAlive != true) {
            startAria2Daemon()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopAria2Daemon()
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Aria2 Download Engine",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("TeleDrive Aria2 Engine")
            .setContentText("Download engine active")
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startAria2Daemon() {
        val binary = File(applicationInfo.nativeLibraryDir, "libaria2c.so")
        if (!binary.exists() || !binary.canExecute()) {
            SafeLog.e(TAG, "libaria2c.so not found or not executable at ${binary.absolutePath}")
            return
        }
        val downloadDir = File(filesDir, "aria2_staging").apply { mkdirs() }
        val dhtFile = File(filesDir, "aria2/dht.dat").apply { parentFile?.mkdirs() }
        rpcPort = findEphemeralPort()
        rpcSecret = generateSecret()

        val cmd = listOf(
            binary.absolutePath,
            "--enable-rpc=true",
            "--rpc-listen-all=false",
            "--rpc-listen-port=$rpcPort",
            "--rpc-secret=$rpcSecret",
            "--dir=${downloadDir.absolutePath}",
            "--enable-dht=true",
            "--dht-file-path=${dhtFile.absolutePath}",
            "--bt-enable-lpd=true",
            "--enable-peer-exchange=true",
            "--bt-save-metadata=true",
            "--follow-torrent=true",
            "--seed-time=0",
            "--bt-tracker=$CURATED_TRACKERS",
            "--max-connection-per-server=8",
            "--split=8",
            "--min-split-size=4M",
            "--continue=true",
            "--auto-file-renaming=true",
            "--check-certificate=false"
        )

        runCatching {
            val builder = ProcessBuilder(cmd).redirectErrorStream(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.redirectOutput(ProcessBuilder.Redirect.DISCARD)
            }
            val started = builder.start()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                Thread {
                    runCatching {
                        started.inputStream.use { stream ->
                            val buf = ByteArray(4096)
                            while (stream.read(buf) != -1) {
                                // Drain to prevent OS pipe buffer deadlock
                            }
                        }
                    }
                }.apply {
                    isDaemon = true
                    name = "aria2-stdout-drain"
                    start()
                }
            }
            process = started
            rpcClient = Aria2JsonRpcClient(rpcPort, rpcSecret)
            activeClient = rpcClient
            SafeLog.d(TAG, "Started aria2c daemon on 127.0.0.1:$rpcPort")
        }.onFailure { e ->
            SafeLog.e(TAG, "Failed to start aria2c daemon", e)
        }
    }

    private fun stopAria2Daemon() {
        activeClient = null
        rpcClient = null
        process?.let { proc ->
            runCatching { proc.destroy() }
            runCatching { if (proc.isAlive) proc.destroyForcibly() }
        }
        process = null
    }

    private fun findEphemeralPort(): Int = ServerSocket(0).use { it.localPort }

    private fun generateSecret(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    companion object {
        private const val TAG = "Aria2EngineService"
        private const val CHANNEL_ID = "teledrive_aria2_engine"
        private const val NOTIFICATION_ID = 4201

        @Volatile
        var activeClient: Aria2JsonRpcClient? = null
            private set

        private val CURATED_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "udp://tracker.moeking.me:6969/announce"
        ).joinToString(",")
    }
}
