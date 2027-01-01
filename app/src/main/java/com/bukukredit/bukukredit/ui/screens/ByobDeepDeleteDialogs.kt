package com.bukukredit.bukukredit.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.firebase.AutoByobRegistrationOrchestrator
import com.bukukredit.bukukredit.data.firebase.FirebaseProjectCleanupEngine
import com.bukukredit.bukukredit.data.firebase.TenantFirebaseManager
import com.bukukredit.bukukredit.data.model.ByobPoolServer
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.ui.theme.MonetAlertDialog as AlertDialog
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Tahap 1 Confirmation & Execution Dialog:
 * Permanently deletes a Super User AND wipes 100% of their database:
 * - Always wipes all Master Firestore workspace collections & subcollections + control-plane records.
 * - If assigned to a shared BYOB Pool server: wipes ONLY this user's workspace inside that Pool
 *   server via Firestore REST API (preserving other users sharing the Pool).
 * - If assigned to an exclusive dedicated BYOB Firebase project (non-Pool, unshared): permanently
 *   deletes both the Firestore database AND the dedicated Firebase/GCP project.
 */
@Composable
fun DeleteSuperUserWithDatabaseDialog(
    target: SuperUserLicense,
    allLicenses: List<SuperUserLicense>,
    byobPoolServers: List<ByobPoolServer>,
    onConfirmDeleteMasterAndComplete: () -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val hasByob = target.hasCustomFirebaseBackend() &&
        target.firebaseProjectId.isNotBlank() &&
        !target.firebaseProjectId.equals(AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID, ignoreCase = true)
    val cleanPid = target.firebaseProjectId.trim().lowercase()
    val isSharedPool = hasByob && byobPoolServers.any {
        it.firebaseProjectId.equals(cleanPid, ignoreCase = true)
    }
    val otherLicensesOnSameProject = if (hasByob) {
        allLicenses.count {
            it.id != target.id && it.firebaseProjectId.equals(cleanPid, ignoreCase = true)
        }
    } else {
        0
    }
    val shouldDeleteEntireDedicatedProject = hasByob && !isSharedPool && otherLicensesOnSameProject == 0

    var isRunning by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("") }
    var cloudError by remember { mutableStateOf<String?>(null) }

    fun executeCloudWipeWithToken(token: String) {
        scope.launch {
            isRunning = true
            cloudError = null
            if (shouldDeleteEntireDedicatedProject) {
                progressText = "Menghapus proyek Firebase & database '$cleanPid'..."
                val res = FirebaseProjectCleanupEngine.deleteFirebaseProjectAndDatabase(
                    accessToken = token,
                    projectId = cleanPid,
                    databaseId = target.firebaseDatabaseId.ifBlank { "(default)" },
                    onStatus = { msg -> progressText = msg }
                )
                target.toTenantFirebaseBackendConfig()?.let { cfg ->
                    TenantFirebaseManager.resetTenantAppInstance(context, cfg)
                }
                if (res.projectDeleted) {
                    progressText = "Menghapus seluruh data Master & lisensi ${target.email}..."
                    onMessage(res.detail)
                    onConfirmDeleteMasterAndComplete()
                    isRunning = false
                    onDismiss()
                } else {
                    isRunning = false
                    cloudError = res.detail
                }
            } else {
                progressText = "Menghapus seluruh database milik ${target.email} di server '$cleanPid'..."
                val res = FirebaseProjectCleanupEngine.wipeUserWorkspaceViaFirestoreRest(
                    accessToken = token,
                    projectId = cleanPid,
                    databaseId = target.firebaseDatabaseId.ifBlank { "(default)" },
                    targetEmail = target.email,
                    onStatus = { msg -> progressText = msg }
                )
                if (res.success) {
                    progressText = "Menghapus seluruh data Master & lisensi ${target.email}..."
                    onMessage(res.detail)
                    onConfirmDeleteMasterAndComplete()
                    isRunning = false
                    onDismiss()
                } else {
                    isRunning = false
                    cloudError = res.detail
                }
            }
        }
    }

    val cloudAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            runCatching {
                Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(result.data)
            }.onSuccess { authRes ->
                val token = authRes.accessToken.orEmpty()
                if (token.isNotBlank()) {
                    executeCloudWipeWithToken(token)
                } else {
                    isRunning = false
                    cloudError = "Token otorisasi Google Cloud tidak diterima."
                }
            }.onFailure { err ->
                isRunning = false
                cloudError = err.localizedMessage ?: "Otorisasi Google Cloud gagal."
            }
        } else {
            isRunning = false
            cloudError = "Otorisasi Google Cloud dibatalkan."
        }
    }

    fun startFullDelete() {
        if (isRunning) return
        if (!hasByob) {
            onConfirmDeleteMasterAndComplete()
            onDismiss()
            return
        }
        scope.launch {
            isRunning = true
            cloudError = null
            progressText = "Meminta izin Google Cloud untuk membersihkan database '$cleanPid'..."
            runCatching {
                val req = AutoByobRegistrationOrchestrator.buildGoogleCloudAuthorizationRequest()
                Identity.getAuthorizationClient(context).authorize(req).await()
            }.onSuccess { authRes ->
                if (authRes.hasResolution()) {
                    val sender = authRes.pendingIntent?.intentSender
                    if (sender != null) {
                        cloudAuthLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    } else {
                        isRunning = false
                        cloudError = "Dialog izin Google Cloud tidak tersedia."
                    }
                } else {
                    val token = authRes.accessToken.orEmpty()
                    if (token.isNotBlank()) {
                        executeCloudWipeWithToken(token)
                    } else {
                        isRunning = false
                        cloudError = "Token Google Cloud kosong."
                    }
                }
            }.onFailure { err ->
                isRunning = false
                cloudError = err.localizedMessage ?: "Gagal meminta izin Google Cloud."
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteForever,
                contentDescription = "Hapus Super User dan Database",
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = "Hapus Super User & Semua Database?",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Akun ${target.displayName.ifBlank { target.email }} (${target.email}) akan dihapus permanen beserta SELURUH database usahanya (pelanggan, produk, kredit, pembayaran, staf, pengaturan, obrolan & lisensi).",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (hasByob) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (shouldDeleteEntireDedicatedProject) {
                                    "Server BYOB khusus '$cleanPid' (tidak dipakai akun lain) beserta seluruh database Firestore-nya akan ikut dihapus permanen di Google Cloud."
                                } else {
                                    "Seluruh data milik ${target.email} di dalam server Pool '$cleanPid' akan dihapus bersih tanpa mengganggu pengguna lain pada server Pool tersebut."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
                if (isRunning) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = progressText.ifBlank { "Menghapus database..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (!cloudError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = cloudError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            OutlinedButton(
                                onClick = {
                                    onConfirmDeleteMasterAndComplete()
                                    onDismiss()
                                },
                                enabled = !isRunning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("super_admin_force_delete_master_only_button")
                            ) {
                                Text("Tetap Hapus Lisensi & Database Master")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { startFullDelete() },
                enabled = !isRunning,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("super_admin_confirm_delete_user_button")
            ) {
                Text(if (isRunning) "Menghapus..." else "Hapus Semua Permanen")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isRunning,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}

/**
 * Tahap 2 Confirmation & Execution Dialog:
 * Permanently deletes a BYOB Pool Server AND deletes its Google Cloud / Firebase project +
 * Firestore database, then removes the Pool entry and detaches all licenses/routes referencing it.
 */
@Composable
fun DeleteByobPoolServerDialog(
    server: ByobPoolServer,
    assignedTenantCount: Int,
    onConfirmDeletePoolRecord: () -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cleanPid = server.firebaseProjectId.trim().lowercase()
    val canDeleteCloudProject = FirebaseProjectCleanupEngine.isDeletableExternalProject(cleanPid)

    var isRunning by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("") }
    var cloudError by remember { mutableStateOf<String?>(null) }

    fun executeCloudProjectDelete(token: String) {
        scope.launch {
            isRunning = true
            cloudError = null
            progressText = "Menghapus database & proyek Firebase '$cleanPid'..."
            val res = FirebaseProjectCleanupEngine.deleteFirebaseProjectAndDatabase(
                accessToken = token,
                projectId = cleanPid,
                databaseId = server.firebaseDatabaseId.ifBlank { "(default)" },
                onStatus = { msg -> progressText = msg }
            )
            TenantFirebaseManager.resetTenantAppInstance(context, server.toTenantFirebaseBackendConfig())
            if (res.projectDeleted) {
                onMessage(res.detail)
                onConfirmDeletePoolRecord()
                isRunning = false
                onDismiss()
            } else {
                isRunning = false
                cloudError = res.detail
            }
        }
    }

    val cloudAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            runCatching {
                Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(result.data)
            }.onSuccess { authRes ->
                val token = authRes.accessToken.orEmpty()
                if (token.isNotBlank()) {
                    executeCloudProjectDelete(token)
                } else {
                    isRunning = false
                    cloudError = "Token otorisasi Google Cloud tidak diterima."
                }
            }.onFailure { err ->
                isRunning = false
                cloudError = err.localizedMessage ?: "Otorisasi Google Cloud gagal."
            }
        } else {
            isRunning = false
            cloudError = "Otorisasi Google Cloud dibatalkan."
        }
    }

    fun startDeletePoolAndProject() {
        if (isRunning) return
        if (!canDeleteCloudProject) {
            onConfirmDeletePoolRecord()
            onDismiss()
            return
        }
        scope.launch {
            isRunning = true
            cloudError = null
            progressText = "Meminta izin Google Cloud untuk menghapus proyek '$cleanPid'..."
            runCatching {
                val req = AutoByobRegistrationOrchestrator.buildGoogleCloudAuthorizationRequest()
                Identity.getAuthorizationClient(context).authorize(req).await()
            }.onSuccess { authRes ->
                if (authRes.hasResolution()) {
                    val sender = authRes.pendingIntent?.intentSender
                    if (sender != null) {
                        cloudAuthLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    } else {
                        isRunning = false
                        cloudError = "Dialog izin Google Cloud tidak tersedia."
                    }
                } else {
                    val token = authRes.accessToken.orEmpty()
                    if (token.isNotBlank()) {
                        executeCloudProjectDelete(token)
                    } else {
                        isRunning = false
                        cloudError = "Token Google Cloud kosong."
                    }
                }
            }.onFailure { err ->
                isRunning = false
                cloudError = err.localizedMessage ?: "Gagal meminta izin Google Cloud."
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteForever,
                contentDescription = "Hapus Server Pool dan Proyek Firebase",
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = "Hapus Server Pool & Proyek Database?",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Server ${server.firebaseBackendLabel.ifBlank { cleanPid }} ($cleanPid) akan dihapus dari daftar Pool Auto-BYOB sekaligus MENGHAPUS PERMANEN proyek Firebase dan seluruh database Firestore di Google Cloud.",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (assignedTenantCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Saat ini ada $assignedTenantCount akun Super User yang terhubung ke server ini. Routing mereka otomatis akan dilepas agar tidak macet ke proyek yang sudah dihapus.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
                if (isRunning) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = progressText.ifBlank { "Menghapus proyek Firebase..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (!cloudError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = cloudError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            OutlinedButton(
                                onClick = {
                                    onConfirmDeletePoolRecord()
                                    onDismiss()
                                },
                                enabled = !isRunning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("sa_pool_force_delete_registry_only_button")
                            ) {
                                Text("Hapus dari Daftar Pool Saja")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { startDeletePoolAndProject() },
                enabled = !isRunning,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("sa_pool_confirm_delete_project_button")
            ) {
                Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isRunning) "Menghapus..." else "Hapus Proyek & Database")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isRunning,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}
