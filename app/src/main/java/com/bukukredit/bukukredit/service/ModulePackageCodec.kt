package com.bukukredit.bukukredit.service

import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.data.model.ModuleTargetScope
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.data.preferences.CreditMarginBasis
import com.bukukredit.bukukredit.util.InputSanitizer
import org.json.JSONArray
import org.json.JSONObject

/**
 * Play-compliant declarative module package parser & serializer (.bkmod / .json).
 * Strictly parses JSON data definitions only — never loads or executes dynamic code (.dex/.jar/.so).
 */
object ModulePackageCodec {

    const val SCHEMA_VERSION = 1
    const val MAX_PACKAGE_BYTES = 64 * 1024
    private val VALID_KEY_REGEX = Regex("^[a-z0-9][a-z0-9_\\-]{1,62}$")

    enum class DashboardWidgetAction {
        NONE,
        CREDITS,
        CALCULATOR,
        REPORTS,
        SETTINGS;

        companion object {
            fun fromRaw(raw: String?): DashboardWidgetAction {
                return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: NONE
            }
        }
    }

    data class CustomFieldSpec(
        val key: String,
        val label: String,
        val placeholder: String = "",
        val required: Boolean = false,
        val maxLength: Int = 120
    )

    sealed interface ModulePayload {
        data class CalculatorPreset(
            val dailyPercent: Double,
            val weeklyPercent: Double,
            val monthlyPercent: Double,
            val marginBasis: CreditMarginBasis,
            val roundToThousand: Boolean,
            val defaultTenor: Long,
            val defaultFrequency: InstallmentFrequency
        ) : ModulePayload

        data class AgreementTemplate(
            val templateTitle: String,
            val templateBody: String
        ) : ModulePayload

        data class ReceiptWaPreset(
            val receiptFooterNote: String,
            val waReminderTemplate: String
        ) : ModulePayload

        data class CustomCreditFields(
            val sectionTitle: String,
            val fields: List<CustomFieldSpec>
        ) : ModulePayload

        data class DashboardWidget(
            val title: String,
            val subtitle: String,
            val bodyText: String,
            val badgeText: String,
            val actionTarget: DashboardWidgetAction
        ) : ModulePayload

        data class FeatureToggle(
            val feature: BuiltInFeatureModule,
            val defaultEnabled: Boolean
        ) : ModulePayload
    }

    data class ParsedModulePackage(
        val schemaVersion: Int = SCHEMA_VERSION,
        val moduleKey: String,
        val name: String,
        val description: String,
        val category: AppModuleCategory,
        val version: String,
        val authorName: String,
        val target: ModuleTargetSpec = ModuleTargetSpec(),
        val payload: ModulePayload,
        val normalizedJson: String
    ) {
        fun withTarget(targetSpec: ModuleTargetSpec): ParsedModulePackage {
            val norm = targetSpec.normalized()
            val updatedJson = buildCanonicalJson(
                moduleKey = moduleKey,
                name = name,
                description = description,
                category = category,
                version = version,
                authorName = authorName,
                target = norm,
                payload = payload
            )
            return copy(target = norm, normalizedJson = updatedJson)
        }
    }

    fun parsePackageJson(rawJson: String): Result<ParsedModulePackage> {
        return runCatching {
            val trimmed = rawJson.trim().removePrefix("\uFEFF")
            require(trimmed.isNotEmpty()) { "Isi file modul JSON kosong." }
            require(trimmed.toByteArray(Charsets.UTF_8).size <= MAX_PACKAGE_BYTES) {
                "Ukuran file modul terlalu besar (maksimal 64 KB)."
            }
            require(trimmed.startsWith("{") && trimmed.endsWith("}")) {
                "Format file bukan paket modul JSON (.bkmod / .json) yang valid."
            }

            val root = JSONObject(trimmed)
            val schemaVer = root.optInt("schemaVersion", SCHEMA_VERSION)
            require(schemaVer == SCHEMA_VERSION) {
                "Versi skema modul ($schemaVer) tidak didukung. Gunakan schemaVersion = $SCHEMA_VERSION."
            }

            val rawCategory = root.optString("category", "").trim()
            val category = AppModuleCategory.entries.firstOrNull {
                it.name.equals(rawCategory, ignoreCase = true)
            } ?: throw IllegalArgumentException(
                "Kategori modul '$rawCategory' tidak dikenali."
            )

            val rawName = InputSanitizer.sanitizeText(root.optString("name", ""), maxLength = 80)
            require(rawName.length >= 2) { "Nama modul minimal 2 karakter." }

            val rawKey = root.optString("moduleKey", "").trim().lowercase()
                .ifEmpty { slugifyKey(rawName) }
            val safeKey = rawKey.replace(Regex("[^a-z0-9_\\-]"), "_").take(63)
            require(VALID_KEY_REGEX.matches(safeKey)) {
                "moduleKey harus huruf kecil/angka/garis bawah/strip (2-63 karakter)."
            }

            val description = InputSanitizer.sanitizeText(
                root.optString("description", ""),
                maxLength = 240,
                allowNewlines = false
            )
            val version = InputSanitizer.sanitizeText(
                root.optString("version", "1.0.0").ifBlank { "1.0.0" },
                maxLength = 24,
                allowNewlines = false
            )
            val authorName = InputSanitizer.sanitizeText(
                root.optString("authorName", "Toko / Pengembang").ifBlank { "Toko / Pengembang" },
                maxLength = 60,
                allowNewlines = false
            )

            val targetObj = root.optJSONObject("target")
            val parsedTarget = if (targetObj != null) {
                val scope = ModuleTargetScope.fromRaw(targetObj.optString("scope", ModuleTargetScope.ALL.name))
                val rolesArr = targetObj.optJSONArray("roles")
                val rolesList = buildList {
                    if (rolesArr != null) {
                        for (i in 0 until rolesArr.length()) {
                            val r = rolesArr.optString(i, "").trim().uppercase()
                            if (WorkspaceRole.entries.any { it.name == r }) {
                                add(r)
                            }
                        }
                    }
                }
                val accountsArr = targetObj.optJSONArray("accountKeys")
                val accountsList = buildList {
                    if (accountsArr != null) {
                        for (i in 0 until accountsArr.length().coerceAtMost(100)) {
                            val k = InputSanitizer.sanitizeText(
                                accountsArr.optString(i, ""),
                                maxLength = 120,
                                allowNewlines = false
                            ).lowercase()
                            if (k.isNotEmpty()) add(k)
                        }
                    }
                }
                ModuleTargetSpec(
                    scope = scope,
                    roles = rolesList,
                    accountKeys = accountsList
                ).normalized()
            } else {
                ModuleTargetSpec()
            }

            val payloadObj = root.optJSONObject("payload")
                ?: throw IllegalArgumentException("Objek 'payload' wajib ada dalam paket modul.")

            val payload: ModulePayload = when (category) {
                AppModuleCategory.CALCULATOR_PRESET -> {
                    val daily = payloadObj.optDouble("dailyPercent", 0.5).coerceIn(0.0, 25.0)
                    val weekly = payloadObj.optDouble("weeklyPercent", 3.5).coerceIn(0.0, 50.0)
                    val monthly = payloadObj.optDouble("monthlyPercent", 10.0).coerceIn(0.0, 100.0)
                    val basisRaw = payloadObj.optString("marginBasis", CreditMarginBasis.FROM_CASH_PRICE.name)
                    val marginBasis = CreditMarginBasis.entries.firstOrNull {
                        it.name.equals(basisRaw.trim(), ignoreCase = true)
                    } ?: CreditMarginBasis.FROM_CASH_PRICE
                    val roundToThousand = payloadObj.optBoolean("roundToThousand", true)
                    val defaultTenor = payloadObj.optLong("defaultTenor", 6L).coerceIn(1L, 3650L)
                    val freq = InstallmentFrequency.fromRaw(
                        payloadObj.optString("defaultFrequency", InstallmentFrequency.MONTHLY.name)
                    )
                    ModulePayload.CalculatorPreset(
                        dailyPercent = daily,
                        weeklyPercent = weekly,
                        monthlyPercent = monthly,
                        marginBasis = marginBasis,
                        roundToThousand = roundToThousand,
                        defaultTenor = defaultTenor,
                        defaultFrequency = freq
                    )
                }

                AppModuleCategory.AGREEMENT_TEMPLATE -> {
                    val title = InputSanitizer.sanitizeText(
                        payloadObj.optString("templateTitle", rawName),
                        maxLength = 80
                    ).ifBlank { rawName }
                    val body = InputSanitizer.sanitizeText(
                        payloadObj.optString("templateBody", ""),
                        maxLength = 4800,
                        allowNewlines = true
                    )
                    require(body.length >= 20) {
                        "payload.templateBody minimal 20 karakter untuk template perjanjian."
                    }
                    ModulePayload.AgreementTemplate(
                        templateTitle = title,
                        templateBody = body
                    )
                }

                AppModuleCategory.RECEIPT_WA_PRESET -> {
                    val footer = InputSanitizer.sanitizeText(
                        payloadObj.optString("receiptFooterNote", ""),
                        maxLength = 200,
                        allowNewlines = false
                    )
                    val waTemplate = InputSanitizer.sanitizeText(
                        payloadObj.optString("waReminderTemplate", ""),
                        maxLength = 1000,
                        allowNewlines = true
                    )
                    require(footer.isNotBlank() || waTemplate.isNotBlank()) {
                        "Isi minimal salah satu: receiptFooterNote atau waReminderTemplate."
                    }
                    ModulePayload.ReceiptWaPreset(
                        receiptFooterNote = footer,
                        waReminderTemplate = waTemplate
                    )
                }

                AppModuleCategory.CUSTOM_CREDIT_FIELDS -> {
                    val sectionTitle = InputSanitizer.sanitizeText(
                        payloadObj.optString("sectionTitle", rawName),
                        maxLength = 60
                    ).ifBlank { rawName }
                    val fieldsArr = payloadObj.optJSONArray("fields")
                        ?: throw IllegalArgumentException("payload.fields (array) wajib diisi.")
                    require(fieldsArr.length() in 1..8) {
                        "Jumlah field form tambahan harus antara 1 sampai 8."
                    }
                    val specs = buildList {
                        val seenKeys = mutableSetOf<String>()
                        for (i in 0 until fieldsArr.length()) {
                            val item = fieldsArr.optJSONObject(i)
                                ?: throw IllegalArgumentException("Item field ke-${i + 1} tidak valid.")
                            val label = InputSanitizer.sanitizeText(
                                item.optString("label", ""),
                                maxLength = 50
                            )
                            require(label.length >= 2) {
                                "Label field ke-${i + 1} minimal 2 karakter."
                            }
                            val fKey = item.optString("key", "")
                                .ifBlank { slugifyKey(label) }
                                .lowercase()
                                .replace(Regex("[^a-z0-9_]"), "_")
                                .take(32)
                            require(fKey.isNotEmpty() && seenKeys.add(fKey)) {
                                "Key field '$fKey' kosong atau duplikat."
                            }
                            val placeholder = InputSanitizer.sanitizeText(
                                item.optString("placeholder", ""),
                                maxLength = 80
                            )
                            val required = item.optBoolean("required", false)
                            val maxLen = item.optInt("maxLength", 120).coerceIn(10, 300)
                            add(
                                CustomFieldSpec(
                                    key = fKey,
                                    label = label,
                                    placeholder = placeholder,
                                    required = required,
                                    maxLength = maxLen
                                )
                            )
                        }
                    }
                    ModulePayload.CustomCreditFields(
                        sectionTitle = sectionTitle,
                        fields = specs
                    )
                }

                AppModuleCategory.DASHBOARD_WIDGET -> {
                    val title = InputSanitizer.sanitizeText(
                        payloadObj.optString("title", rawName),
                        maxLength = 60
                    ).ifBlank { rawName }
                    val subtitle = InputSanitizer.sanitizeText(
                        payloadObj.optString("subtitle", ""),
                        maxLength = 100
                    )
                    val bodyText = InputSanitizer.sanitizeText(
                        payloadObj.optString("bodyText", ""),
                        maxLength = 400,
                        allowNewlines = true
                    )
                    require(bodyText.isNotBlank() || subtitle.isNotBlank()) {
                        "Widget Beranda harus memiliki subtitle atau bodyText."
                    }
                    val badgeText = InputSanitizer.sanitizeText(
                        payloadObj.optString("badgeText", "MODUL"),
                        maxLength = 24
                    )
                    val actionTarget = DashboardWidgetAction.fromRaw(
                        payloadObj.optString("actionTarget", DashboardWidgetAction.NONE.name)
                    )
                    ModulePayload.DashboardWidget(
                        title = title,
                        subtitle = subtitle,
                        bodyText = bodyText,
                        badgeText = badgeText,
                        actionTarget = actionTarget
                    )
                }

                AppModuleCategory.FEATURE_TOGGLE -> {
                    val feature = BuiltInFeatureModule.fromKey(payloadObj.optString("featureKey", ""))
                        ?: throw IllegalArgumentException("payload.featureKey fitur bawaan tidak dikenal.")
                    val defaultEnabled = payloadObj.optBoolean("defaultEnabled", true)
                    ModulePayload.FeatureToggle(
                        feature = feature,
                        defaultEnabled = defaultEnabled
                    )
                }
            }

            val canonical = buildCanonicalJson(
                moduleKey = safeKey,
                name = rawName,
                description = description,
                category = category,
                version = version,
                authorName = authorName,
                target = parsedTarget,
                payload = payload
            )

            ParsedModulePackage(
                schemaVersion = SCHEMA_VERSION,
                moduleKey = safeKey,
                name = rawName,
                description = description,
                category = category,
                version = version,
                authorName = authorName,
                target = parsedTarget,
                payload = payload,
                normalizedJson = canonical
            )
        }
    }

    fun buildFeatureTogglePackageJson(
        feature: BuiltInFeatureModule,
        enabled: Boolean,
        target: ModuleTargetSpec = ModuleTargetSpec()
    ): String {
        val normTarget = target.normalized()
        return buildCanonicalJson(
            moduleKey = buildFeatureRuleModuleKey(feature, normTarget),
            name = feature.title,
            description = "${feature.description} (${normTarget.summaryLabel()})".take(240),
            category = AppModuleCategory.FEATURE_TOGGLE,
            version = "1.0.0",
            authorName = "BukuKredit",
            target = normTarget,
            payload = ModulePayload.FeatureToggle(feature = feature, defaultEnabled = enabled)
        )
    }

    fun buildFeatureRuleModuleKey(
        feature: BuiltInFeatureModule,
        target: ModuleTargetSpec
    ): String {
        val norm = target.normalized()
        if (norm.scope == ModuleTargetScope.ALL) {
            return feature.docId
        }
        val signature = when (norm.scope) {
            ModuleTargetScope.ALL -> "all"
            ModuleTargetScope.BY_ROLE -> "role_${norm.roles.sorted().joinToString("_").lowercase()}"
            ModuleTargetScope.BY_ACCOUNT -> {
                val hash = StaffAuthConstants.sha256(norm.accountKeys.sorted().joinToString("|")).take(12)
                "acct_$hash"
            }
        }
        val base = feature.docId.removePrefix("builtin_")
        return "rule_${base}_$signature"
            .lowercase()
            .replace(Regex("[^a-z0-9_\\-]"), "_")
            .take(63)
    }

    fun buildCatalogExportJson(module: AppCatalogModule): String {
        val parsed = parsePackageJson(module.packageJson).getOrNull()
        return parsed?.withTarget(module.targetSpec())?.normalizedJson ?: module.packageJson
    }

    fun buildInstalledExportJson(module: InstalledWorkspaceModule): String {
        val parsed = parsePackageJson(module.packageJson).getOrNull()
        return parsed?.withTarget(module.targetSpec())?.normalizedJson ?: module.packageJson
    }

    fun sampleTemplateJson(category: AppModuleCategory): String {
        return when (category) {
            AppModuleCategory.CALCULATOR_PRESET -> buildCanonicalJson(
                moduleKey = "preset_elektronik_10pct",
                name = "Skema Kredit Elektronik Ringan",
                description = "Preset margin ringan bulanan 3.5%, mingguan 1.0%, harian 0.2% untuk barang elektronik.",
                category = category,
                version = "1.0.0",
                authorName = "BukuKredit Studio",
                target = ModuleTargetSpec(),
                payload = ModulePayload.CalculatorPreset(
                    dailyPercent = 0.2,
                    weeklyPercent = 1.0,
                    monthlyPercent = 3.5,
                    marginBasis = CreditMarginBasis.FROM_CASH_PRICE,
                    roundToThousand = true,
                    defaultTenor = 6L,
                    defaultFrequency = InstallmentFrequency.MONTHLY
                )
            )

            AppModuleCategory.AGREEMENT_TEMPLATE -> buildCanonicalJson(
                moduleKey = "akad_elektronik_garansi_toko",
                name = "Perjanjian Kredit Elektronik + Garansi",
                description = "Template akad kredit lengkap dengan klausul perawatan barang dan denda keterlambatan.",
                category = category,
                version = "1.0.0",
                authorName = "BukuKredit Legal",
                target = ModuleTargetSpec(),
                payload = ModulePayload.AgreementTemplate(
                    templateTitle = "Perjanjian Kredit Elektronik",
                    templateBody = "PERJANJIAN KREDIT BARANG\n\nPada hari ini {{tanggal_akad}}, antara {{nama_toko}} (Pihak Pertama) dan {{nama_pelanggan}} / NIK {{nik_pelanggan}} (Pihak Kedua) sepakat melaksanakan transaksi {{nama_barang}} senilai {{total_harga}} dengan DP {{uang_muka}} dan angsuran {{nominal_cicilan}} x {{jumlah_cicilan}} ({{frekuensi}}).\n\nBarang tetap menjadi jaminan hingga pelunasan seluruh kewajiban."
                )
            )

            AppModuleCategory.RECEIPT_WA_PRESET -> buildCanonicalJson(
                moduleKey = "paket_struk_wa_ramah",
                name = "Footer Kwitansi & Pesan WA Ramah",
                description = "Catatan kwitansi resmi beserta template pengingat WhatsApp sopan untuk kolektor.",
                category = category,
                version = "1.0.0",
                authorName = "BukuKredit",
                target = ModuleTargetSpec(),
                payload = ModulePayload.ReceiptWaPreset(
                    receiptFooterNote = "Terima kasih telah membayar tepat waktu. Simpan struk ini sebagai bukti pembayaran resmi.",
                    waReminderTemplate = "Halo Bapak/Ibu {{nama_pelanggan}}, pengingat ramah dari {{nama_toko}} untuk angsuran {{nama_barang}} sebesar {{nominal_cicilan}} (jatuh tempo {{jatuh_tempo}}). Terima kasih."
                )
            )

            AppModuleCategory.CUSTOM_CREDIT_FIELDS -> buildCanonicalJson(
                moduleKey = "form_imei_dan_penjamin",
                name = "Data IMEI HP & Penjamin Keluarga",
                description = "Menambahkan input Nomor IMEI/Seri dan Nama Penjamin pada saat pembuatan kredit baru.",
                category = category,
                version = "1.0.0",
                authorName = "BukuKredit",
                target = ModuleTargetSpec(),
                payload = ModulePayload.CustomCreditFields(
                    sectionTitle = "Detail Tambahan Barang & Penjamin",
                    fields = listOf(
                        CustomFieldSpec(
                            key = "imei_serial",
                            label = "Nomor IMEI / Serial Number",
                            placeholder = "Contoh: 356938035643809",
                            required = false,
                            maxLength = 60
                        ),
                        CustomFieldSpec(
                            key = "nama_penjamin",
                            label = "Nama & No. HP Penjamin",
                            placeholder = "Contoh: Budi (0812xxxx)",
                            required = false,
                            maxLength = 100
                        )
                    )
                )
            )

            AppModuleCategory.DASHBOARD_WIDGET -> buildCanonicalJson(
                moduleKey = "widget_target_harian_tim",
                name = "Panduan Target Kolektor Harian",
                description = "Kartu pengingat SOP penagihan & target harian langsung di Beranda.",
                category = category,
                version = "1.0.0",
                authorName = "BukuKredit",
                target = ModuleTargetSpec(),
                payload = ModulePayload.DashboardWidget(
                    title = "Target Harian & SOP Penagihan",
                    subtitle = "Prioritaskan jatuh tempo hari ini sebelum pukul 16.00",
                    bodyText = "Pastikan setiap pembayaran langsung dicatat ke aplikasi agar kwitansi digital & laporan setoran harian langsung sinkron.",
                    badgeText = "SOP TOKO",
                    actionTarget = DashboardWidgetAction.CREDITS
                )
            )

            AppModuleCategory.FEATURE_TOGGLE -> buildFeatureTogglePackageJson(
                feature = BuiltInFeatureModule.DAILY_REMITTANCE,
                enabled = true
            )
        }
    }

    fun slugifyKey(raw: String): String {
        val cleaned = raw.trim().lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(50)
        return cleaned.ifEmpty { "modul_kustom" }
    }

    private fun buildCanonicalJson(
        moduleKey: String,
        name: String,
        description: String,
        category: AppModuleCategory,
        version: String,
        authorName: String,
        target: ModuleTargetSpec,
        payload: ModulePayload
    ): String {
        val normTarget = target.normalized()
        val payloadObj = JSONObject()
        when (payload) {
            is ModulePayload.CalculatorPreset -> {
                payloadObj.put("dailyPercent", payload.dailyPercent)
                payloadObj.put("weeklyPercent", payload.weeklyPercent)
                payloadObj.put("monthlyPercent", payload.monthlyPercent)
                payloadObj.put("marginBasis", payload.marginBasis.name)
                payloadObj.put("roundToThousand", payload.roundToThousand)
                payloadObj.put("defaultTenor", payload.defaultTenor)
                payloadObj.put("defaultFrequency", payload.defaultFrequency.name)
            }

            is ModulePayload.AgreementTemplate -> {
                payloadObj.put("templateTitle", payload.templateTitle)
                payloadObj.put("templateBody", payload.templateBody)
            }

            is ModulePayload.ReceiptWaPreset -> {
                payloadObj.put("receiptFooterNote", payload.receiptFooterNote)
                payloadObj.put("waReminderTemplate", payload.waReminderTemplate)
            }

            is ModulePayload.CustomCreditFields -> {
                payloadObj.put("sectionTitle", payload.sectionTitle)
                val arr = JSONArray()
                payload.fields.forEach { field ->
                    arr.put(
                        JSONObject().apply {
                            put("key", field.key)
                            put("label", field.label)
                            put("placeholder", field.placeholder)
                            put("required", field.required)
                            put("maxLength", field.maxLength)
                        }
                    )
                }
                payloadObj.put("fields", arr)
            }

            is ModulePayload.DashboardWidget -> {
                payloadObj.put("title", payload.title)
                payloadObj.put("subtitle", payload.subtitle)
                payloadObj.put("bodyText", payload.bodyText)
                payloadObj.put("badgeText", payload.badgeText)
                payloadObj.put("actionTarget", payload.actionTarget.name)
            }

            is ModulePayload.FeatureToggle -> {
                payloadObj.put("featureKey", payload.feature.name)
                payloadObj.put("defaultEnabled", payload.defaultEnabled)
            }
        }

        val targetObj = JSONObject().apply {
            put("scope", normTarget.scope.name)
            put("roles", JSONArray().apply { normTarget.roles.forEach { put(it) } })
            put("accountKeys", JSONArray().apply { normTarget.accountKeys.forEach { put(it) } })
        }

        return JSONObject().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("moduleKey", moduleKey)
            put("name", name)
            put("description", description)
            put("category", category.name)
            put("version", version)
            put("authorName", authorName)
            put("target", targetObj)
            put("payload", payloadObj)
        }.toString(2)
    }
}
