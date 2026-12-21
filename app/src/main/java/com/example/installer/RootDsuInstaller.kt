package com.example.installer

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import com.topjohnwu.superuser.ipc.RootService
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * High-level controller for the built-in Root installer (`IDynamicSystemService` over `SharedMemory`).
 * Strictly Android 11+ (API 30+); guarantees automatic `abort()` and `remove()` cleanup on any failure.
 */
object RootDsuInstaller {

    data class RootInstallResult(
        val success: Boolean,
        val errorMessage: String? = null
    )

    suspend fun installRawImage(
        context: Context,
        rawSystemFile: File,
        systemSizeBytes: Long,
        userdataSizeBytes: Long,
        slotName: String = "dsu",
        onLog: (String) -> Unit,
        onStage: (phase: String, fraction: Float, bytes: Long) -> Unit
    ): RootInstallResult = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return@withContext RootInstallResult(
                success = false,
                errorMessage = "Built-in IDynamicSystemService installer requires Android 11+ (API 30). Disable it to use the system DSU installer."
            )
        }

        val binder = try {
            bindRootService(context)
        } catch (e: Exception) {
            return@withContext RootInstallResult(
                success = false,
                errorMessage = "Failed to bind DsuRootService: ${e.message}"
            )
        }

        val connBinder = binder.first
        val connection = binder.second
        var started = false

        try {
            onLog("Bound DsuRootService (UID 0). Starting DSU installation session…")
            onStage("CREATING_PARTITION", 0.05f, 0L)

            val startOk = transactBool(connBinder, DsuRootService.TX_START_INSTALLATION) {
                it.writeString(slotName)
            }
            if (!startOk) {
                return@withContext RootInstallResult(false, "IDynamicSystemService.startInstallation() returned false. Run gsi_tool wipe first.")
            }
            started = true

            onLog("Creating userdata partition (${userdataSizeBytes} B)…")
            onStage("CREATING_USERDATA", 0.12f, 0L)
            val dataOk = transactBool(connBinder, DsuRootService.TX_CREATE_PARTITION) {
                it.writeString("userdata")
                it.writeLong(userdataSizeBytes)
                it.writeInt(0) // readOnly = false
            }
            if (!dataOk) {
                throw IllegalStateException("createPartition('userdata', $userdataSizeBytes) failed (check storage allocation limit).")
            }
            transactBool(connBinder, DsuRootService.TX_CLOSE_PARTITION) {}

            onLog("Creating system partition ($systemSizeBytes B)…")
            onStage("CREATING_PARTITION", 0.18f, 0L)
            val sysOk = transactBool(connBinder, DsuRootService.TX_CREATE_PARTITION) {
                it.writeString("system")
                it.writeLong(systemSizeBytes)
                it.writeInt(1) // readOnly = true
            }
            if (!sysOk) {
                throw IllegalStateException("createPartition('system', $systemSizeBytes) failed.")
            }

            onLog("Streaming raw system image via SharedMemory…")
            var streamErr: String? = null
            val pollJob = kotlinx.coroutines.coroutineScope {
                var finished = false
                val watcher = launch {
                    while (!finished) {
                        val b = try {
                            transactLong(connBinder, DsuRootService.TX_GET_BYTES_STREAMED) {}
                        } catch (_: Exception) {
                            0L
                        }
                        val frac = if (systemSizeBytes > 0L) (0.20f + 0.72f * (b.toFloat() / systemSizeBytes)).coerceIn(0.20f, 0.92f) else 0.5f
                        onStage("STREAMING_SYSTEM", frac, b)
                        delay(250L)
                    }
                }
                try {
                    streamErr = transactString(connBinder, DsuRootService.TX_STREAM_FILE) {
                        it.writeString(rawSystemFile.absolutePath)
                        it.writeLong(systemSizeBytes)
                    }
                } finally {
                    finished = true
                    watcher.cancel()
                }
            }
            if (!streamErr.isNullOrBlank()) {
                throw IllegalStateException(streamErr)
            }

            onStage("FINALIZING", 0.95f, systemSizeBytes)
            onLog("Closing system partition and finishing installation…")
            if (!transactBool(connBinder, DsuRootService.TX_CLOSE_PARTITION) {}) {
                throw IllegalStateException("closePartition('system') failed")
            }
            if (!transactBool(connBinder, DsuRootService.TX_FINISH_INSTALLATION) {}) {
                throw IllegalStateException("finishInstallation() failed")
            }
            transactBool(connBinder, DsuRootService.TX_SET_ENABLE) {
                it.writeInt(1) // enable = true
                it.writeInt(1) // oneShot = true (safe default)
            }

            onStage("COMPLETED", 1f, systemSizeBytes)
            onLog("Built-in DSU installation finished (one-shot boot enabled).")
            RootInstallResult(true)
        } catch (t: Throwable) {
            onLog("ERROR: ${t.message}. Automatically aborting and cleaning up DSU…")
            if (started) {
                try {
                    transactBool(connBinder, DsuRootService.TX_ABORT) {}
                } catch (_: Exception) {}
                try {
                    transactBool(connBinder, DsuRootService.TX_REMOVE) {}
                } catch (_: Exception) {}
                onLog("Cleanup calls (abort + remove) dispatched.")
            }
            RootInstallResult(false, t.message ?: "Root DSU installation failed")
        } finally {
            try {
                withContext(Dispatchers.Main) {
                    RootService.unbind(connection)
                }
            } catch (_: Exception) {}
        }
    }

    private suspend fun bindRootService(context: Context): Pair<IBinder, ServiceConnection> =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val intent = Intent(context, DsuRootService::class.java)
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        if (service != null && cont.isActive) {
                            cont.resume(service to this)
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException("DsuRootService disconnected"))
                        }
                    }
                }
                RootService.bind(intent, conn)
                cont.invokeOnCancellation {
                    try { RootService.unbind(conn) } catch (_: Exception) {}
                }
            }
        }

    private fun transactBool(binder: IBinder, code: Int, write: (Parcel) -> Unit): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DsuRootService.DESCRIPTOR)
            write(data)
            binder.transact(code, data, reply, 0)
            reply.readException()
            reply.readInt() == 1
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactLong(binder: IBinder, code: Int, write: (Parcel) -> Unit): Long {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DsuRootService.DESCRIPTOR)
            write(data)
            binder.transact(code, data, reply, 0)
            reply.readException()
            reply.readLong()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactString(binder: IBinder, code: Int, write: (Parcel) -> Unit): String? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DsuRootService.DESCRIPTOR)
            write(data)
            binder.transact(code, data, reply, 0)
            reply.readException()
            reply.readString()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
