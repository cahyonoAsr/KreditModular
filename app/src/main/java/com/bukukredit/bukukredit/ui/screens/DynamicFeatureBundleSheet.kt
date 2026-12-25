package com.bukukredit.bukukredit.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ListAlt
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bukukredit.bukukredit.data.model.ArchivedModuleRecord
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.service.ModulePackageCodec
import com.bukukredit.bukukredit.service.ModuleRuntimePatchEngine
import com.bukukredit.bukukredit.service.ResolvedHotfixBanner
import com.bukukredit.bukukredit.service.SafeFormulaEvaluator
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.theme.LedgerTokens
import com.bukukredit.bukukredit.ui.theme.MonetPopupContainer
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.floor

@Composable
fun HotfixAnnouncementBannersCard(
    banners: List<ResolvedHotfixBanner>,
    dismissedKeys: Set<String>,
    onDismissBanner: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = remember(banners, dismissedKeys) {
        banners.filterNot { it.dismissible && it.moduleKey in dismissedKeys }
    }
    if (visible.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        visible.forEach { banner ->
            val containerColor = when (banner.severity) {
                ModulePackageCodec.HotfixBannerSeverity.CRITICAL ->
                    MaterialTheme.colorScheme.errorContainer
                ModulePackageCodec.HotfixBannerSeverity.WARNING ->
                    MaterialTheme.colorScheme.tertiaryContainer
                ModulePackageCodec.HotfixBannerSeverity.INFO ->
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
            }
            val contentColor = when (banner.severity) {
                ModulePackageCodec.HotfixBannerSeverity.CRITICAL ->
                    MaterialTheme.colorScheme.onErrorContainer
                ModulePackageCodec.HotfixBannerSeverity.WARNING ->
                    MaterialTheme.colorScheme.onTertiaryContainer
                ModulePackageCodec.HotfixBannerSeverity.INFO ->
                    MaterialTheme.colorScheme.onPrimaryContainer
            }
            val icon = when (banner.severity) {
                ModulePackageCodec.HotfixBannerSeverity.CRITICAL,
                ModulePackageCodec.HotfixBannerSeverity.WARNING -> Icons.Rounded.WarningAmber
                ModulePackageCodec.HotfixBannerSeverity.INFO -> Icons.Rounded.Info
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = containerColor),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hotfix_banner_${banner.moduleKey}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = banner.severity.labelId,
                        tint = contentColor,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(20.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = banner.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = contentColor
                        )
                        Text(
                            text = banner.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor.copy(alpha = 0.92f)
                        )
                    }
                    if (banner.dismissible) {
                        IconButton(
                            onClick = { onDismissBanner(banner.moduleKey) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("dismiss_hotfix_banner_${banner.moduleKey}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Tutup pengumuman patch",
                                tint = contentColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FeatureBundleEntryCards(
    bundles: List<Pair<InstalledWorkspaceModule, ModulePackageCodec.ModulePayload.FeatureBundle>>,
    onOpenBundle: (InstalledWorkspaceModule, ModulePackageCodec.ModulePayload.FeatureBundle) -> Unit,
    modifier: Modifier = Modifier
) {
    if (bundles.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        bundles.forEach { (mod, bundle) ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                ),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenBundle(mod, bundle) }
                    .testTag("feature_bundle_card_${mod.moduleKey}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = featureBundleIcon(bundle.iconKey),
                                contentDescription = bundle.screenTitle,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = bundle.screenTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = bundle.badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (bundle.subtitle.isNotBlank()) {
                            Text(
                                text = bundle.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DynamicFeatureBundleSheet(
    module: InstalledWorkspaceModule,
    bundle: ModulePackageCodec.ModulePayload.FeatureBundle,
    data: LedgerWorkspaceData,
    onToggleChecklistItem: (String) -> Unit,
    onQuickAction: (ModulePackageCodec.FeatureBundleActionTarget) -> Unit,
    onDismiss: () -> Unit
) {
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
                .fillMaxHeight(0.88f)
                .testTag("dynamic_feature_bundle_sheet_${module.moduleKey}")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = featureBundleIcon(bundle.iconKey),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = bundle.screenTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${bundle.badgeText} • v${module.version}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_feature_bundle_sheet_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Tutup fitur dinamis")
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (bundle.subtitle.isNotBlank()) {
                        Text(
                            text = bundle.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    bundle.blocks.forEach { block ->
                        when (block) {
                            is ModulePackageCodec.FeatureBundleBlock.MetricKpi -> {
                                val metricVal = remember(data, block.metricKey) {
                                    ModuleRuntimePatchEngine.resolveLiveMetricValue(block.metricKey, data)
                                }
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("bundle_kpi_${block.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = block.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = metricVal,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (block.note.isNotBlank()) {
                                            Text(
                                                text = block.note,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            is ModulePackageCodec.FeatureBundleBlock.InfoCard -> {
                                val containerColor = when (block.accent) {
                                    "WARNING" -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                                    "SUCCESS" -> LedgerTokens.InflowGreen.copy(alpha = 0.12f)
                                    "SECONDARY" -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                    else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                }
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = containerColor),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("bundle_info_${block.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = block.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = block.body,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }

                            is ModulePackageCodec.FeatureBundleBlock.Checklist -> {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("bundle_checklist_${block.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = block.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(bottom = 4.dp)
                                        )
                                        block.items.forEachIndexed { idx, itemText ->
                                            val stateKey = "${module.moduleKey}:${block.id}:$idx"
                                            val checked = data.featureChecklistStates[stateKey] == true
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .clickable { onToggleChecklistItem(stateKey) }
                                                    .testTag("bundle_check_item_${block.id}_$idx"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Checkbox(
                                                    checked = checked,
                                                    onCheckedChange = null
                                                )
                                                Text(
                                                    text = itemText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            is ModulePackageCodec.FeatureBundleBlock.FormulaCalculator -> {
                                DeclarativeFormulaCalculatorCard(block = block)
                            }

                            is ModulePackageCodec.FeatureBundleBlock.QuickAction -> {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (block.helperText.isNotBlank()) {
                                            Text(
                                                text = block.helperText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                onDismiss()
                                                onQuickAction(block.actionTarget)
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("bundle_action_${block.id}")
                                        ) {
                                            Text(block.label)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun DeclarativeFormulaCalculatorCard(
    block: ModulePackageCodec.FeatureBundleBlock.FormulaCalculator
) {
    val inputTexts = remember(block.id, block.inputs) {
        mutableStateMapOf<String, String>().apply {
            block.inputs.forEach { inp ->
                val formatted = if (floor(inp.defaultValue) == inp.defaultValue) {
                    inp.defaultValue.toLong().toString()
                } else {
                    inp.defaultValue.toString()
                }
                put(inp.key, formatted)
            }
        }
    }
    val varMap = block.inputs.associate { inp ->
        inp.key to (inputTexts[inp.key]?.replace(",", ".")?.toDoubleOrNull() ?: 0.0)
    }
    val evalResult = remember(block.formulaExpression, block.roundingUnit, varMap) {
        SafeFormulaEvaluator.evaluate(
            expression = block.formulaExpression,
            variables = varMap,
            roundingUnit = block.roundingUnit
        )
    }
    val formattedOutput = remember(evalResult, block.resultPrefix, block.resultSuffix) {
        evalResult.fold(
            onSuccess = { value ->
                val nf = NumberFormat.getNumberInstance(Locale("in", "ID"))
                val numStr = if (floor(value) == value) {
                    nf.format(value.toLong())
                } else {
                    String.format(Locale("in", "ID"), "%,.2f", value)
                }
                "${block.resultPrefix}$numStr${block.resultSuffix}"
            },
            onFailure = { err -> err.localizedMessage ?: "Periksa input" }
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bundle_formula_${block.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = block.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (block.description.isNotBlank()) {
                Text(
                    text = block.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            block.inputs.forEach { inp ->
                OutlinedTextField(
                    value = inputTexts[inp.key].orEmpty(),
                    onValueChange = { next -> inputTexts[inp.key] = next },
                    label = {
                        Text(
                            if (inp.unitHint.isNotBlank()) "${inp.label} (${inp.unitHint})" else inp.label
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bundle_formula_input_${block.id}_${inp.key}")
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = block.resultLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = formattedOutput,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("bundle_formula_result_${block.id}")
                    )
                }
            }
        }
    }
}

@Composable
fun ArchivedModulesSectionCard(
    archivedModules: List<ArchivedModuleRecord>,
    isMutating: Boolean,
    onReinstall: (ArchivedModuleRecord) -> Unit,
    onEditAndReinstall: (ArchivedModuleRecord) -> Unit,
    onExport: (ArchivedModuleRecord) -> Unit,
    onDeleteForever: (ArchivedModuleRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    if (archivedModules.isEmpty()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
            modifier = modifier.fillMaxWidth()
        ) {
            Text(
                text = "Belum ada modul yang dicopot permanen. Saat Anda mencopot modul bawaan atau modul JSON, salinan JSON-nya otomatis tersimpan di sini agar dapat dipasang ulang kapan saja.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp)
            )
        }
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        archivedModules.forEach { rec ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("archived_module_card_${rec.moduleKey}")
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
                                text = rec.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${rec.categoryEnum().labelId} • v${rec.version} • ${rec.targetSpec.summaryLabel()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "Dicopot",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (rec.description.isNotBlank()) {
                        Text(
                            text = rec.description,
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
                        Button(
                            onClick = { onReinstall(rec) },
                            enabled = !isMutating,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("reinstall_archived_${rec.moduleKey}")
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pasang Ulang")
                        }
                        if (rec.packageJson.isNotBlank()) {
                            FilledTonalButton(
                                onClick = { onEditAndReinstall(rec) },
                                enabled = !isMutating,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("edit_reinstall_archived_${rec.moduleKey}")
                            ) {
                                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edit JSON")
                            }
                            OutlinedButton(
                                onClick = { onExport(rec) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Ekspor")
                            }
                        }
                        TextButton(
                            onClick = { onDeleteForever(rec) },
                            enabled = !isMutating,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("purge_archived_${rec.moduleKey}")
                        ) {
                            Icon(
                                Icons.Rounded.DeleteForever,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Hapus Arsip", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

private fun featureBundleIcon(iconKey: String): ImageVector {
    return when (iconKey.trim().uppercase()) {
        "CALCULATOR" -> Icons.Rounded.Calculate
        "RECEIPT" -> Icons.Rounded.ReceiptLong
        "WALLET" -> Icons.Rounded.AccountBalanceWallet
        "STAR" -> Icons.Rounded.Star
        "LIST" -> Icons.Rounded.ListAlt
        "CHECKLIST" -> Icons.Rounded.Checklist
        "CHART" -> Icons.Rounded.Assessment
        "INFO" -> Icons.Rounded.Info
        else -> Icons.Rounded.AutoAwesome
    }
}
