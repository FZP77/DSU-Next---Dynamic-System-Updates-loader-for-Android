package com.example.core

import com.example.data.model.ErrorDiagnosis

/**
 * Maps real AOSP DynamicSystemService / gsid / AVB / SELinux error logs into
 * clear human-readable bilingual diagnoses and actionable remediation steps.
 */
object ErrorDiagnoser {

    fun diagnose(rawLog: String): ErrorDiagnosis {
        val text = rawLog.lowercase()

        return when {
            text.contains("avb") || text.contains("vbmeta") || text.contains("verification failed") || text.contains("pubkey") || text.contains("revoked") -> {
                ErrorDiagnosis(
                    code = "AVB_VERIFY_FAIL",
                    titleEn = "AVB / Signature Verification Failed",
                    titleId = "Verifikasi AVB / Tanda Tangan Gagal",
                    explanationEn = "The system rejected this GSI signature. Unofficial GSIs cannot boot on a locked bootloader because dm-verity/AVB blocks untrusted keys.",
                    explanationId = "Sistem menolak tanda tangan GSI ini. GSI tidak resmi tidak dapat boot pada bootloader terkunci karena dm-verity/AVB memblokir kunci tidak tepercaya.",
                    solutionsEn = listOf(
                        "On a locked bootloader, only use official Google-signed GSIs.",
                        "If you intentionally unlocked your bootloader, verify the image matches your device ABI and isn't corrupted (check SHA-256).",
                        "Never flash vbmeta or physical boot partitions from an installer app."
                    ),
                    solutionsId = listOf(
                        "Pada bootloader terkunci, hanya gunakan GSI resmi bertanda tangan Google.",
                        "Jika bootloader memang sudah terbuka, pastikan image sesuai arsitektur ABI perangkat dan tidak korup (cek SHA-256).",
                        "Jangan pernah flash vbmeta atau partisi boot fisik dari aplikasi installer."
                    ),
                    rawSnippet = rawLog.take(360)
                )
            }

            text.contains("selinux") || text.contains("avc: denied") || text.contains("permission denied") -> {
                ErrorDiagnosis(
                    code = "SELINUX_DENIED",
                    titleEn = "SELinux or Permission Denied",
                    titleId = "SELinux atau Izin Ditolak",
                    explanationEn = "The process lacked permission to read the image file or invoke DynamicSystemService / gsid.",
                    explanationId = "Proses tidak memiliki izin untuk membaca file image atau memanggil DynamicSystemService / gsid.",
                    solutionsEn = listOf(
                        "Check Root (Magisk/KernelSU/APatch) or Shizuku permission grants.",
                        "Place the image inside /storage/emulated/0/Download/ if using ADB/System DSU.",
                        "Ensure the file is readable and not stored in an app-private restricted directory."
                    ),
                    solutionsId = listOf(
                        "Periksa izin Root (Magisk/KernelSU/APatch) atau Shizuku.",
                        "Letakkan file image di /storage/emulated/0/Download/ jika memakai mode ADB/DSU Sistem.",
                        "Pastikan file bisa dibaca dan tidak berada di folder privat aplikasi."
                    ),
                    rawSnippet = rawLog.take(360)
                )
            }

            text.contains("not enough space") || text.contains("enospc") || text.contains("out of space") || text.contains("allocation") || text.contains("max") && text.contains("size") -> {
                ErrorDiagnosis(
                    code = "ALLOCATION_LIMIT",
                    titleEn = "Storage Allocation Limit Reached",
                    titleId = "Batas Alokasi Penyimpanan Tercapai",
                    explanationEn = "gsid could not allocate enough contiguous space on /data (or selected SD volume) for the system and userdata partitions.",
                    explanationId = "gsid tidak dapat mengalokasikan ruang cukup di /data (atau kartu SD terpilih) untuk partisi system dan userdata.",
                    solutionsEn = listOf(
                        "Lower the userdata allocation (e.g., try 2 GB or 4 GB).",
                        "Free up extra space on internal storage (keep at least 1–2 GB headroom above system + userdata).",
                        "Enable 'Unmount SD card' if Android tries to allocate on an incompatible SD card."
                    ),
                    solutionsId = listOf(
                        "Turunkan ukuran userdata (misalnya coba 2 GB atau 4 GB).",
                        "Kosongkan ruang internal (sisakan minimal 1–2 GB di atas ukuran system + userdata).",
                        "Aktifkan 'Unmount kartu SD' jika sistem mencoba mengalokasikan ke SD card."
                    ),
                    rawSnippet = rawLog.take(360)
                )
            }

            text.contains("createpartition") || text.contains("failed to create") || text.contains("startinstallation") || text.contains("gsid") -> {
                ErrorDiagnosis(
                    code = "PARTITION_CREATE_FAIL",
                    titleEn = "Failed to Create DSU Partition",
                    titleId = "Gagal Membuat Partisi DSU",
                    explanationEn = "DynamicSystemService / gsid failed while creating the virtual system or userdata partition.",
                    explanationId = "DynamicSystemService / gsid gagal saat membuat partisi virtual system atau userdata.",
                    solutionsEn = listOf(
                        "Discard any existing/partial DSU installation first (gsi_tool wipe).",
                        "Check that your device supports Dynamic Partitions and Project Treble.",
                        "If using an SD card, enable 'Unmount SD' and retry on internal /data.",
                        "Try switching off the built-in Root installer and using the system DSU installer instead."
                    ),
                    solutionsId = listOf(
                        "Hapus instalasi DSU lama/separuh jalan terlebih dahulu (gsi_tool wipe).",
                        "Pastikan perangkat mendukung Dynamic Partitions dan Project Treble.",
                        "Jika memakai kartu SD, aktifkan 'Unmount SD' dan coba lagi di /data internal.",
                        "Coba matikan installer bawaan Root dan gunakan installer DSU sistem."
                    ),
                    rawSnippet = rawLog.take(360)
                )
            }

            text.contains("read_logs") -> {
                ErrorDiagnosis(
                    code = "READ_LOGS_MISSING",
                    titleEn = "READ_LOGS Permission Required",
                    titleId = "Izin READ_LOGS Diperlukan",
                    explanationEn = "In Shizuku (ADB) mode, live progress tracking reads system logcat tags which requires READ_LOGS.",
                    explanationId = "Pada mode Shizuku (ADB), pelacakan progres langsung membaca logcat sistem yang membutuhkan izin READ_LOGS.",
                    solutionsEn = listOf(
                        "Grant it via ADB: pm grant com.dn.fzp77 android.permission.READ_LOGS",
                        "Even without READ_LOGS, check the Android notification shade for official DSU progress."
                    ),
                    solutionsId = listOf(
                        "Berikan izin via ADB: pm grant com.dn.fzp77 android.permission.READ_LOGS",
                        "Tanpa READ_LOGS pun, Anda tetap bisa memantau progres resmi DSU di panel notifikasi Android."
                    ),
                    rawSnippet = rawLog.take(360)
                )
            }

            text.contains("erofs") || text.contains("mount") || text.contains("filesystem") -> {
                ErrorDiagnosis(
                    code = "FILESYSTEM_ERROR",
                    titleEn = "Unsupported Image Filesystem",
                    titleId = "Filesystem Image Tidak Didukung",
                    explanationEn = "The host kernel or gsid could not mount or validate the GSI filesystem (for example, EROFS on an older kernel).",
                    explanationId = "Kernel host atau gsid tidak dapat memasang atau memvalidasi filesystem GSI (misalnya EROFS pada kernel lama).",
                    solutionsEn = listOf(
                        "Prefer an ext4 GSI image if your device runs an older kernel.",
                        "Confirm the file is not a sparse image passed directly to an installer expecting raw data."
                    ),
                    solutionsId = listOf(
                        "Pilih image GSI berformat ext4 jika perangkat memakai kernel lama.",
                        "Pastikan file bukan sparse image yang dikirim langsung tanpa unsparse."
                    ),
                    rawSnippet = rawLog.take(360)
                )
            }

            else -> {
                ErrorDiagnosis(
                    code = "UNKNOWN_DSU_ERROR",
                    titleEn = "Unexpected DSU Error",
                    titleId = "Terjadi Kesalahan DSU",
                    explanationEn = "The installation stopped before completion. Review the filtered log snippet or export a diagnostic .zip for troubleshooting.",
                    explanationId = "Instalasi berhenti sebelum selesai. Periksa cuplikan log atau ekspor laporan diagnosa .zip untuk penelusuran.",
                    solutionsEn = listOf(
                        "Clean up partial DSU files via Discard DSU (gsi_tool wipe).",
                        "Verify SHA-256 checksum of the downloaded GSI file.",
                        "Export diagnostic .zip from the Logs tab to inspect full gsid details."
                    ),
                    solutionsId = listOf(
                        "Bersihkan sisa file DSU lewat Hapus DSU (gsi_tool wipe).",
                        "Verifikasi checksum SHA-256 dari file GSI yang diunduh.",
                        "Ekspor laporan diagnosa .zip dari tab Log untuk melihat detail gsid."
                    ),
                    rawSnippet = rawLog.take(360)
                )
            }
        }
    }
}
