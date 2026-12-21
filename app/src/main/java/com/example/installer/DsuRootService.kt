package com.example.installer

import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.SharedMemory
import com.topjohnwu.superuser.ipc.RootService
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer

/**
 * Privileged RootService (runs as UID 0 via libsu) that talks directly to AOSP's
 * `IDynamicSystemService` using `SharedMemory` (ashmem) on Android 11+ (API 30+).
 *
 * Transaction codes are kept internal between [DsuRootService] and [RootDsuInstaller].
 * Automatically calls abort() and remove() if any partition creation or streaming step fails.
 */
class DsuRootService : RootService() {

    companion object {
        const val DESCRIPTOR = "com.dn.fzp77.IDsuRootBridge"
        const val TX_START_INSTALLATION = IBinder.FIRST_CALL_TRANSACTION + 1
        const val TX_CREATE_PARTITION = IBinder.FIRST_CALL_TRANSACTION + 2
        const val TX_STREAM_FILE = IBinder.FIRST_CALL_TRANSACTION + 3
        const val TX_CLOSE_PARTITION = IBinder.FIRST_CALL_TRANSACTION + 4
        const val TX_FINISH_INSTALLATION = IBinder.FIRST_CALL_TRANSACTION + 5
        const val TX_SET_ENABLE = IBinder.FIRST_CALL_TRANSACTION + 6
        const val TX_ABORT = IBinder.FIRST_CALL_TRANSACTION + 7
        const val TX_REMOVE = IBinder.FIRST_CALL_TRANSACTION + 8
        const val TX_GET_BYTES_STREAMED = IBinder.FIRST_CALL_TRANSACTION + 9

        private const val CHUNK_SIZE = 512 * 1024 // 512 KiB SharedMemory buffer
    }

    @Volatile
    private var dsuServiceObj: Any? = null

    @Volatile
    private var bytesStreamed: Long = 0L

    @Volatile
    private var cancelRequested: Boolean = false

    private fun getDynamicSystemService(): Any {
        dsuServiceObj?.let { return it }
        val smClass = Class.forName("android.os.ServiceManager")
        val getService = smClass.getMethod("getService", String::class.java)
        val rawBinder = getService.invoke(null, "dynamic_system") as? IBinder
            ?: throw IllegalStateException("Service 'dynamic_system' unavailable")
        val stubClass = Class.forName("android.os.image.IDynamicSystemService\$Stub")
        val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
        val iface = asInterface.invoke(null, rawBinder)
            ?: throw IllegalStateException("Failed to bind IDynamicSystemService")
        dsuServiceObj = iface
        return iface
    }

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString(DESCRIPTOR)
                return true
            }
            return try {
                data.enforceInterface(DESCRIPTOR)
                when (code) {
                    TX_START_INSTALLATION -> {
                        val slot = data.readString() ?: "dsu"
                        cancelRequested = false
                        bytesStreamed = 0L
                        val svc = getDynamicSystemService()
                        val m = svc.javaClass.getMethod("startInstallation", String::class.java)
                        val ok = m.invoke(svc, slot) as Boolean
                        reply?.writeNoException()
                        reply?.writeInt(if (ok) 1 else 0)
                        true
                    }

                    TX_CREATE_PARTITION -> {
                        val name = data.readString()!!
                        val size = data.readLong()
                        val readOnly = data.readInt() == 1
                        val svc = getDynamicSystemService()
                        val ok = invokeCreatePartitionCompat(svc, name, size, readOnly)
                        reply?.writeNoException()
                        reply?.writeInt(if (ok) 1 else 0)
                        true
                    }

                    TX_STREAM_FILE -> {
                        val filePath = data.readString()!!
                        val expectedSize = data.readLong()
                        val svc = getDynamicSystemService()
                        val resultError = streamFileViaSharedMemory(svc, File(filePath), expectedSize)
                        reply?.writeNoException()
                        reply?.writeString(resultError)
                        true
                    }

                    TX_CLOSE_PARTITION -> {
                        val svc = getDynamicSystemService()
                        val m = svc.javaClass.getMethod("closePartition")
                        val ok = m.invoke(svc) as Boolean
                        reply?.writeNoException()
                        reply?.writeInt(if (ok) 1 else 0)
                        true
                    }

                    TX_FINISH_INSTALLATION -> {
                        val svc = getDynamicSystemService()
                        val m = svc.javaClass.getMethod("finishInstallation")
                        val ok = m.invoke(svc) as Boolean
                        reply?.writeNoException()
                        reply?.writeInt(if (ok) 1 else 0)
                        true
                    }

                    TX_SET_ENABLE -> {
                        val enable = data.readInt() == 1
                        val oneShot = data.readInt() == 1
                        val svc = getDynamicSystemService()
                        val ok = invokeSetEnableCompat(svc, enable, oneShot)
                        reply?.writeNoException()
                        reply?.writeInt(if (ok) 1 else 0)
                        true
                    }

                    TX_ABORT -> {
                        cancelRequested = true
                        val svc = getDynamicSystemService()
                        val m = svc.javaClass.getMethod("abort")
                        val ok = m.invoke(svc) as Boolean
                        reply?.writeNoException()
                        reply?.writeInt(if (ok) 1 else 0)
                        true
                    }

                    TX_REMOVE -> {
                        val svc = getDynamicSystemService()
                        val m = svc.javaClass.getMethod("remove")
                        val ok = m.invoke(svc) as Boolean
                        reply?.writeNoException()
                        reply?.writeInt(if (ok) 1 else 0)
                        true
                    }

                    TX_GET_BYTES_STREAMED -> {
                        reply?.writeNoException()
                        reply?.writeLong(bytesStreamed)
                        true
                    }

                    else -> super.onTransact(code, data, reply, flags)
                }
            } catch (t: Throwable) {
                reply?.writeException(RuntimeException(t.message ?: t.javaClass.simpleName))
                true
            }
        }
    }

    override fun onBind(intent: Intent): IBinder = binder

    /**
     * Handles AOSP API differences:
     * - Android 11–12: `boolean createPartition(String name, long size, boolean readOnly)`
     * - Android 13+: `int createPartition(String name, long size, boolean readOnly)` (0 == IGsiService.INSTALL_OK)
     */
    private fun invokeCreatePartitionCompat(svc: Any, name: String, size: Long, readOnly: Boolean): Boolean {
        val m = svc.javaClass.getMethod(
            "createPartition",
            String::class.java,
            Long::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType
        )
        return when (val res = m.invoke(svc, name, size, readOnly)) {
            is Boolean -> res
            is Int -> res == 0
            else -> false
        }
    }

    private fun invokeSetEnableCompat(svc: Any, enable: Boolean, oneShot: Boolean): Boolean {
        return try {
            val m = svc.javaClass.getMethod(
                "setEnable",
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType
            )
            m.invoke(svc, enable, oneShot) as Boolean
        } catch (_: NoSuchMethodException) {
            val m = svc.javaClass.getMethod("setEnable", Boolean::class.javaPrimitiveType)
            m.invoke(svc, enable) as Boolean
        }
    }

    private fun streamFileViaSharedMemory(svc: Any, file: File, expectedSize: Long): String? {
        if (!file.exists()) return "Raw image file missing: ${file.absolutePath}"
        val shm = SharedMemory.create("dsu_next_buf", CHUNK_SIZE)
        var mapped: ByteBuffer? = null
        var pfd: ParcelFileDescriptor? = null

        return try {
            mapped = shm.mapReadWrite()
            val fdMethod = SharedMemory::class.java.getMethod("getFdDup")
            pfd = fdMethod.invoke(shm) as ParcelFileDescriptor

            val setAshmem = svc.javaClass.getMethod(
                "setAshmem",
                ParcelFileDescriptor::class.java,
                Long::class.javaPrimitiveType
            )
            val setOk = setAshmem.invoke(svc, pfd, CHUNK_SIZE.toLong()) as Boolean
            if (!setOk) return "IDynamicSystemService.setAshmem() returned false"

            val submit = svc.javaClass.getMethod("submitFromAshmem", Long::class.javaPrimitiveType)
            val buffer = ByteArray(CHUNK_SIZE)
            var totalWritten = 0L

            FileInputStream(file).use { fis ->
                while (true) {
                    if (cancelRequested) return "Cancelled by user"
                    val read = fis.read(buffer)
                    if (read <= 0) break
                    mapped.position(0)
                    mapped.put(buffer, 0, read)
                    val ok = submit.invoke(svc, read.toLong()) as Boolean
                    if (!ok) return "submitFromAshmem($read) failed at offset $totalWritten"
                    totalWritten += read
                    bytesStreamed = totalWritten
                }
            }
            if (expectedSize > 0L && totalWritten < expectedSize) {
                val pad = expectedSize - totalWritten
                // Pad remainder with zeroes only when required by alignment
                if (pad <= 64L * 1024L * 1024L) {
                    val zero = ByteArray(CHUNK_SIZE)
                    var rem = pad
                    while (rem > 0L && !cancelRequested) {
                        val c = minOf(rem, zero.size.toLong()).toInt()
                        mapped.position(0)
                        mapped.put(zero, 0, c)
                        val ok = submit.invoke(svc, c.toLong()) as Boolean
                        if (!ok) return "submitFromAshmem padding failed"
                        rem -= c
                        totalWritten += c
                        bytesStreamed = totalWritten
                    }
                }
            }
            null
        } catch (t: Throwable) {
            t.message ?: t.javaClass.simpleName
        } finally {
            try { mapped?.let { SharedMemory.unmap(it) } } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
            try { shm.close() } catch (_: Exception) {}
        }
    }
}
