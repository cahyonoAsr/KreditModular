package com.bukukredit.bukukredit.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Tune
import com.bukukredit.bukukredit.ui.theme.MonetAlertDialog as AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.ArchivedModuleRecord
import com.bukukredit.bukukredit.data.model.BuiltInFeatureGroup
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.service.ModuleDependencyAnalyzer
import com.bukukredit.bukukredit.service.ModuleImpactReport
import com.bukukredit.bukukredit.service.ModulePackageCodec
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.theme.BindScrollPerformanceGate
import com.bukukredit.bukukredit.ui.theme.LocalFloatingTopHeaderClearance
import com.bukukredit.bukukredit.ui.theme.TOP_CONTENT_GAP_1MM_DP
import com.bukukredit.bukukredit.ui.theme.rememberSmoothVerticalFlingBehavior

@Composable
fun SuperAdminModulesTab(
    data: LedgerWorkspaceData,
    isMutating: Boolean,
    onPublishCatalogModule: (rawJson: String, target: ModuleTargetSpec, alsoInstallToOwn: Boolean, onDone: () -> Unit) -> Unit,
    onToggleCatalogModuleActive: (AppCatalogModule, Boolean) -> Unit,
    onUpdateCatalogModuleTarget: (AppCatalogModule, ModuleTargetSpec, (Boolean, String) -> Unit) -> Unit,
    onDeleteCatalogModule: (AppCatalogModule) -> Unit,
    onToggleBuiltInFeature: (BuiltInFeatureModule, Boolean, ModuleTargetSpec) -> Unit,
    onPermanentUninstallBuiltIn: (BuiltInFeatureModule, ModuleTargetSpec) -> Unit = { _, _ -> },
    onReinstallBuiltIn: (BuiltInFeatureModule, ModuleTargetSpec) -> Unit = { _, _ -> },
    onPermanentUninstallCatalogModule: (AppCatalogModule) -> Unit = onDeleteCatalogModule,
    onReinstallArchivedModule: (ArchivedModuleRecord, Boolean, (Boolean, String) -> Unit) -> Unit = { _, _, cb -> cb(false, "") },
    onDeleteArchivedModuleForever: (String) -> Unit = {},
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val registeredAccounts = remember(
        data.superUserLicenses,
        data.allSuperUserRequests,
        data.allStaffAccounts,
        data.members,
        data.profile
    ) { data.registeredTargetAccounts() }

    var showCreateDialog by remember { mutableStateOf(false) }
    var editorJsonText by remember {
        mutableStateOf(ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CALCULATOR_PRESET))
    }
    var editorInitialTarget by remember { mutableStateOf(ModuleTargetSpec()) }
    var sampleCategory by remember { mutableStateOf(AppModuleCategory.CALCULATOR_PRESET) }
    var inspectedJson by remember { mutableStateOf<Pair<String, String>?>(null) }
    var retargetingCatalog by remember { mutableStateOf<AppCatalogModule?>(null) }
    var featureTargetSpec by remember { mutableStateOf(ModuleTargetSpec()) }
    var featureSearchQuery by remember { mutableStateOf("") }
    var selectedFeatureGroup by remember { mutableStateOf<BuiltInFeatureGroup?>(null) }
    var showHiddenFeaturesOnly by remember { mutableStateOf(false) }
    var showUninstalledFeaturesOnly by remember { mutableStateOf(false) }
    var pendingExportContent by remember { mutableStateOf<String?>(null) }
    var pendingImpactAction by remember { mutableStateOf<Pair<ModuleImpactReport, () -> Unit>?>(null) }

    val hiddenFeaturesCount = remember(data, featureTargetSpec, registeredAccounts) {
        BuiltInFeatureModule.entries.count { feat ->
            !evaluateFeaturePreviewForTarget(data, feat, featureTargetSpec, registeredAccounts) &&
                !evaluateFeatureUninstalledForTarget(data, feat, featureTargetSpec, registeredAccounts)
        }
    }
    val uninstalledFeaturesCount = remember(data, featureTargetSpec, registeredAccounts) {
        BuiltInFeatureModule.entries.count { feat ->
            evaluateFeatureUninstalledForTarget(data, feat, featureTargetSpec, registeredAccounts)
        }
    }
    val filteredBuiltInFeatures = remember(
        featureSearchQuery,
        selectedFeatureGroup,
        showHiddenFeaturesOnly,
        showUninstalledFeaturesOnly,
        data,
        featureTargetSpec,
        registeredAccounts
    ) {
        val q = featureSearchQuery.trim().lowercase()
        BuiltInFeatureModule.entries.filter { feat ->
            val matchesQuery = q.isEmpty() ||
                feat.title.lowercase().contains(q) ||
                feat.description.lowercase().contains(q) ||
                feat.group.labelId.lowercase().contains(q)
            val matchesGroup = selectedFeatureGroup == null || feat.group == selectedFeatureGroup
            val isUninstalled = evaluateFeatureUninstalledForTarget(data, feat, featureTargetSpec, registeredAccounts)
            val matchesHidden = !showHiddenFeaturesOnly ||
                (!evaluateFeaturePreviewForTarget(data, feat, featureTargetSpec, registeredAccounts) && !isUninstalled)
            val matchesUninstalled = !showUninstalledFeaturesOnly || isUninstalled
            matchesQuery && matchesGroup && matchesHidden && matchesUninstalled
        }
    }

    fun confirmWithImpactCheck(report: ModuleImpactReport, proceed: () -> Unit) {
        if (report.shouldWarn) {
            pendingImpactAction = report to proceed
        } else {
            proceed()
        }
    }

    val openModuleFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            readModuleJsonUri(context, uri).onSuccess { rawJson ->
                val check = ModulePackageCodec.parsePackageOrBundleJson(rawJson)
                if (check.isSuccess) {
                    val parsedList = check.getOrThrow()
                    if (parsedList.size == 1) {
                        val parsed = parsedList.first()
                        editorJsonText = parsed.normalizedJson
                        editorInitialTarget = parsed.target
                        sampleCategory = parsed.category
                    } else {
                        editorJsonText = rawJson.trim()
                        editorInitialTarget = parsedList.firstOrNull()?.target ?: ModuleTargetSpec()
                    }
                    showCreateDialog = true
                } else {
                    onMessage(check.exceptionOrNull()?.localizedMessage ?: "File modul tidak valid.")
                }
            }.onFailure { err ->
                onMessage(err.localizedMessage ?: "Gagal membaca file modul.")
            }
        }
    }

    val exportModuleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val content = pendingExportContent
        pendingExportContent = null
        if (uri != null && content != null) {
            writeModuleJsonUri(context, uri, content)
                .onSuccess { onMessage("File paket modul berhasil diekspor.") }
                .onFailure { onMessage(it.localizedMessage ?: "Gagal mengekspor modul.") }
        }
    }

    val listState = rememberLazyListState()
    BindScrollPerformanceGate(listState)
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("super_admin_modules_list"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = LocalFloatingTopHeaderClearance.current + TOP_CONTENT_GAP_1MM_DP,
            bottom = 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberSmoothVerticalFlingBehavior()
    ) {
        item(key = "admin_module_hero") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Distribusi Modul Cloud (Play-Compliant)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Terbitkan, ubah sasaran (Semua / Super User / User / Kolektor / Akun), ekspor, atau hapus modul tanpa update APK.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                openModuleFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            enabled = !isMutating,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("admin_upload_module_file_button")
                        ) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Upload File")
                        }
                        FilledTonalButton(
                            onClick = {
                                editorJsonText = ModulePackageCodec.sampleTemplateJson(sampleCategory)
                                editorInitialTarget = ModuleTargetSpec()
                                showCreateDialog = true
                            },
                            enabled = !isMutating,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("admin_create_module_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Buat Paket")
                        }
                    }
                }
            }
        }

        item(key = "admin_feature_switch_targeting") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Kontrol Tampilan Modul Bawaan (${BuiltInFeatureModule.entries.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                ModuleTargetSelectorCard(
                    selectedTarget = featureTargetSpec,
                    registeredAccounts = registeredAccounts,
                    onTargetChanged = { featureTargetSpec = it },
                    title = "Sasaran Tampil / Sembunyi Modul"
                )
                BuiltInModuleFilterBar(
                    searchQuery = featureSearchQuery,
                    onSearchQueryChange = { featureSearchQuery = it },
                    selectedGroup = selectedFeatureGroup,
                    showHiddenOnly = showHiddenFeaturesOnly,
                    showUninstalledOnly = showUninstalledFeaturesOnly,
                    totalCount = BuiltInFeatureModule.entries.size,
                    hiddenForTargetCount = hiddenFeaturesCount,
                    uninstalledForTargetCount = uninstalledFeaturesCount,
                    onSelectAll = {
                        selectedFeatureGroup = null
                        showHiddenFeaturesOnly = false
                        showUninstalledFeaturesOnly = false
                    },
                    onSelectHiddenOnly = {
                        showHiddenFeaturesOnly = true
                        showUninstalledFeaturesOnly = false
                        selectedFeatureGroup = null
                    },
                    onSelectUninstalledOnly = {
                        showUninstalledFeaturesOnly = true
                        showHiddenFeaturesOnly = false
                        selectedFeatureGroup = null
                    },
                    onSelectGroup = { grp ->
                        showHiddenFeaturesOnly = false
                        showUninstalledFeaturesOnly = false
                        selectedFeatureGroup = if (selectedFeatureGroup == grp) null else grp
                    },
                    testTagPrefix = "admin_module_filter"
                )
            }
        }

        if (filteredBuiltInFeatures.isEmpty()) {
            item(key = "admin_feat_empty_filter") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Tidak ada modul yang cocok dengan filter atau pencarian saat ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(filteredBuiltInFeatures, key = { "admin_feat_${it.docId}" }) { feature ->
                val previewEnabled = remember(data, feature, featureTargetSpec, registeredAccounts) {
                    evaluateFeaturePreviewForTarget(data, feature, featureTargetSpec, registeredAccounts)
                }
                val expectedRuleKey = remember(feature, featureTargetSpec) {
                    ModulePackageCodec.buildFeatureRuleModuleKey(feature, featureTargetSpec)
                }
                val explicitCatalogRule = remember(data.catalogModules, expectedRuleKey) {
                    data.catalogModules.firstOrNull { it.id == expectedRuleKey || it.moduleKey == expectedRuleKey }
                }
                BuiltInModuleVisibilityCard(
                    feature = feature,
                    data = data,
                    selectedTarget = featureTargetSpec,
                    registeredAccounts = registeredAccounts,
                    hasExplicitRule = explicitCatalogRule != null,
                    isMutating = isMutating,
                    switchTestTag = "admin_builtin_switch_${feature.name.lowercase()}",
                    roleChipTagPrefix = "admin_role_vis",
                    onToggleForSelectedTarget = { checked ->
                        val needsCheck = !checked ||
                            feature == BuiltInFeatureModule.OFFLINE_ONLY_MODE ||
                            feature == BuiltInFeatureModule.ONLINE_ONLY_MODE
                        if (needsCheck) {
                            confirmWithImpactCheck(
                                ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
                                    feature = feature,
                                    isDeleteRule = false,
                                    targetTurningEnabled = checked,
                                    target = featureTargetSpec,
                                    data = data
                                )
                            ) {
                                onToggleBuiltInFeature(feature, checked, featureTargetSpec)
                            }
                        } else {
                            onToggleBuiltInFeature(feature, true, featureTargetSpec)
                        }
                    },
                    onToggleForRole = { role, nextVisible ->
                        val roleTarget = singleRoleTargetSpec(role)
                        val needsCheck = !nextVisible ||
                            feature == BuiltInFeatureModule.OFFLINE_ONLY_MODE ||
                            feature == BuiltInFeatureModule.ONLINE_ONLY_MODE
                        if (needsCheck) {
                            confirmWithImpactCheck(
                                ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
                                    feature = feature,
                                    isDeleteRule = false,
                                    targetTurningEnabled = nextVisible,
                                    target = roleTarget,
                                    data = data
                                )
                            ) {
                                onToggleBuiltInFeature(feature, nextVisible, roleTarget)
                            }
                        } else {
                            onToggleBuiltInFeature(feature, true, roleTarget)
                        }
                    },
                    onExport = {
                        val explicitInstalledRule = data.installedModules.firstOrNull {
                            it.id == expectedRuleKey || it.moduleKey == expectedRuleKey
                        }
                        val json = explicitInstalledRule?.packageJson?.takeIf { it.isNotBlank() }
                            ?: explicitCatalogRule?.packageJson?.takeIf { it.isNotBlank() }
                            ?: ModulePackageCodec.buildFeatureTogglePackageJson(
                                feature = feature,
                                enabled = previewEnabled,
                                target = featureTargetSpec
                            )
                        pendingExportContent = json
                        exportModuleLauncher.launch("${expectedRuleKey}.bkmod.json")
                    },
                    onEditJson = {
                        val explicitInstalledRule = data.installedModules.firstOrNull {
                            it.id == expectedRuleKey || it.moduleKey == expectedRuleKey
                        }
                        val json = explicitInstalledRule?.packageJson?.takeIf { it.isNotBlank() }
                            ?: explicitCatalogRule?.packageJson?.takeIf { it.isNotBlank() }
                            ?: ModulePackageCodec.buildFeatureTogglePackageJson(
                                feature = feature,
                                enabled = previewEnabled,
                                target = featureTargetSpec
                            )
                        editorJsonText = json
                        editorInitialTarget = featureTargetSpec
                        sampleCategory = AppModuleCategory.FEATURE_TOGGLE
                        showCreateDialog = true
                    },
                    onDeleteExplicitRule = if (explicitCatalogRule != null) {
                        {
                            confirmWithImpactCheck(
                                ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
                                    feature = feature,
                                    isDeleteRule = true,
                                    targetTurningEnabled = false,
                                    target = featureTargetSpec,
                                    data = data
                                )
                            ) {
                                onDeleteCatalogModule(explicitCatalogRule)
                            }
                        }
                    } else {
                        null
                    },
                    onPermanentUninstall = {
                        confirmWithImpactCheck(
                            ModuleDependencyAnalyzer.analyzeBuiltInFeatureImpact(
                                feature = feature,
                                isDeleteRule = false,
                                targetTurningEnabled = false,
                                target = featureTargetSpec,
                                data = data
                            )
                        ) {
                            onPermanentUninstallBuiltIn(feature, featureTargetSpec)
                        }
                    },
                    onReinstall = {
                        onReinstallBuiltIn(feature, featureTargetSpec)
                    }
                )
            }
        }

        item(key = "admin_catalog_count") {
            Text(
                text = "Katalog Modul & Aturan Cloud (${data.catalogModules.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        if (data.catalogModules.isEmpty()) {
            item(key = "admin_catalog_empty") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Belum ada modul di Katalog Cloud. Tekan 'Upload File' atau 'Buat Paket' untuk menerbitkan modul pertama.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(data.catalogModules, key = { it.id.ifBlank { it.moduleKey } }) { cat ->
                val targetLabel = remember(cat.targetScope, cat.targetRoles, cat.targetAccountKeys) {
                    cat.targetSpec().summaryLabel()
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(
                        1.dp,
                        if (cat.active) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${cat.categoryEnum().labelId} • v${cat.version}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(
                                    modifier = Modifier.padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = "Sasaran: $targetLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                    ModuleVisibilityBadge(visible = cat.active)
                                }
                            }
                            Switch(
                                checked = cat.active,
                                onCheckedChange = { checked ->
                                    if (!checked) {
                                        confirmWithImpactCheck(
                                            ModuleDependencyAnalyzer.analyzeCatalogModuleImpact(cat, isDelete = false, data = data)
                                        ) {
                                            onToggleCatalogModuleActive(cat, false)
                                        }
                                    } else {
                                        onToggleCatalogModuleActive(cat, true)
                                    }
                                },
                                enabled = !isMutating
                            )
                        }
                        if (cat.description.isNotBlank()) {
                            Text(
                                text = cat.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { retargetingCatalog = cat },
                                enabled = !isMutating,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Sasaran")
                            }
                            OutlinedButton(
                                onClick = {
                                    pendingExportContent = ModulePackageCodec.buildCatalogExportJson(cat)
                                    exportModuleLauncher.launch("${cat.moduleKey.ifBlank { cat.id }}.bkmod.json")
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Ekspor")
                            }
                            FilledTonalButton(
                                onClick = {
                                    editorJsonText = ModulePackageCodec.buildCatalogExportJson(cat)
                                    editorInitialTarget = cat.targetSpec()
                                    sampleCategory = cat.categoryEnum()
                                    showCreateDialog = true
                                },
                                enabled = !isMutating,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("admin_edit_catalog_json_${cat.moduleKey}")
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit JSON")
                            }
                            TextButton(
                                onClick = {
                                    inspectedJson = cat.name to ModulePackageCodec.buildCatalogExportJson(cat)
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Lihat")
                            }
                            IconButton(
                                onClick = {
                                    confirmWithImpactCheck(
                                        ModuleDependencyAnalyzer.analyzeCatalogModuleImpact(cat, isDelete = true, data = data)
                                    ) {
                                        onPermanentUninstallCatalogModule(cat)
                                    }
                                },
                                enabled = !isMutating,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Copot permanen modul katalog",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "admin_archived_modules_header") {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Arsip Modul Dicopot Permanen (${data.archivedModules.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }
        item(key = "admin_archived_modules_section") {
            ArchivedModulesSectionCard(
                archivedModules = data.archivedModules,
                isMutating = isMutating,
                onReinstall = { rec ->
                    onReinstallArchivedModule(rec, true) { _, _ -> }
                },
                onEditAndReinstall = { rec ->
                    editorJsonText = rec.packageJson
                    editorInitialTarget = rec.targetSpec
                    sampleCategory = rec.categoryEnum()
                    showCreateDialog = true
                },
                onExport = { rec ->
                    pendingExportContent = rec.packageJson
                    exportModuleLauncher.launch("${rec.moduleKey.ifBlank { "modul" }}.bkmod.json")
                },
                onDeleteForever = { rec ->
                    onDeleteArchivedModuleForever(rec.moduleKey)
                }
            )
        }
    }

    if (showCreateDialog) {
        ModuleJsonEditorDialog(
            initialJson = editorJsonText,
            initialTarget = editorInitialTarget,
            selectedSampleCategory = sampleCategory,
            registeredAccounts = registeredAccounts,
            isMasterMode = true,
            isMutating = isMutating,
            onSampleCategorySelected = { cat ->
                sampleCategory = cat
                editorJsonText = ModulePackageCodec.sampleTemplateJson(cat)
            },
            onExportJson = { suggestedName, json ->
                pendingExportContent = json
                exportModuleLauncher.launch(suggestedName)
            },
            onDismiss = { showCreateDialog = false },
            onConfirm = { jsonText, target, _, alsoInstall ->
                onPublishCatalogModule(jsonText, target, alsoInstall) {
                    showCreateDialog = false
                }
            }
        )
    }

    retargetingCatalog?.let { cat ->
        ModuleTargetPickerDialog(
            title = cat.name,
            initialTarget = cat.targetSpec(),
            registeredAccounts = registeredAccounts,
            isMutating = isMutating,
            onDismiss = { retargetingCatalog = null },
            onConfirm = { newTarget ->
                onUpdateCatalogModuleTarget(cat, newTarget) { ok, _ ->
                    if (ok) retargetingCatalog = null
                }
            }
        )
    }

    inspectedJson?.let { (title, jsonStr) ->
        AlertDialog(
            onDismissRequest = { inspectedJson = null },
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = jsonStr,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        editorJsonText = jsonStr
                        editorInitialTarget = ModulePackageCodec.parsePackageJson(jsonStr)
                            .getOrNull()?.target ?: ModuleTargetSpec()
                        inspectedJson = null
                        showCreateDialog = true
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Muat ke Editor")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(jsonStr))
                        onMessage("JSON disalin ke clipboard")
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Salin")
                }
            }
        )
    }

    pendingImpactAction?.let { (report, proceed) ->
        ModuleDependencyWarningDialog(
            report = report,
            isMutating = isMutating,
            onDismiss = { pendingImpactAction = null },
            onConfirm = {
                pendingImpactAction = null
                proceed()
            }
        )
    }
}
