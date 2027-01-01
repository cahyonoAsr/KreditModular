package com.bukukredit.bukukredit.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bukukredit.bukukredit.data.local.HybridMediaStorageMode
import com.bukukredit.bukukredit.data.local.HybridMediaVault
import com.bukukredit.bukukredit.data.local.HybridVaultStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HybridMediaVaultSettingsCard(
    onMessage: (String) -> Unit,
    canPersistToCloud: Boolean = false,
    onSaveToCloud: ((
        mode: HybridMediaStorageMode,
        driveUrl: String,
        secret: String,
        vectorSig: Boolean,
        onResult: (Boolean, String) -> Unit
    ) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config by HybridMediaVault.configFlow.collectAsStateWithLifecycle()

    var selectedMode by remember(
        config.mode,
        config.workspaceScopeId,
        config.isBuiltInMasterDefaultEligible,
        config.isSyncedFromCloud
    ) { mutableStateOf(config.mode) }
    var driveUrlInput by remember(
        config.driveAppsScriptUrl,
        config.workspaceScopeId,
        config.isBuiltInMasterDefaultEligible,
        config.isSyncedFromCloud
    ) { mutableStateOf(config.driveAppsScriptUrl) }
    var driveSecretInput by remember(
        config.driveSecretToken,
        config.workspaceScopeId,
        config.isBuiltInMasterDefaultEligible,
        config.isSyncedFromCloud
    ) { mutableStateOf(config.driveSecretToken) }
    var vectorSigEnabled by remember(
        config.vectorSignatureEnabled,
        config.workspaceScopeId,
        config.isSyncedFromCloud
    ) { mutableStateOf(config.vectorSignatureEnabled) }
    var stats by remember { mutableStateOf(HybridVaultStats()) }
    var statsRefreshTick by remember { mutableIntStateOf(0) }

    var isExpanded by remember { mutableStateOf(false) }
    var isSavingToCloud by remember { mutableStateOf(false) }
    var isTestingDrive by remember { mutableStateOf(false) }
    var isInitializingFolders by remember { mutableStateOf(false) }
    var isFlushingDrive by remember { mutableStateOf(false) }
    var isExportingZip by remember { mutableStateOf(false) }
    var isImportingZip by remember { mutableStateOf(false) }
    var showFolderTree by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(false) }
    var driveStatusBanner by remember { mutableStateOf<String?>(null) }

    fun persistConfig(
        mode: HybridMediaStorageMode,
        url: String,
        secret: String,
        vectorSig: Boolean,
        localSuccessMessage: String
    ) {
        val localRes = HybridMediaVault.saveConfig(
            context = context,
            mode = mode,
            driveAppsScriptUrl = url,
            driveSecretToken = secret,
            vectorSignatureEnabled = vectorSig,
            syncedFromCloud = canPersistToCloud && onSaveToCloud != null
        )
        localRes.onSuccess { saved ->
            if (canPersistToCloud && onSaveToCloud != null) {
                isSavingToCloud = true
                onSaveToCloud(
                    saved.mode,
                    saved.driveAppsScriptUrl,
                    saved.driveSecretToken,
                    saved.vectorSignatureEnabled
                ) { ok, cloudMsg ->
                    isSavingToCloud = false
                    driveStatusBanner = cloudMsg
                    onMessage(if (ok) cloudMsg else "$localSuccessMessage ($cloudMsg)")
                }
            } else {
                driveStatusBanner = localSuccessMessage
                onMessage(localSuccessMessage)
            }
        }.onFailure { err ->
            onMessage(err.localizedMessage ?: "URL tidak valid.")
        }
    }

    LaunchedEffect(config.workspaceScopeId) {
        statsRefreshTick++
    }

    LaunchedEffect(statsRefreshTick, config.lastDriveSyncEpochMs, config.lastZipBackupEpochMs) {
        stats = withContext(Dispatchers.IO) {
            HybridMediaVault.computeVaultStats(context)
        }
    }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isExportingZip = true
            val res = HybridMediaVault.exportVaultToZip(context, uri)
            isExportingZip = false
            res.onSuccess { info ->
                statsRefreshTick++
                onMessage("Backup Media ZIP selesai: ${info.fileCount} file (${formatBytesCompact(info.totalBytes)}).")
            }.onFailure { err ->
                onMessage(err.localizedMessage ?: "Gagal mengekspor Backup Media ZIP.")
            }
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isImportingZip = true
            val res = HybridMediaVault.importVaultFromZip(context, uri)
            isImportingZip = false
            res.onSuccess { info ->
                statsRefreshTick++
                onMessage("Pulihkan Media ZIP selesai: ${info.fileCount} file (${formatBytesCompact(info.totalBytes)}) siap ditampilkan.")
            }.onFailure { err ->
                onMessage(err.localizedMessage ?: "Gagal memulihkan Backup Media ZIP.")
            }
        }
    }

    val isDriveUrlValid = driveUrlInput.isBlank() || HybridMediaVault.isValidAppsScriptUrl(driveUrlInput)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .testTag("hybrid_media_vault_settings_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Dropdown Header (collapsed by default so Settings stays clean & scannable)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable { isExpanded = !isExpanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("hybrid_media_vault_dropdown_header"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = if (config.isDriveSyncReady) Icons.Rounded.CloudDone else Icons.Rounded.PhoneAndroid,
                            contentDescription = "Brankas Media Hybrid",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp).size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Brankas Media Hybrid",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (config.isDriveSyncReady) {
                                "Aktif Otomatis • Google Drive 15 GB (${stats.totalFileCount} file)"
                            } else {
                                "0% File Media di Firestore • ${stats.totalFileCount} file lokal"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = if (config.isZeroCloudMedia) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = when {
                                config.isDriveSyncReady -> "Drive Aktif"
                                config.isZeroCloudMedia -> "Lokal WebP"
                                else -> "Klasik"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (config.isZeroCloudMedia) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (isExpanded) "Tutup Brankas Media Hybrid" else "Buka Brankas Media Hybrid",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Live Vault Telemetry Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VaultStatChip(
                            label = "Media & PDF",
                            value = "${stats.totalFileCount} file",
                            subValue = if (stats.pdfFileCount > 0) {
                                "${stats.pdfFileCount} PDF • ${formatBytesCompact(stats.totalLocalBytes)}"
                            } else {
                                formatBytesCompact(stats.totalLocalBytes)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        VaultStatChip(
                            label = "Hemat Cloud",
                            value = formatBytesCompact(stats.estimatedFirestoreSavedBytes),
                            subValue = "0% Base64 baru",
                            modifier = Modifier.weight(1f)
                        )
                        VaultStatChip(
                            label = "TTD Vektor",
                            value = if (vectorSigEnabled) "Aktif" else "PNG",
                            subValue = if (vectorSigEnabled) "~1–2 KB" else "~45 KB",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Mode Selection Cards (Lokal HP vs Hybrid Google Drive 15 GB)
            Text(
                text = "Pilih Mode Penyimpanan Media",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )

            HybridModeOptionCard(
                title = "Lokal HP Saja (0% Cloud)",
                subtitle = "Foto otomatis dikompresi WebP di HP. Tampil instan saat offline, privasi KTP maksimal, bisa dipindah via Backup ZIP.",
                icon = Icons.Rounded.CloudOff,
                selected = selectedMode == HybridMediaStorageMode.LOCAL_ONLY,
                testTag = "hybrid_mode_local_only_card",
                onClick = {
                    selectedMode = HybridMediaStorageMode.LOCAL_ONLY
                    persistConfig(
                        mode = HybridMediaStorageMode.LOCAL_ONLY,
                        url = driveUrlInput,
                        secret = driveSecretInput,
                        vectorSig = vectorSigEnabled,
                        localSuccessMessage = "Mode Lokal HP (0% Cloud Media) diaktifkan."
                    )
                }
            )

            HybridModeOptionCard(
                title = "Hybrid Lokal + Google Drive (15 GB Gratis)",
                subtitle = "Tetap tersimpan lokal untuk akses instan sekaligus otomatis disinkronkan ke Google Drive pribadi agar semua HP & kolektor melihat foto yang sama.",
                icon = Icons.Rounded.CloudUpload,
                selected = selectedMode == HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE,
                testTag = "hybrid_mode_google_drive_card",
                onClick = {
                    selectedMode = HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE
                    if (HybridMediaVault.isValidAppsScriptUrl(driveUrlInput)) {
                        persistConfig(
                            mode = HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE,
                            url = driveUrlInput,
                            secret = driveSecretInput,
                            vectorSig = vectorSigEnabled,
                            localSuccessMessage = "Mode Hybrid Google Drive diaktifkan."
                        )
                    }
                }
            )

            // Vector Signature Switch
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Draw,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tanda Tangan Vektor Hemat Memori",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Simpan garis koordinat (~1–2 KB) — tajam di layar & PDF perjanjian tanpa gambar PNG.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = vectorSigEnabled,
                        onCheckedChange = { checked ->
                            vectorSigEnabled = checked
                            persistConfig(
                                mode = selectedMode,
                                url = driveUrlInput,
                                secret = driveSecretInput,
                                vectorSig = checked,
                                localSuccessMessage = if (checked) {
                                    "Tanda Tangan Vektor aktif (~96% lebih hemat)."
                                } else {
                                    "Tanda Tangan Vektor dinonaktifkan."
                                }
                            )
                        },
                        modifier = Modifier.testTag("vector_signature_switch")
                    )
                }
            }

            // Google Drive Apps Script Bridge Configuration Panel
            AnimatedVisibility(visible = selectedMode == HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = when {
                                config.isBuiltInMasterDefaultEligible ->
                                    "Jembatan Google Drive (Terpasang Otomatis • Super User Utama & Tim)"
                                config.isSyncedFromCloud && config.isDriveSyncReady ->
                                    "Jembatan Google Drive (Tersimpan di Database Cloud)"
                                else ->
                                    "Jembatan Google Drive (Apps Script Gratis 15 GB)"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                config.isBuiltInMasterDefaultEligible ->
                                    "URL Google Drive tertanam otomatis untuk Super User Utama beserta seluruh akun User & Kolektor di bawahnya. Foto dan PDF perjanjian kredit otomatis tertata rapi ke dalam folder kategori."
                                config.isSyncedFromCloud && config.isDriveSyncReady && !canPersistToCloud ->
                                    "URL Google Drive ini disinkronkan otomatis dari database Super User Anda sehingga foto & PDF kredit langsung masuk folder rapi tanpa pengaturan ulang."
                                canPersistToCloud ->
                                    "Tempel URL Web App Google Apps Script Anda lalu klik Simpan. URL disimpan ke Cloud dan foto serta PDF perjanjian kredit otomatis masuk ke struktur folder rapi di Google Drive."
                                else ->
                                    "Tempel URL Web App Google Apps Script milik Anda sendiri agar foto, video, dan PDF kredit tersimpan rapi di folder BukuKredit_Media_Vault di Google Drive pribadi Anda."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = driveUrlInput,
                            onValueChange = { driveUrlInput = it },
                            label = { Text("URL Web App Google Apps Script") },
                            placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                            singleLine = true,
                            isError = !isDriveUrlValid,
                            supportingText = {
                                if (!isDriveUrlValid) {
                                    Text("Harus HTTPS script.google.com/macros/s/.../exec")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hybrid_drive_url_input")
                        )

                        OutlinedTextField(
                            value = driveSecretInput,
                            onValueChange = { driveSecretInput = it },
                            label = { Text("Token Rahasia (Opsional)") },
                            placeholder = { Text("Kosongkan jika SHARED_SECRET kosong") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hybrid_drive_secret_input")
                        )

                        if (!driveStatusBanner.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.Verified,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = driveStatusBanner!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (driveUrlInput.isBlank()) {
                                        onMessage("Isi URL Web App Google Apps Script terlebih dahulu.")
                                        return@Button
                                    }
                                    persistConfig(
                                        mode = HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE,
                                        url = driveUrlInput,
                                        secret = driveSecretInput,
                                        vectorSig = vectorSigEnabled,
                                        localSuccessMessage = "Konfigurasi Google Drive tersimpan & aktif."
                                    )
                                },
                                enabled = !isSavingToCloud && isDriveUrlValid && driveUrlInput.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("hybrid_drive_save_button")
                            ) {
                                if (isSavingToCloud) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (canPersistToCloud) "Simpan Cloud" else "Simpan",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        isTestingDrive = true
                                        driveStatusBanner = null
                                        val res = HybridMediaVault.testGoogleDriveConnection(
                                            scriptUrl = driveUrlInput,
                                            secret = driveSecretInput
                                        )
                                        isTestingDrive = false
                                        res.onSuccess { okMsg ->
                                            driveStatusBanner = okMsg
                                            onMessage(okMsg)
                                        }.onFailure { err ->
                                            val errMsg = err.localizedMessage ?: "Gagal terhubung ke Google Drive."
                                            driveStatusBanner = errMsg
                                            onMessage(errMsg)
                                        }
                                    }
                                },
                                enabled = !isTestingDrive && isDriveUrlValid && driveUrlInput.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("hybrid_drive_test_button")
                            ) {
                                if (isTestingDrive) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Tes Drive", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        // Buat / Verifikasi Struktur Folder Otomatis di Google Drive
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    isInitializingFolders = true
                                    driveStatusBanner = null
                                    val res = HybridMediaVault.ensureDriveFolderStructure(
                                        scriptUrl = driveUrlInput,
                                        secret = driveSecretInput
                                    )
                                    isInitializingFolders = false
                                    res.onSuccess { okMsg ->
                                        driveStatusBanner = okMsg
                                        onMessage(okMsg)
                                    }.onFailure { err ->
                                        val errMsg = err.localizedMessage ?: "Gagal membuat struktur folder Google Drive."
                                        driveStatusBanner = errMsg
                                        onMessage(errMsg)
                                    }
                                }
                            },
                            enabled = !isInitializingFolders && isDriveUrlValid && driveUrlInput.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("hybrid_drive_init_folders_button")
                        ) {
                            if (isInitializingFolders) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Buat / Cek Struktur Folder Drive (Foto & PDF)")
                        }

                        // Dropdown Preview Struktur Folder Google Drive
                        TextButton(
                            onClick = { showFolderTree = !showFolderTree },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("hybrid_drive_folder_tree_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (showFolderTree) "Sembunyikan Struktur Folder Drive" else "Lihat Struktur Folder Otomatis di Drive"
                            )
                        }

                        AnimatedVisibility(visible = showFolderTree) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Struktur di Google Drive / ${HybridMediaVault.ROOT_DRIVE_FOLDER_NAME}/",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text("• 01_PDF_Perjanjian_Kredit/YYYY-MM/ (PDF akad kredit)", style = MaterialTheme.typography.bodySmall)
                                    Text("• 02_Foto_Pelanggan/Wajah & KTP/", style = MaterialTheme.typography.bodySmall)
                                    Text("• 03_Foto_Kredit_Serah_Terima/YYYY-MM/", style = MaterialTheme.typography.bodySmall)
                                    Text("• 04_Foto_Setoran_dan_Bukti_Bayar/YYYY-MM/", style = MaterialTheme.typography.bodySmall)
                                    Text("• 05_Foto_Produk_dan_Usaha/Produk & Logo_Usaha/", style = MaterialTheme.typography.bodySmall)
                                    Text("• 06_Foto_Staf_dan_Kolektor/", style = MaterialTheme.typography.bodySmall)
                                    Text("• 07_Foto_Pelanggan_Macet/", style = MaterialTheme.typography.bodySmall)
                                    Text("• 08_Media_Chat/Foto & Video/", style = MaterialTheme.typography.bodySmall)
                                    Text("• 09_Tanda_Tangan/", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = "Folder yang belum ada otomatis dibuatkan saat unggah foto/PDF atau saat menekan tombol Buat / Cek Struktur Folder di atas.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        if (stats.pendingDriveUploads > 0) {
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        isFlushingDrive = true
                                        val report = HybridMediaVault.flushPendingDriveUploads(context)
                                        isFlushingDrive = false
                                        statsRefreshTick++
                                        val msg = if (report.uploadedCount > 0) {
                                            "Berhasil menyinkronkan ${report.uploadedCount} file media/PDF ke Google Drive (sisa ${report.remainingCount})."
                                        } else {
                                            report.lastError ?: "Belum ada file antrean yang berhasil diunggah."
                                        }
                                        onMessage(msg)
                                    }
                                },
                                enabled = !isFlushingDrive && config.isDriveSyncReady,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("hybrid_drive_flush_button")
                            ) {
                                if (isFlushingDrive) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sinkronkan ${stats.pendingDriveUploads} Antrean Offline ke Drive")
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(
                                    ClipData.newPlainText(
                                        "BukuKredit_Drive_Media_Script_v2",
                                        HybridMediaVault.GOOGLE_DRIVE_MEDIA_APPS_SCRIPT_TEMPLATE
                                    )
                                )
                                onMessage("Kode Google Apps Script Drive v2 (Foto + PDF + Folder Otomatis) berhasil disalin.")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("hybrid_drive_copy_script_button")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Salin Kode Apps Script Drive v2 (Foto & PDF)")
                        }

                        if (config.isBuiltInMasterDefaultEligible &&
                            driveUrlInput.trim() != HybridMediaVault.DEFAULT_DRIVE_APPS_SCRIPT_URL
                        ) {
                            TextButton(
                                onClick = {
                                    driveUrlInput = HybridMediaVault.DEFAULT_DRIVE_APPS_SCRIPT_URL
                                    persistConfig(
                                        mode = HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE,
                                        url = HybridMediaVault.DEFAULT_DRIVE_APPS_SCRIPT_URL,
                                        secret = driveSecretInput,
                                        vectorSig = vectorSigEnabled,
                                        localSuccessMessage = "URL Google Drive dikembalikan ke bawaan Super User Utama."
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("hybrid_drive_reset_default_button")
                            ) {
                                Text("Kembalikan ke URL Google Drive Bawaan Super User Utama")
                            }
                        }

                        TextButton(
                            onClick = { showGuide = !showGuide },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("hybrid_drive_guide_toggle")
                        ) {
                            Icon(
                                imageVector = if (showGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (showGuide) "Sembunyikan Panduan Pasang" else "Lihat Panduan Pasang / Update Script Drive")
                        }

                        AnimatedVisibility(visible = showGuide) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Cara Aktifkan / Update Script Google Drive v2:",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text("1. Klik \"Salin Kode Apps Script Drive v2\" di atas.", style = MaterialTheme.typography.bodySmall)
                                    Text("2. Buka script.google.com → buka project lama (atau Project Baru) → ganti semua kode & Simpan.", style = MaterialTheme.typography.bodySmall)
                                    Text("3. Untuk update tanpa ubah URL: klik Deploy → Manage deployments → ikon Pensil (Edit) → Version: New version → Deploy.", style = MaterialTheme.typography.bodySmall)
                                    Text("4. Untuk pasang baru: Deploy → New deployment → Web app → Execute as: Me → Who has access: Anyone → tempel URL /exec lalu klik Simpan & Buat Folder Drive.", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // SAF Zero-Permission ZIP Backup & Restore for Local Media Vault
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderZip,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cadangan & Pindah HP (File ZIP)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Ekspor semua foto/video lokal menjadi 1 file .zip, atau pulihkan di HP baru tanpa izin penyimpanan khusus.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        exportZipLauncher.launch("BukuKredit_MediaVault_$stamp.zip")
                    },
                    enabled = !isExportingZip && stats.totalFileCount > 0,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("hybrid_export_zip_button")
                ) {
                    if (isExportingZip) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ekspor ZIP", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = {
                        importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                    },
                    enabled = !isImportingZip,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("hybrid_import_zip_button")
                ) {
                    if (isImportingZip) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pulihkan ZIP", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Foto lama yang sudah ada di Firestore tetap tampil normal otomatis (kompatibel penuh).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
                }
            }
        }
    }
}

@Composable
private fun VaultStatChip(
    label: String,
    value: String,
    subValue: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subValue,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HybridModeOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    return when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
