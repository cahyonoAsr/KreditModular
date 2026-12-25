package com.bukukredit.bukukredit.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.model.BuiltInFeatureGroup
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.ModuleTargetScope
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.RegisteredModuleTargetAccount
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.theme.LedgerTokens

enum class BuiltInModuleFilterChoice(val label: String) {
    ALL("Semua"),
    HIDDEN_ONLY("Disembunyikan"),
    UNINSTALLED_ONLY("Dicopot Permanen")
}

@Composable
fun BuiltInModuleFilterBar(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedGroup: BuiltInFeatureGroup?,
    showHiddenOnly: Boolean,
    totalCount: Int,
    hiddenForTargetCount: Int,
    onSelectAll: () -> Unit,
    onSelectHiddenOnly: () -> Unit,
    onSelectGroup: (BuiltInFeatureGroup) -> Unit,
    showUninstalledOnly: Boolean = false,
    uninstalledForTargetCount: Int = 0,
    onSelectUninstalledOnly: (() -> Unit)? = null,
    testTagPrefix: String = "module_filter",
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            singleLine = true,
            placeholder = { Text("Cari modul fitur (mis. Laporan, Printer, Chat...)") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Cari modul"
                )
            },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(
                        onClick = { onSearchQueryChange("") },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Hapus pencarian modul"
                        )
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${testTagPrefix}_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = selectedGroup == null && !showHiddenOnly && !showUninstalledOnly,
                onClick = onSelectAll,
                label = { Text("Semua ($totalCount)", maxLines = 1) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${testTagPrefix}_chip_all")
            )
            FilterChip(
                selected = showHiddenOnly,
                onClick = onSelectHiddenOnly,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("Sembunyi ($hiddenForTargetCount)", maxLines = 1) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${testTagPrefix}_chip_hidden")
            )
            if (onSelectUninstalledOnly != null) {
                FilterChip(
                    selected = showUninstalledOnly,
                    onClick = onSelectUninstalledOnly,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.DeleteForever,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Dicopot ($uninstalledForTargetCount)", maxLines = 1) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_chip_uninstalled")
                )
            }
            BuiltInFeatureGroup.entries.forEach { group ->
                FilterChip(
                    selected = selectedGroup == group && !showHiddenOnly && !showUninstalledOnly,
                    onClick = { onSelectGroup(group) },
                    label = { Text(group.labelId, maxLines = 1) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_chip_${group.name.lowercase()}")
                )
            }
        }
    }
}

@Composable
fun BuiltInModuleVisibilityCard(
    feature: BuiltInFeatureModule,
    data: LedgerWorkspaceData,
    selectedTarget: ModuleTargetSpec,
    registeredAccounts: List<RegisteredModuleTargetAccount>,
    hasExplicitRule: Boolean,
    isMutating: Boolean,
    switchTestTag: String,
    roleChipTagPrefix: String,
    onToggleForSelectedTarget: (Boolean) -> Unit,
    onToggleForRole: (WorkspaceRole, Boolean) -> Unit,
    onExport: () -> Unit,
    onEditJson: (() -> Unit)? = null,
    onDeleteExplicitRule: (() -> Unit)?,
    onPermanentUninstall: (() -> Unit)? = null,
    onReinstall: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val targetValid = selectedTarget.isValidSelection()
    val metaOverride = remember(data.installedModules, data.catalogModules, feature) {
        data.featureMetadataOverride(feature)
    }
    val displayTitle = metaOverride?.name ?: feature.title
    val displayDescription = metaOverride?.description ?: feature.description
    val previewEnabled = remember(data, feature, selectedTarget, registeredAccounts) {
        evaluateFeaturePreviewForTarget(data, feature, selectedTarget, registeredAccounts)
    }
    val previewUninstalled = remember(data, feature, selectedTarget, registeredAccounts) {
        evaluateFeatureUninstalledForTarget(data, feature, selectedTarget, registeredAccounts)
    }
    val superUserVisible = remember(data.installedModules, data.catalogModules, feature) {
        data.isFeatureEnabled(feature, forRole = WorkspaceRole.SUPER_USER, forIdentifiers = emptySet())
    }
    val userVisible = remember(data.installedModules, data.catalogModules, feature) {
        data.isFeatureEnabled(feature, forRole = WorkspaceRole.USER, forIdentifiers = emptySet())
    }
    val collectorVisible = remember(data.installedModules, data.catalogModules, feature) {
        data.isFeatureEnabled(feature, forRole = WorkspaceRole.COLEKTOR, forIdentifiers = emptySet())
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            width = 1.dp,
            color = if (previewEnabled) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
            }
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = feature.group.labelId,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        if (metaOverride != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "JSON v${metaOverride.version}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            if (metaOverride.customThemesCount > 0) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = "+${metaOverride.customThemesCount} Tema",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        if (previewUninstalled) {
                            Surface(
                                color = MaterialTheme.colorScheme.error,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "Dicopot Permanen",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onError,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        } else {
                            ModuleVisibilityBadge(visible = previewEnabled)
                        }
                    }
                    Text(
                        text = displayDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (previewUninstalled) {
                            "Status: Dicopot permanen untuk ${selectedTarget.summaryLabel()} — tekan 'Pasang Ulang' untuk mengaktifkan kembali."
                        } else if (hasExplicitRule) {
                            "Aturan eksplisit: ${selectedTarget.summaryLabel()}"
                        } else {
                            "Mengikuti warisan • Sasaran: ${selectedTarget.summaryLabel()}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (previewUninstalled) {
                            MaterialTheme.colorScheme.error
                        } else if (hasExplicitRule) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Switch(
                    checked = previewEnabled,
                    onCheckedChange = onToggleForSelectedTarget,
                    enabled = !isMutating && targetValid && !previewUninstalled,
                    modifier = Modifier.testTag(switchTestTag)
                )
            }

            // Quick 1-Tap Show/Hide Controls per Role (Super User, User, Kolektor)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Tampilkan / Sembunyikan per Peran:",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val roleStates = listOf(
                        Triple(WorkspaceRole.SUPER_USER, "Super User", superUserVisible),
                        Triple(WorkspaceRole.USER, "User", userVisible),
                        Triple(WorkspaceRole.COLEKTOR, "Kolektor", collectorVisible)
                    )
                    roleStates.forEach { (role, shortLabel, isShown) ->
                        FilterChip(
                            selected = isShown,
                            enabled = !isMutating,
                            onClick = { onToggleForRole(role, !isShown) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isShown) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                    contentDescription = if (isShown) {
                                        "Sembunyikan ${feature.title} untuk $shortLabel"
                                    } else {
                                        "Tampilkan ${feature.title} untuk $shortLabel"
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = "$shortLabel: ${if (isShown) "Tampil" else "Sembunyi"}",
                                    maxLines = 1
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LedgerTokens.InflowGreen.copy(alpha = 0.14f),
                                selectedLabelColor = LedgerTokens.InflowGreen,
                                selectedLeadingIconColor = LedgerTokens.InflowGreen,
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                                labelColor = MaterialTheme.colorScheme.onErrorContainer,
                                iconColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("${roleChipTagPrefix}_${role.name.lowercase()}_${feature.name.lowercase()}")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (previewUninstalled && onReinstall != null) {
                    Button(
                        onClick = onReinstall,
                        enabled = !isMutating && targetValid,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("reinstall_builtin_${feature.name.lowercase()}")
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Pasang Ulang")
                    }
                } else if (!previewUninstalled && onPermanentUninstall != null) {
                    OutlinedButton(
                        onClick = onPermanentUninstall,
                        enabled = !isMutating && targetValid,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("permanent_uninstall_builtin_${feature.name.lowercase()}")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteForever,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Copot Permanen", color = MaterialTheme.colorScheme.error)
                    }
                }
                OutlinedButton(
                    onClick = onExport,
                    enabled = targetValid,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Ekspor")
                }
                if (onEditJson != null) {
                    FilledTonalButton(
                        onClick = onEditJson,
                        enabled = !isMutating && targetValid,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("edit_builtin_json_${feature.name.lowercase()}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit JSON")
                    }
                }
                if (onDeleteExplicitRule != null) {
                    TextButton(
                        onClick = onDeleteExplicitRule,
                        enabled = !isMutating,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Hapus Aturan", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
fun ModuleVisibilityBadge(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = if (visible) {
        LedgerTokens.InflowGreen.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
    }
    val fg = if (visible) {
        LedgerTokens.InflowGreen
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = if (visible) "Tampil" else "Sembunyi",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fg
            )
        }
    }
}

internal fun singleRoleTargetSpec(role: WorkspaceRole): ModuleTargetSpec = ModuleTargetSpec(
    scope = ModuleTargetScope.BY_ROLE,
    roles = listOf(role.name)
)

internal fun evaluateFeatureUninstalledForTarget(
    data: LedgerWorkspaceData,
    feature: BuiltInFeatureModule,
    target: ModuleTargetSpec,
    registeredAccounts: List<RegisteredModuleTargetAccount>
): Boolean {
    val norm = target.normalized()
    return when (norm.scope) {
        ModuleTargetScope.ALL -> data.isFeatureUninstalled(
            feature = feature,
            forRole = WorkspaceRole.SUPER_USER,
            forIdentifiers = emptySet()
        )

        ModuleTargetScope.BY_ROLE -> {
            val previewRole = norm.roles.firstOrNull()?.let { rName ->
                WorkspaceRole.entries.firstOrNull { it.name == rName }
            } ?: WorkspaceRole.USER
            data.isFeatureUninstalled(
                feature = feature,
                forRole = previewRole,
                forIdentifiers = emptySet()
            )
        }

        ModuleTargetScope.BY_ACCOUNT -> {
            val firstKey = norm.accountKeys.firstOrNull().orEmpty()
            if (firstKey.isBlank()) {
                data.isFeatureUninstalled(feature)
            } else {
                val matchedAcct = registeredAccounts.firstOrNull {
                    it.key.equals(firstKey, ignoreCase = true)
                }
                val previewRole = matchedAcct?.role ?: WorkspaceRole.USER
                data.isFeatureUninstalled(
                    feature = feature,
                    forRole = previewRole,
                    forIdentifiers = setOf(firstKey.lowercase(), firstKey.lowercase().removePrefix("@"))
                )
            }
        }
    }
}
