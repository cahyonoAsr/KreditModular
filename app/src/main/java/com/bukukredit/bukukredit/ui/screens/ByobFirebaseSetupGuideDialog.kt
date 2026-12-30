package com.bukukredit.bukukredit.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.firebase.FirebaseTenantAutoProvisioner
import com.bukukredit.bukukredit.data.firebase.TenantFirebaseManager
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.bukukredit.bukukredit.ui.theme.MonetAlertDialog as AlertDialog

/**
 * Built-in step-by-step guide, live APK signing fingerprint reader (Package, SHA-1, SHA-256),
 * 1-tap `firestore.rules` copy/share tool, and pre-flight checklist for Multi-Project Firebase (BYOB).
 */
@Composable
fun ByobFirebaseSetupGuideDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val packageName = remember(context) { TenantFirebaseManager.readAppPackageName(context) }
    val sha1 = remember(context) {
        TenantFirebaseManager.readRuntimeSigningSha1(context).ifBlank { "Tidak tersedia di perangkat ini" }
    }
    val sha256 = remember(context) {
        TenantFirebaseManager.readRuntimeSigningSha256(context).ifBlank { "Tidak tersedia di perangkat ini" }
    }
    val bundledRules = remember(context) {
        FirebaseTenantAutoProvisioner.loadBundledTenantRules(context)
    }
    val checklistStates = remember {
        mutableStateListOf(false, false, false, false, false)
    }

    fun copyToClipboard(label: String, text: String, toastMsg: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
    }

    fun shareRulesText() {
        if (bundledRules.isBlank()) {
            Toast.makeText(context, "Berkas firestore.rules bawaan belum tersedia.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "firestore.rules — BukuKredit Multi-Project BYOB")
                putExtra(Intent.EXTRA_TEXT, bundledRules)
            }
            context.startActivity(Intent.createChooser(intent, "Bagikan firestore.rules"))
        }.onFailure {
            Toast.makeText(context, "Tidak dapat membuka menu bagikan.", Toast.LENGTH_SHORT).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.MenuBook,
                contentDescription = "Panduan Multi-Project Firebase BYOB",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Panduan Multi-Project Firebase (BYOB)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Intro banner explaining Zero-Setting Hybrid + 3-Rule Auto-Push
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Tanpa Setting di HP Klien & Staf!",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "Cukup 1 file APK untuk semua pengguna. Dari menu Super Admin, Anda bisa mengirim sekaligus menerapkan 3 aturan utama langsung ke proyek Firebase tujuan — klien dan staf tinggal install lalu login Google.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Live APK Identity Card (Package, SHA-1, SHA-256)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fingerprint,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Identitas APK Aktif (Otomatis Terbaca)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        CopyableKeyValueRow(
                            label = "Package Name",
                            value = packageName,
                            testTag = "guide_copy_package_button",
                            onCopy = { copyToClipboard("Package Name", packageName, "Package Name disalin") }
                        )
                        CopyableKeyValueRow(
                            label = "SHA-1 Sertifikat",
                            value = sha1,
                            testTag = "guide_copy_sha1_button",
                            onCopy = { copyToClipboard("SHA-1", sha1, "SHA-1 disalin") }
                        )
                        CopyableKeyValueRow(
                            label = "SHA-256 Sertifikat",
                            value = sha256,
                            testTag = "guide_copy_sha256_button",
                            onCopy = { copyToClipboard("SHA-256", sha256, "SHA-256 disalin") }
                        )
                        OutlinedButton(
                            onClick = {
                                val combined = "Package Name: $packageName\nSHA-1: $sha1\nSHA-256: $sha256"
                                copyToClipboard("Info APK BukuKredit", combined, "Semua identitas APK disalin")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("guide_copy_all_apk_info_button"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Salin Semua Info APK")
                        }
                    }
                }

                // 1-Tap firestore.rules Export Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = LedgerTokens.InflowGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Aturan Keamanan (firestore.rules)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Saat memakai tombol 'Kirim & Terapkan 3 Aturan', firestore.rules ini otomatis terpasang ke Firebase klien. Anda juga bisa menyalin atau membagikannya manual kapan saja:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    if (bundledRules.isNotBlank()) {
                                        copyToClipboard(
                                            "firestore.rules",
                                            bundledRules,
                                            "firestore.rules (${bundledRules.lines().size} baris) disalin!"
                                        )
                                    } else {
                                        Toast.makeText(context, "Berkas rules tidak ditemukan.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("guide_copy_rules_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Salin Rules")
                            }
                            OutlinedButton(
                                onClick = { shareRulesText() },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("guide_share_rules_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Bagikan")
                            }
                        }
                    }
                }

                HorizontalDivider()

                // 2 Modes Guide
                Text(
                    text = "Cara Cepat: Kirim 3 Aturan Otomatis dari Super Admin",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                GuideStepCard(
                    stepNumber = 1,
                    title = "Siapkan Proyek Firebase Kosong + Firestore",
                    body = "Di Firebase Console (console.firebase.google.com), buat proyek baru milik klien lalu aktifkan Firestore Database (pilih mode Production, nama default '(default)'). Pastikan email Google Super Admin Anda ditambahkan sebagai Owner/Editor di proyek tersebut bila ingin pakai 1-Klik Otomatis."
                )
                GuideStepCard(
                    stepNumber = 2,
                    title = "Buka Kartu Super User -> 'Server Firebase'",
                    body = "Masuk ke Mode Super Admin -> tab User -> ketuk tombol 'Server Firebase' pada akun Super User klien. Masukkan Project ID proyek klien (atau impor file google-services.json)."
                )
                GuideStepCard(
                    stepNumber = 3,
                    title = "Tekan 'Otorisasi Google Cloud' lalu 'Kirim 3 Aturan'",
                    body = "Sistem otomatis menjalankan ketiga aturan sekaligus:\n• Aturan 1: Daftarkan APK $packageName + pasang SHA-1 & SHA-256 + tarik config + aktifkan Google Sign-In.\n• Aturan 2: Unggah & aktifkan firestore.rules (+ sinkron App Check bila diisi).\n• Aturan 3: Terapkan Skema Hybrid ke akun Super User dan seluruh stafnya secara real-time."
                )
                GuideStepCard(
                    stepNumber = 4,
                    title = "Klien & Staf Install APK -> Langsung Pakai!",
                    body = "Klien dan semua staf (Admin/Kolektor) cukup menginstall APK yang sama lalu Login Google. Aplikasi otomatis mendeteksi server khusus mereka (0ms dari cache saat buka ulang & tetap jalan offline), menyimpan 100% data bisnis terpisah di Firebase klien, sementara lisensi & notifikasi push tetap dikelola aman oleh Firebase Utama."
                )
                GuideStepCard(
                    stepNumber = 5,
                    title = "Wajib untuk Umum: Publish OAuth Consent Screen (Agar Tidak Error 403)",
                    body = "Jika pendaftar baru muncul pesan 'Error 403: access_denied / aplikasi sedang diuji', buka Google Cloud Console (imperial-signer-281009) -> Google Auth Platform -> Audience -> klik 'PUBLISH APP' (Publikasikan Aplikasi). Tambahkan juga SHA-1 APK rilis ke Firebase Project Settings."
                )

                HorizontalDivider()

                // Interactive Pre-Flight Checklist
                Text(
                    text = "Daftar Periksa Sebelum Go-Live",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                val checklistLabels = listOf(
                    "Firestore Database sudah dibuat di proyek Firebase klien",
                    "Aturan 1 aktif: Package Name + SHA-1/SHA-256 + Google Sign-In aktif",
                    "Aturan 2 aktif: firestore.rules terpasang (Uji Koneksi menunjukkan 'Terlindungi Rules')",
                    "Aturan 3 aktif: Server BYOB disimpan pada lisensi Super User klien",
                    "Uji login Google dari HP klien (dan 1 akun staf) berhasil masuk otomatis"
                )
                checklistLabels.forEachIndexed { idx, label ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checklistStates[idx],
                            onCheckedChange = { checklistStates[idx] = it }
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Quick Troubleshooting Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Solusi Cepat Kendala Umum",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "• Error saat login Google (DEVELOPER_ERROR / 10): Pastikan SHA-1 & SHA-256 APK Release/Debug yang dipakai klien sudah terkirim di Aturan 1, dan Google Sign-In aktif.\n" +
                                "• Database tidak ditemukan (NOT_FOUND): Buat Firestore Database terlebih dahulu di Firebase Console klien dan samakan Database ID (biasanya '(default)').\n" +
                                "• Staf belum masuk ke server klien: Pastikan email Google staf diundang atau diisi di menu Staf Super User klien — rute staf otomatis dibuat di Master.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("guide_close_button")
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Mengerti")
            }
        }
    )
}

@Composable
private fun CopyableKeyValueRow(
    label: String,
    value: String,
    testTag: String,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.Medium
            )
        }
        IconButton(
            onClick = onCopy,
            modifier = Modifier.testTag(testTag)
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Salin $label",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun GuideStepCard(
    stepNumber: Int,
    title: String,
    body: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = "$stepNumber",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
