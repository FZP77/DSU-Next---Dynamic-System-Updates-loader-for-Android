package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.StatusPass

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeginnerWizardSheet(
    isIndonesian: Boolean,
    onDismiss: () -> Unit,
    onPickGsi: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }

    val steps = if (isIndonesian) {
        listOf(
            Triple(Icons.Filled.Layers, "Apa itu DSU?", "Dynamic System Updates (DSU) memungkinkan Anda mencoba GSI Android secara berdampingan di partisi sementara tanpa menghapus ROM asli atau data Anda."),
            Triple(Icons.Filled.Security, "Cek Bootloader & Keamanan", "Pada bootloader terkunci, hanya GSI resmi bertanda tangan Google yang bisa boot. GSI komunitas tidak resmi membutuhkan bootloader terbuka. DSU Next tidak pernah mem-flash partisi boot/vbmeta fisik."),
            Triple(Icons.Filled.Shield, "Pilih Mode Operasi", "Gunakan Root untuk installer bawaan cepat (Android 11+), Shizuku (ADB) untuk menjalankan DSU sistem tanpa PC, atau Mode ADB untuk membuat skrip siap salin."),
            Triple(Icons.Filled.FolderOpen, "Pilih GSI & Pantau", "Pilih file .img, .gz, .xz, atau .zip DSU. DSU Next akan memeriksa format binary, ruang kosong, dan kompatibilitas sebelum instalasi.")
        )
    } else {
        listOf(
            Triple(Icons.Filled.Layers, "What is DSU?", "Dynamic System Updates (DSU) lets you test an Android GSI alongside your stock OS inside a temporary partition without wiping your original ROM or data."),
            Triple(Icons.Filled.Security, "Bootloader & AVB Safety", "On a locked bootloader, only official Google-signed GSIs can boot. Unofficial community GSIs require an unlocked bootloader. DSU Next never flashes physical boot or vbmeta partitions."),
            Triple(Icons.Filled.Shield, "Choose Operation Mode", "Use Root for the fast built-in IDynamicSystemService installer (Android 11+), Shizuku (ADB) to launch system DSU without a PC, or ADB mode for copyable scripts."),
            Triple(Icons.Filled.FolderOpen, "Select GSI & Verify", "Pick a .img, .gz, .xz, or DSU .zip file. DSU Next inspects binary headers, free storage, and compatibility before starting.")
        )
    }

    val current = steps[step]

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = current.first,
                    contentDescription = null,
                    tint = if (step == steps.lastIndex) StatusPass else GlacierCyan,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "${step + 1} / ${steps.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(text = current.second, style = MaterialTheme.typography.titleLarge)
                }
            }

            Text(
                text = current.third,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (step > 0) {
                    OutlinedButton(
                        onClick = { step-- },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(if (isIndonesian) "Kembali" else "Back")
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(if (isIndonesian) "Lewati" else "Skip")
                    }
                }
                if (step < steps.lastIndex) {
                    Button(
                        onClick = { step++ },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wizard_next_button")
                    ) {
                        Text(if (isIndonesian) "Lanjut" else "Next")
                    }
                } else {
                    Button(
                        onClick = {
                            onDismiss()
                            onPickGsi()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("wizard_finish_button")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isIndonesian) "Pilih GSI" else "Select GSI")
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
