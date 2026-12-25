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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.ArchivedModuleRecord
import com.bukukredit.bukukredit.data.model.BuiltInFeatureGroup
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.service.ModuleDependencyAnalyzer
import com.bukukredit.bukukredit.service.ModuleImpactReport
import com.bukukredit.bukukredit.service.ModulePackageCodec
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.theme.BindScrollPerformanceGate
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.bukukredit.bukukredit.ui.theme.MonetPopupContainer
import com.bukukredit.bukukredit.ui.theme.rememberSmoothVerticalFlingBehavior

@Composable
fun ModuleStoreDialog(
    data: LedgerWorkspaceData,
    isMutating: Boolean,
    onDismiss: () -> Unit,
    onPublishModuleJson: (String, ModuleTargetSpec, Boolean, (Boolean, String) -> Unit) -> Unit,
    onUploadModuleJson: (String, ModuleTargetSpec, (Boolean, String) -> Unit) -> Unit,
    onInstallCatalogModule: (AppCatalogModule, ModuleTargetSpec, (Boolean, String) -> Unit) -> Unit,
    onToggleInstalledModule: (InstalledWorkspaceModule, Boolean) -> Unit,
    onUpdateInstalledTarget: (InstalledWorkspaceModule, ModuleTargetSpec, (Boolean, String) -> Unit) -> Unit,
    onUninstallModule: (InstalledWorkspaceModule) -> Unit,
    onToggleCatalogActive: (AppCatalogModule, Boolean) -> Unit,
    onUpdateCatalogTarget: (AppCatalogModule, ModuleTargetSpec, (Boolean, String) -> Unit) -> Unit,
    onDeleteCatalogModule: (AppCatalogModule) -> Unit,
    onToggleBuiltInFeature: (BuiltInFeatureModule, Boolean, ModuleTargetSpec) -> Unit,
    onPermanentUninstallBuiltIn: (BuiltInFeatureModule, ModuleTargetSpec) -> Unit = { _, _ -> },
    onReinstallBuiltIn: (BuiltInFeatureModule, ModuleTargetSpec) -> Unit = { _, _ -> },
    onPermanentUninstallInstalled: (InstalledWorkspaceModule) -> Unit = onUninstallModule,
    onPermanentUninstallCatalog: (AppCatalogModule) -> Unit = onDeleteCatalogModule,
    onReinstallArchived: (ArchivedModuleRecord, Boolean, (Boolean, String) -> Unit) -> Unit = { _, _, cb -> cb(false, "") },
    onDeleteArchivedForever: (String) -> Unit = {},
    onMessage: (String) -> Unit
) {
    // Hard guard: Toko Modul & Fitur is exclusively visible & usable by Master Owner
    if (!data.isMasterGoogleOwner || data.currentRole != WorkspaceRole.SUPER_USER) {
        onDismiss()
        return
    }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val registeredAccounts = remember(
        data.superUserLicenses,
        data.allSuperUserRequests,
        data.allStaffAccounts,
        data.members,
        data.profile
    ) { data.registeredTargetAccounts() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showPasteEditor by remember { mutableStateOf(false) }
    var editorJsonText by remember {
        mutableStateOf(ModulePackageCodec.sampleTemplateJson(AppModuleCategory.CALCULATOR_PRESET))
    }
    var editorInitialTarget by remember { mutableStateOf(ModuleTargetSpec()) }
    var pendingExportCategory by remember { mutableStateOf(AppModuleCategory.CALCULATOR_PRESET) }
    var pendingCustomExportJson by remember { mutableStateOf<String?>(null) }
    var inspectedJson by remember { mutableStateOf<Pair<String, String>?>(null) }
    var featureTargetSpec by remember { mutableStateOf(ModuleTargetSpec()) }
    var featureSearchQuery by remember { mutableStateOf("") }
    var selectedFeatureGroup by remember { mutableStateOf<BuiltInFeatureGroup?>(null) }
    var showHiddenFeaturesOnly by remember { mutableStateOf(false) }
    var showUninstalledFeaturesOnly by remember { mutableStateOf(false) }
    var retargetingInstalled by remember { mutableStateOf<InstalledWorkspaceModule?>(null) }
    var retargetingCatalog by remember { mutableStateOf<AppCatalogModule?>(null) }
    var pendingImpactAction by remember { mutableStateOf<Pair<ModuleImpactReport, () -> Unit>?>(null) }
    var inlineBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    fun reportStatus(ok: Boolean, msg: String) {
        if (msg.isNotBlank()) {
            inlineBanner = ok to msg
            onMessage(msg)
        }
    }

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
                        pendingExportCategory = parsed.category
                    } else {
                        editorJsonText = rawJson.trim()
                        editorInitialTarget = parsedList.firstOrNull()?.target ?: ModuleTargetSpec()
                    }
                    showPasteEditor = true
                } else {
                    reportStatus(false, check.exceptionOrNull()?.localizedMessage ?: "File modul tidak valid.")
                }
            }.onFailure { err ->
                reportStatus(false, err.localizedMessage ?: "Gagal membaca file modul.")
            }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val customContent = pendingCustomExportJson
        pendingCustomExportJson = null
        if (uri != null) {
            val content = customContent ?: ModulePackageCodec.sampleTemplateJson(pendingExportCategory)
            writeModuleJsonUri(context, uri, content)
                .onSuccess { reportStatus(true, "File paket modul (.bkmod.json) berhasil diekspor.") }
                .onFailure { reportStatus(false, it.localizedMessage ?: "Gagal menyimpan file ekspor modul.") }
        }
    }

    val customInstalled = remember(data.installedModules) {
        data.installedModules.filter { it.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE }
    }
    val installedByKey = remember(customInstalled) {
        customInstalled.associateBy { it.moduleKey.ifBlank { it.id } }
    }
    val activeCustomTotal = remember(data.installedModules, data.catalogModules, data.currentRole, data.actorGoogleEmail) {
        data.effectiveCustomModules().size
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        MonetPopupContainer(
            cornerRadiusDp = 24.dp,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 600.dp)
                .fillMaxHeight(0.92f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Toko Modul & Fitur",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$activeCustomTotal modul aktif • ${data.catalogModules.size} cloud • tanpa update APK",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_module_store_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Tutup Toko Modul")
                    }
                }

                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.testTag("module_store_tab_installed"),
                        text = { Text("Terpasang (${customInstalled.size})", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.testTag("module_store_tab_catalog"),
                        text = { Text("Cloud (${data.catalogModules.size})", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        modifier = Modifier.testTag("module_store_tab_archive"),
                        text = { Text("Arsip (${data.archivedModules.size})", maxLines = 1) }
                    )
                }

                inlineBanner?.let { (isSuccess, bannerMsg) ->
                    Surface(
                        color = if (isSuccess) {
                            LedgerTokens.InflowGreen.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("module_store_inline_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.Close,
                                contentDescription = null,
                                tint = if (isSuccess) LedgerTokens.InflowGreen else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = bannerMsg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = if (isSuccess) LedgerTokens.InflowGreen else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { inlineBanner = null },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Tutup pesan status",
                                    tint = if (isSuccess) LedgerTokens.InflowGreen else MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (selectedTab == 0) {
                    val listState = rememberLazyListState()
                    BindScrollPerformanceGate(listState)
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        flingBehavior = rememberSmoothVerticalFlingBehavior()
                    ) {
                        item(key = "upload_actions_card") {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                ),
                                shape = MaterialTheme.shapes.large,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Terbitkan, Pasang & Ekspor Modul",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Pilih sasaran per akun, peran (Super User / User / Kolektor), atau semua akun agar aktif seketika tanpa update aplikasi.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                openModuleFileLauncher.launch(
                                                    arrayOf("application/json", "text/plain", "*/*")
                                                )
                                            },
                                            enabled = !isMutating,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("upload_module_file_button")
                                        ) {
                                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Upload File", maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                editorJsonText = ModulePackageCodec.sampleTemplateJson(pendingExportCategory)
                                                editorInitialTarget = ModuleTargetSpec()
                                                showPasteEditor = true
                                            },
                                            enabled = !isMutating,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("open_module_json_editor_button")
                                        ) {
                                            Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Editor JSON", maxLines = 1)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            pendingCustomExportJson = null
                                            val safeName = "buku_kredit_${pendingExportCategory.name.lowercase()}.bkmod.json"
                                            exportJsonLauncher.launch(safeName)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("export_sample_module_button")
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Ekspor Contoh Paket (.bkmod.json)")
                                    }
                                }
                            }
                        }

                        item(key = "installed_custom_header") {
                            Text(
                                text = "Modul Tambahan Terpasang (${customInstalled.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (customInstalled.isEmpty()) {
                            item(key = "installed_empty") {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Belum ada modul lokal di toko ini. Terbitkan di tab Katalog Cloud agar otomatis menjangkau peran/akun sasaran, atau upload file JSON di atas.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        } else {
                            items(customInstalled, key = { it.id.ifBlank { it.moduleKey } }) { mod ->
                                InstalledModuleCard(
                                    module = mod,
                                    isMutating = isMutating,
                                    onToggle = { enabled ->
                                        if (!enabled) {
                                            confirmWithImpactCheck(
                                                ModuleDependencyAnalyzer.analyzeInstalledModuleImpact(mod, isDelete = false, data = data)
                                            ) {
                                                onToggleInstalledModule(mod, false)
                                            }
                                        } else {
                                            onToggleInstalledModule(mod, true)
                                        }
                                    },
                                    onRetarget = { retargetingInstalled = mod },
                                    onEditJson = {
                                        val raw = ModulePackageCodec.buildInstalledExportJson(mod)
                                        editorJsonText = raw
                                        editorInitialTarget = mod.targetSpec()
                                        pendingExportCategory = mod.categoryEnum()
                                        showPasteEditor = true
                                    },
                                    onExport = {
                                        pendingCustomExportJson = ModulePackageCodec.buildInstalledExportJson(mod)
                                        exportJsonLauncher.launch("${mod.moduleKey.ifBlank { mod.id }}.bkmod.json")
                                    },
                                    onInspect = {
                                        inspectedJson = mod.name to ModulePackageCodec.buildInstalledExportJson(mod)
                                    },
                                    onUninstall = {
                                        confirmWithImpactCheck(
                                            ModuleDependencyAnalyzer.analyzeInstalledModuleImpact(mod, isDelete = true, data = data)
                                        ) {
                                            onPermanentUninstallInstalled(mod)
                                        }
                                    }
                                )
                            }
                        }

                        item(key = "builtin_features_header") {
                            Spacer(modifier = Modifier.height(4.dp))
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
                                    testTagPrefix = "store_module_filter"
                                )
                            }
                        }

                        if (filteredBuiltInFeatures.isEmpty()) {
                            item(key = "builtin_features_empty_filter") {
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
                            items(filteredBuiltInFeatures, key = { it.docId }) { feature ->
                                val isEnabled = remember(data, feature, featureTargetSpec, registeredAccounts) {
                                    evaluateFeaturePreviewForTarget(data, feature, featureTargetSpec, registeredAccounts)
                                }
                                val ruleKey = remember(feature, featureTargetSpec) {
                                    ModulePackageCodec.buildFeatureRuleModuleKey(feature, featureTargetSpec)
                                }
                                val explicitCatalogRule = remember(data.catalogModules, ruleKey) {
                                    data.catalogModules.firstOrNull { it.id == ruleKey || it.moduleKey == ruleKey }
                                }
                                val explicitInstalledRule = remember(data.installedModules, ruleKey) {
                                    data.installedModules.firstOrNull { it.id == ruleKey || it.moduleKey == ruleKey }
                                }
                                BuiltInModuleVisibilityCard(
                                    feature = feature,
                                    data = data,
                                    selectedTarget = featureTargetSpec,
                                    registeredAccounts = registeredAccounts,
                                    hasExplicitRule = explicitCatalogRule != null || explicitInstalledRule != null,
                                    isMutating = isMutating,
                                    switchTestTag = "builtin_switch_${feature.name.lowercase()}",
                                    roleChipTagPrefix = "store_role_vis",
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
                                        val activeJson = explicitInstalledRule?.packageJson?.takeIf { it.isNotBlank() }
                                            ?: explicitCatalogRule?.packageJson?.takeIf { it.isNotBlank() }
                                            ?: ModulePackageCodec.buildFeatureTogglePackageJson(
                                                feature = feature,
                                                enabled = isEnabled,
                                                target = featureTargetSpec
                                            )
                                        pendingCustomExportJson = activeJson
                                        exportJsonLauncher.launch("${ruleKey}.bkmod.json")
                                    },
                                    onEditJson = {
                                        val activeJson = explicitInstalledRule?.packageJson?.takeIf { it.isNotBlank() }
                                            ?: explicitCatalogRule?.packageJson?.takeIf { it.isNotBlank() }
                                            ?: ModulePackageCodec.buildFeatureTogglePackageJson(
                                                feature = feature,
                                                enabled = isEnabled,
                                                target = featureTargetSpec
                                            )
                                        editorJsonText = activeJson
                                        editorInitialTarget = featureTargetSpec
                                        pendingExportCategory = AppModuleCategory.FEATURE_TOGGLE
                                        showPasteEditor = true
                                    },
                                    onDeleteExplicitRule = if (explicitCatalogRule != null || explicitInstalledRule != null) {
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
                                                if (explicitCatalogRule != null) {
                                                    onDeleteCatalogModule(explicitCatalogRule)
                                                } else if (explicitInstalledRule != null) {
                                                    onUninstallModule(explicitInstalledRule)
                                                }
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
                    }
                } else if (selectedTab == 1) {
                    val catalogListState = rememberLazyListState()
                    BindScrollPerformanceGate(catalogListState)
                    LazyColumn(
                        state = catalogListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        flingBehavior = rememberSmoothVerticalFlingBehavior()
                    ) {
                        item(key = "catalog_publish_bar") {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                ),
                                shape = MaterialTheme.shapes.large
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Penerbitan Cloud Real-Time",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Modul aktif otomatis muncul di akun sasaran tanpa update APK.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            editorJsonText = ModulePackageCodec.sampleTemplateJson(pendingExportCategory)
                                            editorInitialTarget = ModuleTargetSpec()
                                            showPasteEditor = true
                                        },
                                        enabled = !isMutating,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("catalog_publish_new_button")
                                    ) {
                                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Terbitkan")
                                    }
                                }
                            }
                        }

                        if (data.catalogModules.isEmpty()) {
                            item(key = "catalog_empty") {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Katalog modul cloud masih kosong. Tekan 'Terbitkan' atau unggah file .bkmod / .json untuk mendistribusikan modul ke Super User, User, atau Kolektor.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        } else {
                            items(data.catalogModules, key = { it.id.ifBlank { it.moduleKey } }) { cat ->
                                val installed = installedByKey[cat.moduleKey.ifBlank { cat.id }]
                                val isFeatureRule = cat.categoryEnum() == AppModuleCategory.FEATURE_TOGGLE
                                val targetLabel = remember(cat.targetScope, cat.targetRoles, cat.targetAccountKeys) {
                                    cat.targetSpec().summaryLabel()
                                }
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    shape = MaterialTheme.shapes.medium,
                                    border = BorderStroke(
                                        1.dp,
                                        if (cat.active) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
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
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = cat.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = "${cat.categoryEnum().labelId} • v${cat.version} • ${cat.authorName}",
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
                                                            text = targetLabel,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                    ModuleVisibilityBadge(visible = cat.active)
                                                    if (installed != null) {
                                                        Surface(
                                                            color = LedgerTokens.InflowGreen.copy(alpha = 0.14f),
                                                            shape = RoundedCornerShape(999.dp)
                                                        ) {
                                                            Text(
                                                                text = "Terpasang Lokal",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = LedgerTokens.InflowGreen,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Switch(
                                                checked = cat.active,
                                                onCheckedChange = { checked ->
                                                    if (!checked) {
                                                        confirmWithImpactCheck(
                                                            ModuleDependencyAnalyzer.analyzeCatalogModuleImpact(cat, isDelete = false, data = data)
                                                        ) {
                                                            onToggleCatalogActive(cat, false)
                                                        }
                                                    } else {
                                                        onToggleCatalogActive(cat, true)
                                                    }
                                                },
                                                enabled = !isMutating,
                                                modifier = Modifier.testTag("catalog_switch_${cat.moduleKey}")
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
                                                    pendingCustomExportJson = ModulePackageCodec.buildCatalogExportJson(cat)
                                                    exportJsonLauncher.launch("${cat.moduleKey.ifBlank { cat.id }}.bkmod.json")
                                                },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Ekspor")
                                            }
                                            FilledTonalButton(
                                                onClick = {
                                                    val raw = ModulePackageCodec.buildCatalogExportJson(cat)
                                                    editorJsonText = raw
                                                    editorInitialTarget = cat.targetSpec()
                                                    pendingExportCategory = cat.categoryEnum()
                                                    showPasteEditor = true
                                                },
                                                enabled = !isMutating,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("edit_catalog_json_${cat.moduleKey}")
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
                                            if (!isFeatureRule) {
                                                Button(
                                                    onClick = {
                                                        onInstallCatalogModule(cat, cat.targetSpec()) { ok, _ ->
                                                            if (ok) selectedTab = 0
                                                        }
                                                    },
                                                    enabled = !isMutating,
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("install_catalog_${cat.moduleKey}")
                                                ) {
                                                    Icon(
                                                        imageVector = if (installed != null) Icons.Rounded.CheckCircle else Icons.Rounded.CloudDownload,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(if (installed == null) "Pasang" else "Salin")
                                                }
                                            }
                                            IconButton(
                                                onClick = {
                                                    confirmWithImpactCheck(
                                                        ModuleDependencyAnalyzer.analyzeCatalogModuleImpact(cat, isDelete = true, data = data)
                                                    ) {
                                                        onPermanentUninstallCatalog(cat)
                                                    }
                                                },
                                                enabled = !isMutating,
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("delete_catalog_${cat.moduleKey}")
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
                    }
                } else {
                    val archiveListState = rememberLazyListState()
                    BindScrollPerformanceGate(archiveListState)
                    LazyColumn(
                        state = archiveListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("module_store_archive_list"),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        flingBehavior = rememberSmoothVerticalFlingBehavior()
                    ) {
                        item(key = "archive_info_banner") {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                                ),
                                shape = MaterialTheme.shapes.large
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Arsip Modul Dicopot Permanen",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Pasang ulang 1 klik, atau ubah file JSON terlebih dahulu sebelum dipasang kembali untuk menambah fitur/perbaikan tanpa build ulang APK.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        item(key = "archive_items") {
                            ArchivedModulesSectionCard(
                                archivedModules = data.archivedModules,
                                isMutating = isMutating,
                                onReinstall = { rec ->
                                    onReinstallArchived(rec, true) { ok, _ ->
                                        if (ok) selectedTab = 0
                                    }
                                },
                                onEditAndReinstall = { rec ->
                                    editorJsonText = rec.packageJson
                                    editorInitialTarget = rec.targetSpec
                                    pendingExportCategory = rec.categoryEnum()
                                    showPasteEditor = true
                                },
                                onExport = { rec ->
                                    pendingCustomExportJson = rec.packageJson
                                    exportJsonLauncher.launch("${rec.moduleKey.ifBlank { "modul" }}.bkmod.json")
                                },
                                onDeleteForever = { rec ->
                                    onDeleteArchivedForever(rec.moduleKey)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPasteEditor) {
        ModuleJsonEditorDialog(
            initialJson = editorJsonText,
            initialTarget = editorInitialTarget,
            selectedSampleCategory = pendingExportCategory,
            registeredAccounts = registeredAccounts,
            isMasterMode = true,
            isMutating = isMutating,
            onSampleCategorySelected = { cat ->
                pendingExportCategory = cat
                editorJsonText = ModulePackageCodec.sampleTemplateJson(cat)
            },
            onExportJson = { suggestedName, json ->
                pendingCustomExportJson = json
                exportJsonLauncher.launch(suggestedName)
            },
            onDismiss = { showPasteEditor = false },
            onConfirm = { jsonText, target, publishToCloud, alsoInstallToOwn ->
                if (publishToCloud) {
                    onPublishModuleJson(jsonText, target, alsoInstallToOwn) { ok, msg ->
                        reportStatus(ok, msg)
                        if (ok) showPasteEditor = false
                    }
                } else {
                    onUploadModuleJson(jsonText, target) { ok, msg ->
                        reportStatus(ok, msg)
                        if (ok) showPasteEditor = false
                    }
                }
            }
        )
    }

    retargetingInstalled?.let { mod ->
        ModuleTargetPickerDialog(
            title = mod.name,
            initialTarget = mod.targetSpec(),
            registeredAccounts = registeredAccounts,
            isMutating = isMutating,
            onDismiss = { retargetingInstalled = null },
            onConfirm = { newTarget ->
                onUpdateInstalledTarget(mod, newTarget) { ok, _ ->
                    if (ok) retargetingInstalled = null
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
                onUpdateCatalogTarget(cat, newTarget) { ok, _ ->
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
                        showPasteEditor = true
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
                        onMessage("JSON modul disalin ke clipboard")
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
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

@Composable
private fun InstalledModuleCard(
    module: InstalledWorkspaceModule,
    isMutating: Boolean,
    onToggle: (Boolean) -> Unit,
    onRetarget: () -> Unit,
    onEditJson: () -> Unit,
    onExport: () -> Unit,
    onInspect: () -> Unit,
    onUninstall: () -> Unit
) {
    val targetLabel = remember(module.targetScope, module.targetRoles, module.targetAccountKeys) {
        module.targetSpec().summaryLabel()
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            width = 1.dp,
            color = if (module.enabled) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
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
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = module.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${module.categoryEnum().labelId} • v${module.version}",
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
                        ModuleVisibilityBadge(visible = module.enabled)
                    }
                }
                Switch(
                    checked = module.enabled,
                    onCheckedChange = onToggle,
                    enabled = !isMutating,
                    modifier = Modifier.testTag("toggle_module_${module.moduleKey}")
                )
            }
            if (module.description.isNotBlank()) {
                Text(
                    text = module.description,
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
                    onClick = onRetarget,
                    enabled = !isMutating,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Sasaran")
                }
                OutlinedButton(
                    onClick = onExport,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Ekspor")
                }
                FilledTonalButton(
                    onClick = onEditJson,
                    enabled = !isMutating,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("edit_installed_json_${module.moduleKey}")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Edit JSON")
                }
                TextButton(
                    onClick = onInspect,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Lihat")
                }
                IconButton(
                    onClick = onUninstall,
                    enabled = !isMutating,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("uninstall_module_${module.moduleKey}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Copot permanen modul",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
