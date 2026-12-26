package com.bukukredit.bukukredit.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.WarningAmber
import com.bukukredit.bukukredit.ui.theme.MonetAlertDialog as AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.ModuleTargetScope
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.RegisteredModuleTargetAccount
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.service.ModuleImpactReport
import com.bukukredit.bukukredit.service.ModulePackageCodec
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import java.io.ByteArrayOutputStream

@Composable
fun ModuleTargetSelectorCard(
    selectedTarget: ModuleTargetSpec,
    registeredAccounts: List<RegisteredModuleTargetAccount>,
    onTargetChanged: (ModuleTargetSpec) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Sasaran Distribusi Modul"
) {
    var accountQuery by remember { mutableStateOf("") }
    var manualAccountInput by remember { mutableStateOf("") }
    val normalizedTarget = remember(selectedTarget) { selectedTarget.normalized() }

    val filteredAccounts = remember(registeredAccounts, accountQuery) {
        val q = accountQuery.trim().lowercase()
        if (q.isEmpty()) {
            registeredAccounts
        } else {
            registeredAccounts.filter { acct ->
                acct.displayName.lowercase().contains(q) ||
                    acct.subtitle.lowercase().contains(q) ||
                    acct.key.lowercase().contains(q) ||
                    acct.role.labelId.lowercase().contains(q)
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
        ),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = normalizedTarget.scope == ModuleTargetScope.ALL,
                    onClick = {
                        onTargetChanged(ModuleTargetSpec(scope = ModuleTargetScope.ALL))
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Semua Akun", maxLines = 1) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("module_target_scope_all")
                )
                FilterChip(
                    selected = normalizedTarget.scope == ModuleTargetScope.BY_ROLE,
                    onClick = {
                        val defaultRoles = normalizedTarget.roles.ifEmpty { listOf(WorkspaceRole.USER.name) }
                        onTargetChanged(
                            ModuleTargetSpec(
                                scope = ModuleTargetScope.BY_ROLE,
                                roles = defaultRoles
                            ).normalized()
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Peran Terdaftar", maxLines = 1) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("module_target_scope_role")
                )
                FilterChip(
                    selected = normalizedTarget.scope == ModuleTargetScope.BY_ACCOUNT,
                    onClick = {
                        onTargetChanged(
                            ModuleTargetSpec(
                                scope = ModuleTargetScope.BY_ACCOUNT,
                                accountKeys = normalizedTarget.accountKeys
                            ).normalized()
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.PersonSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Akun Spesifik", maxLines = 1) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("module_target_scope_account")
                )
            }

            when (normalizedTarget.scope) {
                ModuleTargetScope.ALL -> {
                    Text(
                        text = "Berlaku otomatis untuk seluruh akun terdaftar (Super User, User, dan Kolektor).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                ModuleTargetScope.BY_ROLE -> {
                    val roleOptions = remember {
                        listOf(
                            WorkspaceRole.SUPER_USER to "Super User",
                            WorkspaceRole.USER to "User / Admin Toko",
                            WorkspaceRole.COLEKTOR to "Kolektor Lapangan"
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        roleOptions.forEach { (role, label) ->
                            val selected = normalizedTarget.roles.contains(role.name)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val updated = normalizedTarget.roles.toMutableList()
                                    if (selected) updated.remove(role.name) else updated.add(role.name)
                                    onTargetChanged(
                                        normalizedTarget.copy(roles = updated).normalized()
                                    )
                                },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("module_target_role_${role.name.lowercase()}")
                            )
                        }
                    }
                    if (!normalizedTarget.isValidSelection()) {
                        Text(
                            text = "Pilih minimal 1 peran terdaftar.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                ModuleTargetScope.BY_ACCOUNT -> {
                    OutlinedTextField(
                        value = accountQuery,
                        onValueChange = { accountQuery = it },
                        label = { Text("Cari Super User, User, atau Kolektor") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (filteredAccounts.isEmpty()) {
                        Text(
                            text = "Tidak ada akun terdaftar yang cocok dengan pencarian.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 170.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            filteredAccounts.forEach { acct ->
                                val isChecked = normalizedTarget.accountKeys.any {
                                    it.equals(acct.key, ignoreCase = true) ||
                                        it.removePrefix("@").equals(acct.key.removePrefix("@"), ignoreCase = true)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            val updated = normalizedTarget.accountKeys.toMutableList()
                                            if (isChecked) {
                                                updated.removeAll { it.equals(acct.key, ignoreCase = true) }
                                            } else {
                                                updated.add(acct.key)
                                            }
                                            onTargetChanged(
                                                normalizedTarget.copy(accountKeys = updated).normalized()
                                            )
                                        }
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = null
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = acct.displayName,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Surface(
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    text = acct.role.labelId,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                            if (!acct.active) {
                                                Surface(
                                                    color = MaterialTheme.colorScheme.errorContainer,
                                                    shape = RoundedCornerShape(999.dp)
                                                ) {
                                                    Text(
                                                        text = "Nonaktif",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = acct.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = manualAccountInput,
                            onValueChange = { manualAccountInput = it },
                            label = { Text("Tambah email / @username manual") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                val clean = manualAccountInput.trim().lowercase()
                                if (clean.isNotEmpty()) {
                                    val updated = (normalizedTarget.accountKeys + clean).distinct()
                                    onTargetChanged(normalizedTarget.copy(accountKeys = updated).normalized())
                                    manualAccountInput = ""
                                }
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Tambah")
                        }
                    }

                    if (normalizedTarget.accountKeys.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            normalizedTarget.accountKeys.forEach { key ->
                                FilterChip(
                                    selected = true,
                                    onClick = {
                                        onTargetChanged(
                                            normalizedTarget.copy(
                                                accountKeys = normalizedTarget.accountKeys.filterNot { it == key }
                                            ).normalized()
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(Icons.Rounded.Close, contentDescription = "Hapus akun $key", modifier = Modifier.size(14.dp))
                                    },
                                    label = { Text(key, maxLines = 1) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Pilih minimal 1 akun terdaftar atau masukkan email/@username.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ModuleTargetPickerDialog(
    title: String,
    initialTarget: ModuleTargetSpec,
    registeredAccounts: List<RegisteredModuleTargetAccount>,
    isMutating: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (ModuleTargetSpec) -> Unit
) {
    var targetSpec by remember(initialTarget) { mutableStateOf(initialTarget.normalized()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Atur Sasaran: $title",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                ModuleTargetSelectorCard(
                    selectedTarget = targetSpec,
                    registeredAccounts = registeredAccounts,
                    onTargetChanged = { targetSpec = it },
                    title = "Pilih Akun / Peran Sasaran"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(targetSpec.normalized()) },
                enabled = !isMutating && targetSpec.isValidSelection(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_module_target_button")
            ) {
                Text("Simpan Sasaran")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun ModuleJsonEditorDialog(
    initialJson: String,
    initialTarget: ModuleTargetSpec,
    selectedSampleCategory: AppModuleCategory,
    registeredAccounts: List<RegisteredModuleTargetAccount>,
    isMasterMode: Boolean,
    isMutating: Boolean,
    onSampleCategorySelected: (AppModuleCategory) -> Unit,
    onExportJson: (suggestedFileName: String, jsonContent: String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (rawJson: String, target: ModuleTargetSpec, publishToCloud: Boolean, alsoInstallToOwn: Boolean) -> Unit
) {
    var jsonText by remember(initialJson) { mutableStateOf(initialJson) }
    var targetSpec by remember(initialTarget) { mutableStateOf(initialTarget.normalized()) }
    var publishToCloud by remember(isMasterMode) { mutableStateOf(isMasterMode) }
    var alsoInstallToOwn by remember { mutableStateOf(true) }

    val parseBundleResult = remember(jsonText) { ModulePackageCodec.parsePackageOrBundleJson(jsonText) }
    val parsedList = parseBundleResult.getOrNull().orEmpty()
    val parsedSingle = parsedList.singleOrNull()
    val isBundle = parsedList.size > 1
    val parseErr = parseBundleResult.exceptionOrNull()?.localizedMessage

    val editableCategories = remember {
        AppModuleCategory.entries.toList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (publishToCloud) "Terbitkan Paket Modul JSON" else "Pasang Modul JSON (.bkmod)",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Pilih contoh paket modul (mendukung 1 modul atau bundel banyak modul):",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    editableCategories.forEach { cat ->
                        FilterChip(
                            selected = selectedSampleCategory == cat,
                            onClick = { onSampleCategorySelected(cat) },
                            label = { Text(cat.labelId, maxLines = 1) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    label = { Text("Isi Paket JSON Modul / Bundel") },
                    minLines = 5,
                    maxLines = 9,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("module_json_input")
                )

                ModuleTargetSelectorCard(
                    selectedTarget = targetSpec,
                    registeredAccounts = registeredAccounts,
                    onTargetChanged = { targetSpec = it },
                    title = "Sasaran Modul"
                )

                if (parsedList.isNotEmpty()) {
                    val singleSummary = parsedSingle?.let { p ->
                        val ft = p.payload as? ModulePackageCodec.ModulePayload.FeatureToggle
                        val extraThemes = ft?.customCoverThemes?.size ?: 0
                        val coverCount = ft?.coverThemes?.size ?: 0
                        val extraNote = when {
                            extraThemes > 0 && coverCount > 0 -> " • $coverCount tema bawaan + $extraThemes tema JSON"
                            extraThemes > 0 -> " • +$extraThemes tema animasi JSON"
                            coverCount > 0 -> " • $coverCount tema aktif"
                            else -> ""
                        }
                        "${p.category.labelId} • ${targetSpec.summaryLabel()}$extraNote"
                    } ?: "Bundel: ${parsedList.joinToString(", ") { it.name }.take(90)} • ${targetSpec.summaryLabel()}"

                    Surface(
                        color = LedgerTokens.InflowGreen.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (isBundle) {
                                    "Valid: ${parsedList.size} modul JSON siap diterapkan sekaligus"
                                } else {
                                    val p = parsedSingle!!
                                    "Valid: ${p.name} (v${p.version})"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = LedgerTokens.InflowGreen
                            )
                            Text(
                                text = singleSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            if (parsedSingle != null) {
                                val exportPayload = parsedSingle.withTarget(targetSpec).normalizedJson
                                onExportJson("${parsedSingle.moduleKey}.bkmod.json", exportPayload)
                            } else {
                                onExportJson("bukukredit_bundle_${parsedList.size}modul.bkmod.json", jsonText)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBundle) "Ekspor Bundel Ini (.bkmod.json)" else "Ekspor Paket Ini (.bkmod.json)")
                    }
                } else if (!parseErr.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = parseErr,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { publishToCloud = !publishToCloud }
                ) {
                    Checkbox(
                        checked = publishToCloud,
                        onCheckedChange = { publishToCloud = it }
                    )
                    Text(
                        text = "Terbitkan ke Katalog Cloud (berlaku live sesuai sasaran tanpa update APK)",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (publishToCloud) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { alsoInstallToOwn = !alsoInstallToOwn }
                    ) {
                        Checkbox(
                            checked = alsoInstallToOwn,
                            onCheckedChange = { alsoInstallToOwn = it }
                        )
                        Text(
                            text = "Terapkan langsung ke perangkat & toko ini seketika",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normTarget = targetSpec.normalized()
                    val finalJson = if (parsedSingle != null) {
                        parsedSingle.withTarget(normTarget).normalizedJson
                    } else {
                        jsonText
                    }
                    onConfirm(finalJson, normTarget, publishToCloud, alsoInstallToOwn)
                },
                enabled = !isMutating && parsedList.isNotEmpty() && targetSpec.isValidSelection(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_module_json_button")
            ) {
                Text(
                    when {
                        isBundle && publishToCloud -> "Terbitkan (${parsedList.size})"
                        isBundle -> "Pasang (${parsedList.size})"
                        publishToCloud -> "Terbitkan"
                        else -> "Pasang Lokal"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun ModuleDependencyWarningDialog(
    report: ModuleImpactReport,
    isMutating: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("module_dependency_warning_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = "Peringatan Keterhubungan Modul",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Peringatan Ketergantungan Modul",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${report.actionLabel}: ${report.subjectTitle}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Sasaran: ${report.targetSummary}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        if (report.summaryNote.isNotBlank()) {
                            Text(
                                text = report.summaryNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (report.connectedItems.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Link,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Terhubung Dengan Modul / Data Lain:",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            report.connectedItems.forEach { item ->
                                Text(
                                    text = "• $item",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                if (report.unavailableFeatures.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Fitur yang Tidak Bisa Digunakan:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            report.unavailableFeatures.forEach { feat ->
                                Text(
                                    text = "• $feat",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isMutating,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_dependency_action_button")
            ) {
                Text(if (report.isDeleteAction) "Tetap Hapus" else "Tetap Lanjutkan")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Batal")
            }
        }
    )
}

internal fun evaluateFeaturePreviewForTarget(
    data: LedgerWorkspaceData,
    feature: BuiltInFeatureModule,
    target: ModuleTargetSpec,
    registeredAccounts: List<RegisteredModuleTargetAccount>
): Boolean {
    val norm = target.normalized()
    return when (norm.scope) {
        ModuleTargetScope.ALL -> data.isFeatureEnabled(
            feature = feature,
            forRole = WorkspaceRole.SUPER_USER,
            forIdentifiers = emptySet()
        )

        ModuleTargetScope.BY_ROLE -> {
            val previewRole = norm.roles.firstOrNull()?.let { rName ->
                WorkspaceRole.entries.firstOrNull { it.name == rName }
            } ?: WorkspaceRole.USER
            data.isFeatureEnabled(
                feature = feature,
                forRole = previewRole,
                forIdentifiers = emptySet()
            )
        }

        ModuleTargetScope.BY_ACCOUNT -> {
            val firstKey = norm.accountKeys.firstOrNull().orEmpty()
            if (firstKey.isBlank()) {
                data.isFeatureEnabled(feature)
            } else {
                val matchedAcct = registeredAccounts.firstOrNull {
                    it.key.equals(firstKey, ignoreCase = true)
                }
                val previewRole = matchedAcct?.role ?: WorkspaceRole.USER
                data.isFeatureEnabled(
                    feature = feature,
                    forRole = previewRole,
                    forIdentifiers = setOf(firstKey.lowercase(), firstKey.lowercase().removePrefix("@"))
                )
            }
        }
    }
}

internal fun readModuleJsonUri(context: Context, uri: Uri): Result<String> {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(4096)
            val out = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                require(total <= ModulePackageCodec.MAX_BUNDLE_BYTES) {
                    "Ukuran file melebihi batas maksimal 256 KB."
                }
                out.write(buffer, 0, read)
            }
            out.toString(Charsets.UTF_8.name())
        } ?: throw IllegalStateException("File modul tidak dapat dibuka.")
    }
}

internal fun writeModuleJsonUri(context: Context, uri: Uri, content: String): Result<Unit> {
    return runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: throw IllegalStateException("Gagal menulis file modul.")
    }
}
