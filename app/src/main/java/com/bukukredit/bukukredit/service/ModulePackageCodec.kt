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
import com.bukukredit.bukukredit.data.preferences.AppearanceThemeKind
import com.bukukredit.bukukredit.data.preferences.BackdropStylePreset
import com.bukukredit.bukukredit.data.preferences.CornerStylePreset
import com.bukukredit.bukukredit.data.preferences.CoverAnimationRenderer
import com.bukukredit.bukukredit.data.preferences.CreditMarginBasis
import com.bukukredit.bukukredit.data.preferences.CustomAppearanceThemeSpec
import com.bukukredit.bukukredit.data.preferences.CustomCoverThemeSpec
import com.bukukredit.bukukredit.data.preferences.FloatingSurfaceShapePreset
import com.bukukredit.bukukredit.data.preferences.GlassMaterialStyle
import com.bukukredit.bukukredit.data.preferences.ResolvedAppearanceThemeOption
import com.bukukredit.bukukredit.data.preferences.ResolvedCoverThemeOption
import com.bukukredit.bukukredit.data.preferences.ScreenCoverTheme
import com.bukukredit.bukukredit.data.preferences.TopBoundaryShapePreset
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
    const val MAX_BUNDLE_BYTES = 256 * 1024
    private val VALID_KEY_REGEX = Regex("^[a-z0-9][a-z0-9_\\-]{1,62}$")

    data class FeatureMetadataOverride(
        val name: String,
        val description: String,
        val version: String,
        val customThemesCount: Int = 0
    )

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

    enum class HotfixBannerSeverity(val labelId: String) {
        INFO("Info"),
        WARNING("Peringatan"),
        CRITICAL("Penting");

        companion object {
            fun fromRaw(raw: String?): HotfixBannerSeverity {
                return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: INFO
            }
        }
    }

    data class HotfixBanner(
        val title: String,
        val message: String,
        val severity: HotfixBannerSeverity = HotfixBannerSeverity.INFO,
        val dismissible: Boolean = true
    )

    data class HotfixValidationRules(
        val minDownPaymentPercent: Double? = null,
        val maxTenor: Int? = null,
        val maxCreditAmount: Long? = null,
        val requireCustomerPhone: Boolean? = null,
        val requireCustomerKtp: Boolean? = null,
        val minPasswordLength: Int? = null
    )

    data class HotfixCalculatorOverrides(
        val roundingUnit: Long? = null,
        val lateFeePercentPerDay: Double? = null,
        val gracePeriodDays: Int? = null
    )

    enum class FeatureBundleEntryPoint(val labelId: String) {
        DASHBOARD_CARD("Kartu Beranda"),
        SETTINGS_CARD("Kartu Pengaturan"),
        BOTH("Beranda & Pengaturan");

        companion object {
            fun fromRaw(raw: String?): FeatureBundleEntryPoint {
                return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
                    ?: DASHBOARD_CARD
            }
        }
    }

    enum class FeatureMetricKey(val labelId: String) {
        TOTAL_RECEIVABLES("Total Piutang Aktif"),
        ACTIVE_CREDITS("Kontrak Aktif"),
        OVERDUE_COUNT("Jatuh Tempo / Terlambat"),
        TODAY_INFLOW("Pemasukan Hari Ini"),
        TODAY_OUTFLOW("Pengeluaran Hari Ini"),
        MONTH_NET("Arus Kas Bersih Bulan Ini"),
        CUSTOMERS_COUNT("Total Pelanggan / Debitur"),
        PAID_OFF_COUNT("Kontrak Lunas"),
        PENDING_REMITTANCES("Setoran Menunggu Verifikasi"),
        BAD_DEBT_COUNT("Daftar Macet / Blacklist");

        companion object {
            fun fromRaw(raw: String?): FeatureMetricKey? {
                return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
            }
        }
    }

    enum class FeatureBundleActionTarget(val labelId: String) {
        CREDITS("Buka Kredit / Pinjaman"),
        REPORTS("Buka Laporan Keuangan"),
        CATALOG("Buka Katalog & Pelanggan"),
        CALCULATOR("Buka Kalkulator Cicilan"),
        REMITTANCE("Buka Setoran Harian"),
        SETTINGS("Buka Pengaturan");

        companion object {
            fun fromRaw(raw: String?): FeatureBundleActionTarget {
                return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
                    ?: CREDITS
            }
        }
    }

    data class FormulaInputDef(
        val key: String,
        val label: String,
        val defaultValue: Double = 0.0,
        val unitHint: String = ""
    )

    sealed interface FeatureBundleBlock {
        val id: String

        data class MetricKpi(
            override val id: String,
            val label: String,
            val metricKey: FeatureMetricKey,
            val note: String = ""
        ) : FeatureBundleBlock

        data class InfoCard(
            override val id: String,
            val title: String,
            val body: String,
            val accent: String = "PRIMARY"
        ) : FeatureBundleBlock

        data class Checklist(
            override val id: String,
            val title: String,
            val items: List<String>
        ) : FeatureBundleBlock

        data class FormulaCalculator(
            override val id: String,
            val title: String,
            val description: String = "",
            val inputs: List<FormulaInputDef>,
            val formulaExpression: String,
            val resultLabel: String,
            val resultPrefix: String = "Rp ",
            val resultSuffix: String = "",
            val roundingUnit: Long = 0L
        ) : FeatureBundleBlock

        data class QuickAction(
            override val id: String,
            val label: String,
            val actionTarget: FeatureBundleActionTarget,
            val helperText: String = ""
        ) : FeatureBundleBlock
    }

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
            val defaultEnabled: Boolean,
            val uninstalled: Boolean = false,
            val coverThemes: List<String> = emptyList(),
            val customCoverThemes: List<CustomCoverThemeSpec> = emptyList(),
            val defaultCoverThemeId: String = "",
            val customAppearanceThemes: List<CustomAppearanceThemeSpec> = emptyList(),
            val defaultAppearanceThemeId: String = ""
        ) : ModulePayload

        data class BehaviorHotfix(
            val priority: Int = 100,
            val minAppVersionCode: Int = 0,
            val maxAppVersionCode: Int = 0,
            val patchNotes: String = "",
            val uiTextOverrides: Map<String, String> = emptyMap(),
            val featureForcedStates: Map<String, Boolean> = emptyMap(),
            val validationRules: HotfixValidationRules = HotfixValidationRules(),
            val calculatorOverrides: HotfixCalculatorOverrides = HotfixCalculatorOverrides(),
            val announcementBanner: HotfixBanner? = null
        ) : ModulePayload

        data class FeatureBundle(
            val screenTitle: String,
            val subtitle: String = "",
            val badgeText: String = "FITUR BARU",
            val iconKey: String = "EXTENSION",
            val entryPoint: FeatureBundleEntryPoint = FeatureBundleEntryPoint.DASHBOARD_CARD,
            val blocks: List<FeatureBundleBlock>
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

    /**
     * Parses either a single module JSON object, a JSON array of modules, or a bundle wrapper
     * `{ "bundleVersion": 1, "modules": [ ... ] }` so users can update multiple features/themes in 1 file.
     */
    fun parsePackageOrBundleJson(rawJson: String): Result<List<ParsedModulePackage>> {
        return runCatching {
            val trimmed = rawJson.trim().removePrefix("\uFEFF")
            require(trimmed.isNotEmpty()) { "Isi file modul JSON kosong." }
            require(trimmed.toByteArray(Charsets.UTF_8).size <= MAX_BUNDLE_BYTES) {
                "Ukuran file modul terlalu besar (maksimal 256 KB)."
            }
            when {
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(trimmed)
                    require(arr.length() in 1..40) { "Paket array modul harus berisi 1..40 modul." }
                    (0 until arr.length()).map { idx ->
                        val item = arr.optJSONObject(idx)
                            ?: throw IllegalArgumentException("Item modul ke-${idx + 1} bukan objek JSON.")
                        parsePackageJson(item.toString()).getOrThrow()
                    }
                }
                trimmed.startsWith("{") -> {
                    val root = JSONObject(trimmed)
                    val bundleModules = root.optJSONArray("modules")
                    if (bundleModules != null && !root.has("category")) {
                        require(bundleModules.length() in 1..40) { "Bundle modul harus berisi 1..40 modul." }
                        (0 until bundleModules.length()).map { idx ->
                            val item = bundleModules.optJSONObject(idx)
                                ?: throw IllegalArgumentException("Modul bundle ke-${idx + 1} bukan objek JSON.")
                            parsePackageJson(item.toString()).getOrThrow()
                        }
                    } else {
                        listOf(parsePackageJson(trimmed).getOrThrow())
                    }
                }
                else -> throw IllegalArgumentException("Format file bukan paket modul JSON (.bkmod / .json) yang valid.")
            }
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
                    val uninstalled = payloadObj.optBoolean("uninstalled", false)
                    val defaultEnabled = if (uninstalled) false else payloadObj.optBoolean("defaultEnabled", true)
                    val coverThemes = buildList {
                        if (feature == BuiltInFeatureModule.FULLSCREEN_COVER) {
                            val themesArr = payloadObj.optJSONArray("coverThemes")
                            if (themesArr != null) {
                                val seen = mutableSetOf<String>()
                                for (i in 0 until themesArr.length()) {
                                    val rawTheme = themesArr.optString(i, "").trim()
                                    val matched = ScreenCoverTheme.entries.firstOrNull {
                                        it.name.equals(rawTheme, ignoreCase = true)
                                    }
                                    if (matched != null && seen.add(matched.name)) {
                                        add(matched.name)
                                    }
                                }
                            }
                        }
                    }
                    val customCoverThemes = buildList {
                        if (feature == BuiltInFeatureModule.FULLSCREEN_COVER) {
                            val customArr = payloadObj.optJSONArray("customThemes")
                            if (customArr != null) {
                                val seenIds = mutableSetOf<String>()
                                for (i in 0 until customArr.length().coerceAtMost(24)) {
                                    val cObj = customArr.optJSONObject(i) ?: continue
                                    val cLabel = InputSanitizer.sanitizeText(
                                        cObj.optString("label", cObj.optString("name", "")),
                                        maxLength = 60
                                    )
                                    if (cLabel.length < 2) continue
                                    val cId = slugifyKey(cObj.optString("id", "").ifBlank { cLabel }).take(48)
                                    if (!seenIds.add(cId)) continue
                                    val cSubtitle = InputSanitizer.sanitizeText(
                                        cObj.optString("subtitle", cObj.optString("description", "Tema animasi kustom JSON")),
                                        maxLength = 140
                                    )
                                    val cRenderer = CoverAnimationRenderer.fromRaw(
                                        cObj.optString("renderer", cObj.optString("animationType", "WINDOWS_BUBBLES"))
                                    )
                                    val bgStart = CustomCoverThemeSpec.parseHexColor(
                                        cObj.optString("backgroundStartHex", cObj.optString("bgStart", "")),
                                        0xFF020617
                                    )
                                    val bgEnd = CustomCoverThemeSpec.parseHexColor(
                                        cObj.optString("backgroundEndHex", cObj.optString("bgEnd", "")),
                                        0xFF0F172A
                                    )
                                    val primaryHex = CustomCoverThemeSpec.parseHexColor(
                                        cObj.optString("primaryHex", cObj.optString("primaryColor", "")),
                                        0xFF38BDF8
                                    )
                                    val secondaryHex = CustomCoverThemeSpec.parseHexColor(
                                        cObj.optString("secondaryHex", cObj.optString("secondaryColor", "")),
                                        0xFFF472B6
                                    )
                                    val accentHex = CustomCoverThemeSpec.parseHexColor(
                                        cObj.optString("accentHex", cObj.optString("accentColor", "")),
                                        0xFFFBBF24
                                    )
                                    val densityVal = cObj.optDouble("density", 1.0).toFloat().coerceIn(0.4f, 2.0f)
                                    val speedVal = cObj.optDouble(
                                        "speedMultiplier",
                                        cObj.optDouble("speed", 1.0)
                                    ).toFloat().coerceIn(0.4f, 2.5f)
                                    val symbolsList = buildList {
                                        val symArr = cObj.optJSONArray("symbols")
                                        if (symArr != null) {
                                            for (sIdx in 0 until symArr.length().coerceAtMost(12)) {
                                                val sym = InputSanitizer.sanitizeText(
                                                    symArr.optString(sIdx, ""),
                                                    maxLength = 12
                                                )
                                                if (sym.isNotEmpty()) add(sym)
                                            }
                                        }
                                    }
                                    val marquee = InputSanitizer.sanitizeText(
                                        cObj.optString("marqueeText", ""),
                                        maxLength = 80
                                    )
                                    val badge = InputSanitizer.sanitizeText(
                                        cObj.optString("badge", "JSON"),
                                        maxLength = 16
                                    ).ifBlank { "JSON" }
                                    val pureBlack = cObj.optBoolean(
                                        "isPureBlackClock",
                                        cRenderer == CoverAnimationRenderer.SOLID_CLOCK
                                    )
                                    add(
                                        CustomCoverThemeSpec(
                                            id = cId,
                                            label = cLabel,
                                            subtitle = cSubtitle,
                                            renderer = cRenderer,
                                            backgroundStartHex = bgStart,
                                            backgroundEndHex = bgEnd,
                                            primaryHex = primaryHex,
                                            secondaryHex = secondaryHex,
                                            accentHex = accentHex,
                                            density = densityVal,
                                            speedMultiplier = speedVal,
                                            symbols = symbolsList,
                                            marqueeText = marquee,
                                            badge = badge,
                                            isPureBlackClock = pureBlack
                                        ).sanitized()
                                    )
                                }
                            }
                        }
                    }
                    val defaultCoverThemeId = if (feature == BuiltInFeatureModule.FULLSCREEN_COVER) {
                        InputSanitizer.sanitizeText(
                            payloadObj.optString("defaultThemeId", ""),
                            maxLength = 64
                        )
                    } else {
                        ""
                    }
                    val customAppearanceThemes = buildList {
                        if (feature == BuiltInFeatureModule.APPEARANCE_THEME) {
                            val arr = payloadObj.optJSONArray("customThemes")
                                ?: payloadObj.optJSONArray("appearanceThemes")
                                ?: payloadObj.optJSONArray("customAppearanceThemes")
                            if (arr != null) {
                                val builtInIds = ResolvedAppearanceThemeOption.builtInDefaults()
                                    .map { it.id.lowercase() }.toSet()
                                val builtInLabels = ResolvedAppearanceThemeOption.builtInDefaults()
                                    .map { it.label.trim().lowercase() }.toSet()
                                val seenIds = mutableSetOf<String>()
                                val seenLabels = mutableSetOf<String>()
                                for (i in 0 until arr.length().coerceAtMost(100)) {
                                    val cObj = arr.optJSONObject(i) ?: continue
                                    val cLabel = InputSanitizer.sanitizeText(
                                        cObj.optString("label", cObj.optString("name", "")),
                                        maxLength = 48
                                    )
                                    if (cLabel.length < 2) continue
                                    val normLabel = cLabel.trim().lowercase()
                                    val cId = slugifyKey(cObj.optString("id", "").ifBlank { cLabel }).take(48)
                                    if (cId in builtInIds || normLabel in builtInLabels) continue
                                    if (!seenIds.add(cId) || !seenLabels.add(normLabel)) continue
                                    val kind = AppearanceThemeKind.fromRaw(
                                        cObj.optString("kind", cObj.optString("styleType", cObj.optString("type", "GLASS")))
                                    )
                                    val rawBgCandidate = CustomAppearanceThemeSpec.parseHexColor(
                                        cObj.optString("backgroundHex", cObj.optString("bgColor", "")),
                                        0L
                                    )
                                    val inferredDark = if (rawBgCandidate != 0L) {
                                        val r = ((rawBgCandidate shr 16) and 0xFF) / 255.0
                                        val g = ((rawBgCandidate shr 8) and 0xFF) / 255.0
                                        val b = (rawBgCandidate and 0xFF) / 255.0
                                        (0.2126 * r + 0.7152 * g + 0.0722 * b) < 0.45
                                    } else {
                                        false
                                    }
                                    val isDark = when {
                                        cObj.has("isDark") -> cObj.optBoolean("isDark", inferredDark)
                                        cObj.has("darkMode") -> cObj.optBoolean("darkMode", inferredDark)
                                        else -> inferredDark
                                    }
                                    val defaultPrimary = if (isDark) 0xFF34D399 else 0xFF0D9488
                                    val defaultSecondary = if (isDark) 0xFF38BDF8 else 0xFF0284C7
                                    val defaultTertiary = if (isDark) 0xFFC084FC else 0xFF6366F1
                                    val defaultBg = if (isDark) 0xFF0B131E else 0xFFF2F6FA
                                    val defaultSurf = if (isDark) 0xFF152233 else 0xFFFFFFFF
                                    val primaryHex = CustomAppearanceThemeSpec.parseHexColor(
                                        cObj.optString("primaryHex", cObj.optString("primaryColor", "")),
                                        defaultPrimary
                                    )
                                    val secondaryHex = CustomAppearanceThemeSpec.parseHexColor(
                                        cObj.optString("secondaryHex", cObj.optString("secondaryColor", "")),
                                        defaultSecondary
                                    )
                                    val tertiaryHex = CustomAppearanceThemeSpec.parseHexColor(
                                        cObj.optString("tertiaryHex", cObj.optString("accentColor", "")),
                                        defaultTertiary
                                    )
                                    val backgroundHex = CustomAppearanceThemeSpec.parseHexColor(
                                        cObj.optString("backgroundHex", cObj.optString("bgColor", "")),
                                        defaultBg
                                    )
                                    val surfaceHex = CustomAppearanceThemeSpec.parseHexColor(
                                        cObj.optString("surfaceHex", cObj.optString("cardColor", "")),
                                        defaultSurf
                                    )
                                    val cSubtitle = InputSanitizer.sanitizeText(
                                        cObj.optString("subtitle", cObj.optString("description", "")),
                                        maxLength = 120
                                    )
                                    val rawMat = cObj.optString("glassMaterialStyle", cObj.optString("materialStyle", ""))
                                    val glassMat = GlassMaterialStyle.entries.firstOrNull {
                                        it.name.equals(rawMat.trim(), ignoreCase = true)
                                    } ?: if (kind == AppearanceThemeKind.GLASS) GlassMaterialStyle.ICE_CRYSTAL else GlassMaterialStyle.STANDARD
                                    val rawBackdrop = cObj.optString("backdropStyle", "")
                                    val backdropPreset = BackdropStylePreset.entries.firstOrNull {
                                        it.name.equals(rawBackdrop.trim(), ignoreCase = true)
                                    } ?: if (kind == AppearanceThemeKind.GLASS) BackdropStylePreset.CRYSTAL_GLASS_CLEAR else BackdropStylePreset.SYSTEM_CLEAN
                                    val blurVal = cObj.optDouble("blurRadiusDp", if (kind == AppearanceThemeKind.GLASS) 24.0 else 0.0).toFloat()
                                    val alphaVal = cObj.optDouble("glassSurfaceAlpha", if (kind == AppearanceThemeKind.GLASS) 0.62 else 1.0).toFloat()
                                    val borderAlphaVal = cObj.optDouble("glassBorderAlpha", if (kind == AppearanceThemeKind.GLASS) 0.34 else 0.14).toFloat()
                                    val cornerPreset = CornerStylePreset.entries.firstOrNull {
                                        it.name.equals(cObj.optString("cornerStyle", "").trim(), ignoreCase = true)
                                    } ?: CornerStylePreset.ROUNDED
                                    val shapePreset = FloatingSurfaceShapePreset.entries.firstOrNull {
                                        it.name.equals(cObj.optString("floatingShape", "").trim(), ignoreCase = true)
                                    } ?: FloatingSurfaceShapePreset.STANDARD_ROUNDED
                                    val topBoundaryPreset = TopBoundaryShapePreset.entries.firstOrNull {
                                        it.name.equals(cObj.optString("topBoundaryShape", "").trim(), ignoreCase = true)
                                    } ?: TopBoundaryShapePreset.CAPSULE_ISLAND
                                    val badge = InputSanitizer.sanitizeText(
                                        cObj.optString("badge", if (kind == AppearanceThemeKind.GLASS) "KACA JSON" else "STANDAR JSON"),
                                        maxLength = 16
                                    )
                                    add(
                                        CustomAppearanceThemeSpec(
                                            id = cId,
                                            label = cLabel,
                                            subtitle = cSubtitle,
                                            kind = kind,
                                            isDark = isDark,
                                            primaryHex = primaryHex,
                                            secondaryHex = secondaryHex,
                                            tertiaryHex = tertiaryHex,
                                            backgroundHex = backgroundHex,
                                            surfaceHex = surfaceHex,
                                            glassMaterialStyle = glassMat,
                                            backdropStyle = backdropPreset,
                                            blurRadiusDp = blurVal,
                                            glassSurfaceAlpha = alphaVal,
                                            glassBorderAlpha = borderAlphaVal,
                                            cornerStyle = cornerPreset,
                                            floatingShape = shapePreset,
                                            topBoundaryShape = topBoundaryPreset,
                                            badge = badge
                                        ).sanitized()
                                    )
                                }
                            }
                        }
                    }
                    val defaultAppearanceThemeId = if (feature == BuiltInFeatureModule.APPEARANCE_THEME) {
                        InputSanitizer.sanitizeText(
                            payloadObj.optString("defaultThemeId", payloadObj.optString("defaultAppearanceThemeId", "")),
                            maxLength = 64
                        )
                    } else {
                        ""
                    }
                    ModulePayload.FeatureToggle(
                        feature = feature,
                        defaultEnabled = defaultEnabled,
                        uninstalled = uninstalled,
                        coverThemes = coverThemes,
                        customCoverThemes = customCoverThemes,
                        defaultCoverThemeId = defaultCoverThemeId,
                        customAppearanceThemes = customAppearanceThemes,
                        defaultAppearanceThemeId = defaultAppearanceThemeId
                    )
                }

                AppModuleCategory.BEHAVIOR_HOTFIX -> {
                    val priority = payloadObj.optInt("priority", 100).coerceIn(0, 1000)
                    val minVer = payloadObj.optInt("minAppVersionCode", 0).coerceAtLeast(0)
                    val maxVer = payloadObj.optInt("maxAppVersionCode", 0).coerceAtLeast(0)
                    require(maxVer == 0 || maxVer >= minVer) {
                        "maxAppVersionCode harus >= minAppVersionCode."
                    }
                    val patchNotes = InputSanitizer.sanitizeText(
                        payloadObj.optString("patchNotes", ""),
                        maxLength = 300,
                        allowNewlines = true
                    )

                    val uiTextOverrides = linkedMapOf<String, String>()
                    payloadObj.optJSONObject("uiTextOverrides")?.let { obj ->
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next().trim()
                            require(k.matches(Regex("^[a-z0-9_.-]{2,64}$"))) {
                                "Kunci uiTextOverrides tidak valid: $k"
                            }
                            require(uiTextOverrides.size < 40) {
                                "Maksimal 40 entri uiTextOverrides per paket hotfix."
                            }
                            val v = InputSanitizer.sanitizeText(obj.optString(k, ""), maxLength = 240, allowNewlines = true)
                            if (v.isNotBlank()) uiTextOverrides[k] = v
                        }
                    }

                    val featureForcedStates = linkedMapOf<String, Boolean>()
                    payloadObj.optJSONObject("featureForcedStates")?.let { obj ->
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val rawFeatKey = keys.next().trim()
                            val feat = BuiltInFeatureModule.fromKey(rawFeatKey)
                                ?: throw IllegalArgumentException("Kunci featureForcedStates tidak dikenal: $rawFeatKey")
                            featureForcedStates[feat.name] = obj.optBoolean(rawFeatKey, feat.defaultEnabled)
                        }
                    }

                    val valObj = payloadObj.optJSONObject("validationRules")
                    val validationRules = if (valObj != null) {
                        val minDp = if (valObj.has("minDownPaymentPercent") && !valObj.isNull("minDownPaymentPercent")) {
                            valObj.optDouble("minDownPaymentPercent", Double.NaN).also {
                                require(!it.isNaN() && it in 0.0..95.0) { "minDownPaymentPercent harus 0..95." }
                            }
                        } else null
                        val maxTenor = if (valObj.has("maxTenor") && !valObj.isNull("maxTenor")) {
                            valObj.optInt("maxTenor", 0).also {
                                require(it in 1..3650) { "maxTenor harus 1..3650." }
                            }
                        } else null
                        val maxCredit = if (valObj.has("maxCreditAmount") && !valObj.isNull("maxCreditAmount")) {
                            valObj.optLong("maxCreditAmount", 0L).also {
                                require(it in 10_000L..100_000_000_000L) { "maxCreditAmount tidak valid." }
                            }
                        } else null
                        val reqPhone = if (valObj.has("requireCustomerPhone") && !valObj.isNull("requireCustomerPhone")) {
                            valObj.optBoolean("requireCustomerPhone")
                        } else null
                        val reqKtp = if (valObj.has("requireCustomerKtp") && !valObj.isNull("requireCustomerKtp")) {
                            valObj.optBoolean("requireCustomerKtp")
                        } else null
                        val minPass = if (valObj.has("minPasswordLength") && !valObj.isNull("minPasswordLength")) {
                            valObj.optInt("minPasswordLength", 6).also {
                                require(it in 4..32) { "minPasswordLength harus 4..32." }
                            }
                        } else null
                        HotfixValidationRules(
                            minDownPaymentPercent = minDp,
                            maxTenor = maxTenor,
                            maxCreditAmount = maxCredit,
                            requireCustomerPhone = reqPhone,
                            requireCustomerKtp = reqKtp,
                            minPasswordLength = minPass
                        )
                    } else HotfixValidationRules()

                    val calcObj = payloadObj.optJSONObject("calculatorOverrides")
                    val allowedRounding = setOf(0L, 100L, 500L, 1000L, 5000L, 10000L)
                    val calculatorOverrides = if (calcObj != null) {
                        val roundUnit = if (calcObj.has("roundingUnit") && !calcObj.isNull("roundingUnit")) {
                            calcObj.optLong("roundingUnit", -1L).also {
                                require(it in allowedRounding) {
                                    "roundingUnit harus salah satu dari 0, 100, 500, 1000, 5000, 10000."
                                }
                            }
                        } else null
                        val lateFee = if (calcObj.has("lateFeePercentPerDay") && !calcObj.isNull("lateFeePercentPerDay")) {
                            calcObj.optDouble("lateFeePercentPerDay", Double.NaN).also {
                                require(!it.isNaN() && it in 0.0..10.0) { "lateFeePercentPerDay harus 0..10." }
                            }
                        } else null
                        val graceDays = if (calcObj.has("gracePeriodDays") && !calcObj.isNull("gracePeriodDays")) {
                            calcObj.optInt("gracePeriodDays", -1).also {
                                require(it in 0..60) { "gracePeriodDays harus 0..60." }
                            }
                        } else null
                        HotfixCalculatorOverrides(
                            roundingUnit = roundUnit,
                            lateFeePercentPerDay = lateFee,
                            gracePeriodDays = graceDays
                        )
                    } else HotfixCalculatorOverrides()

                    val bannerObj = payloadObj.optJSONObject("announcementBanner")
                    val announcementBanner = if (bannerObj != null) {
                        val bTitle = InputSanitizer.sanitizeText(bannerObj.optString("title", ""), maxLength = 80)
                        val bMsg = InputSanitizer.sanitizeText(bannerObj.optString("message", ""), maxLength = 300, allowNewlines = true)
                        require(bTitle.isNotBlank() && bMsg.isNotBlank()) {
                            "announcementBanner membutuhkan title dan message."
                        }
                        HotfixBanner(
                            title = bTitle,
                            message = bMsg,
                            severity = HotfixBannerSeverity.fromRaw(bannerObj.optString("severity", "INFO")),
                            dismissible = bannerObj.optBoolean("dismissible", true)
                        )
                    } else null

                    val hasAnyEffect = uiTextOverrides.isNotEmpty() ||
                        featureForcedStates.isNotEmpty() ||
                        validationRules != HotfixValidationRules() ||
                        calculatorOverrides != HotfixCalculatorOverrides() ||
                        announcementBanner != null
                    require(hasAnyEffect) {
                        "Paket BEHAVIOR_HOTFIX minimal harus berisi satu perbaikan (uiTextOverrides, featureForcedStates, validationRules, calculatorOverrides, atau announcementBanner)."
                    }

                    ModulePayload.BehaviorHotfix(
                        priority = priority,
                        minAppVersionCode = minVer,
                        maxAppVersionCode = maxVer,
                        patchNotes = patchNotes,
                        uiTextOverrides = uiTextOverrides,
                        featureForcedStates = featureForcedStates,
                        validationRules = validationRules,
                        calculatorOverrides = calculatorOverrides,
                        announcementBanner = announcementBanner
                    )
                }

                AppModuleCategory.FEATURE_BUNDLE -> {
                    val screenTitle = InputSanitizer.sanitizeText(
                        payloadObj.optString("screenTitle", ""),
                        maxLength = 80
                    )
                    require(screenTitle.length >= 2) { "FEATURE_BUNDLE wajib memiliki screenTitle minimal 2 karakter." }
                    val subtitle = InputSanitizer.sanitizeText(
                        payloadObj.optString("subtitle", ""),
                        maxLength = 160
                    )
                    val badgeText = InputSanitizer.sanitizeText(
                        payloadObj.optString("badgeText", "FITUR BARU"),
                        maxLength = 24
                    )
                    val allowedIcons = setOf("CALCULATOR", "RECEIPT", "WALLET", "STAR", "LIST", "CHECKLIST", "CHART", "INFO", "EXTENSION")
                    val rawIcon = payloadObj.optString("iconKey", "EXTENSION").trim().uppercase()
                    val iconKey = if (rawIcon in allowedIcons) rawIcon else "EXTENSION"
                    val entryPoint = FeatureBundleEntryPoint.fromRaw(
                        payloadObj.optString("entryPoint", FeatureBundleEntryPoint.DASHBOARD_CARD.name)
                    )

                    val blocksArr = payloadObj.optJSONArray("blocks")
                        ?: throw IllegalArgumentException("FEATURE_BUNDLE wajib memiliki array payload.blocks.")
                    require(blocksArr.length() in 1..16) { "Jumlah blocks pada FEATURE_BUNDLE harus antara 1..16." }

                    val blocks = mutableListOf<FeatureBundleBlock>()
                    val seenBlockIds = mutableSetOf<String>()
                    for (i in 0 until blocksArr.length()) {
                        val bObj = blocksArr.optJSONObject(i)
                            ?: throw IllegalArgumentException("Block ke-${i + 1} bukan objek JSON.")
                        val blockId = slugifyKey(bObj.optString("id", "block_${i + 1}")).take(40)
                        require(seenBlockIds.add(blockId)) { "ID block duplikat: $blockId" }
                        val blockType = bObj.optString("type", "").trim().uppercase()
                        val block: FeatureBundleBlock = when (blockType) {
                            "METRIC_KPI" -> {
                                val label = InputSanitizer.sanitizeText(bObj.optString("label", ""), maxLength = 60)
                                require(label.isNotBlank()) { "Block METRIC_KPI wajib memiliki label." }
                                val metricKey = FeatureMetricKey.fromRaw(bObj.optString("metricKey", ""))
                                    ?: throw IllegalArgumentException("metricKey tidak dikenal pada block $blockId.")
                                val note = InputSanitizer.sanitizeText(bObj.optString("note", ""), maxLength = 120)
                                FeatureBundleBlock.MetricKpi(id = blockId, label = label, metricKey = metricKey, note = note)
                            }

                            "INFO_CARD" -> {
                                val title = InputSanitizer.sanitizeText(bObj.optString("title", ""), maxLength = 80)
                                val body = InputSanitizer.sanitizeText(bObj.optString("body", ""), maxLength = 500, allowNewlines = true)
                                require(title.isNotBlank() && body.isNotBlank()) {
                                    "Block INFO_CARD wajib memiliki title dan body."
                                }
                                val accent = bObj.optString("accent", "PRIMARY").trim().uppercase()
                                    .takeIf { it in setOf("PRIMARY", "SECONDARY", "WARNING", "SUCCESS") } ?: "PRIMARY"
                                FeatureBundleBlock.InfoCard(id = blockId, title = title, body = body, accent = accent)
                            }

                            "CHECKLIST" -> {
                                val title = InputSanitizer.sanitizeText(bObj.optString("title", ""), maxLength = 80)
                                require(title.isNotBlank()) { "Block CHECKLIST wajib memiliki title." }
                                val itemsArr = bObj.optJSONArray("items")
                                    ?: throw IllegalArgumentException("Block CHECKLIST wajib memiliki array items.")
                                require(itemsArr.length() in 1..15) { "Checklist harus memiliki 1..15 item." }
                                val items = (0 until itemsArr.length()).map { idx ->
                                    InputSanitizer.sanitizeText(itemsArr.optString(idx, ""), maxLength = 140).also {
                                        require(it.isNotBlank()) { "Item checklist ke-${idx + 1} kosong." }
                                    }
                                }
                                FeatureBundleBlock.Checklist(id = blockId, title = title, items = items)
                            }

                            "FORMULA_CALCULATOR" -> {
                                val title = InputSanitizer.sanitizeText(bObj.optString("title", ""), maxLength = 80)
                                require(title.isNotBlank()) { "Block FORMULA_CALCULATOR wajib memiliki title." }
                                val desc = InputSanitizer.sanitizeText(bObj.optString("description", ""), maxLength = 180)
                                val inputsArr = bObj.optJSONArray("inputs")
                                    ?: throw IllegalArgumentException("Block FORMULA_CALCULATOR wajib memiliki array inputs.")
                                require(inputsArr.length() in 1..6) { "Jumlah input kalkulator harus 1..6." }
                                val inputs = mutableListOf<FormulaInputDef>()
                                val inputKeys = mutableSetOf<String>()
                                for (j in 0 until inputsArr.length()) {
                                    val inObj = inputsArr.optJSONObject(j)
                                        ?: throw IllegalArgumentException("Input kalkulator ke-${j + 1} tidak valid.")
                                    val varKey = inObj.optString("key", "").trim().lowercase()
                                    require(varKey.matches(Regex("^[a-z][a-z0-9_]{0,23}$"))) {
                                        "Nama variabel input tidak valid: $varKey"
                                    }
                                    require(inputKeys.add(varKey)) { "Variabel input duplikat: $varKey" }
                                    val label = InputSanitizer.sanitizeText(inObj.optString("label", ""), maxLength = 50)
                                    require(label.isNotBlank()) { "Label input $varKey wajib diisi." }
                                    val defVal = inObj.optDouble("defaultValue", 0.0).takeIf { !it.isNaN() && !it.isInfinite() } ?: 0.0
                                    val unitHint = InputSanitizer.sanitizeText(inObj.optString("unitHint", ""), maxLength = 24)
                                    inputs.add(FormulaInputDef(key = varKey, label = label, defaultValue = defVal, unitHint = unitHint))
                                }
                                val expr = bObj.optString("formulaExpression", "").trim()
                                require(SafeFormulaEvaluator.isSafeSyntax(expr, inputKeys)) {
                                    "Ekspresi rumus tidak aman atau memakai variabel yang belum dideklarasikan: $expr"
                                }
                                val resLabel = InputSanitizer.sanitizeText(bObj.optString("resultLabel", "Hasil"), maxLength = 60)
                                val resPrefix = InputSanitizer.sanitizeText(bObj.optString("resultPrefix", "Rp "), maxLength = 16)
                                val resSuffix = InputSanitizer.sanitizeText(bObj.optString("resultSuffix", ""), maxLength = 16)
                                val roundUnit = bObj.optLong("roundingUnit", 0L).takeIf {
                                    it in setOf(0L, 100L, 500L, 1000L, 5000L, 10000L)
                                } ?: 0L
                                FeatureBundleBlock.FormulaCalculator(
                                    id = blockId,
                                    title = title,
                                    description = desc,
                                    inputs = inputs,
                                    formulaExpression = expr,
                                    resultLabel = resLabel.ifBlank { "Hasil" },
                                    resultPrefix = resPrefix,
                                    resultSuffix = resSuffix,
                                    roundingUnit = roundUnit
                                )
                            }

                            "QUICK_ACTION" -> {
                                val label = InputSanitizer.sanitizeText(bObj.optString("label", ""), maxLength = 60)
                                require(label.isNotBlank()) { "Block QUICK_ACTION wajib memiliki label." }
                                val target = FeatureBundleActionTarget.fromRaw(bObj.optString("actionTarget", "CREDITS"))
                                val helper = InputSanitizer.sanitizeText(bObj.optString("helperText", ""), maxLength = 140)
                                FeatureBundleBlock.QuickAction(
                                    id = blockId,
                                    label = label,
                                    actionTarget = target,
                                    helperText = helper
                                )
                            }

                            else -> throw IllegalArgumentException("Tipe block tidak dikenal pada FEATURE_BUNDLE: $blockType")
                        }
                        blocks.add(block)
                    }

                    ModulePayload.FeatureBundle(
                        screenTitle = screenTitle,
                        subtitle = subtitle,
                        badgeText = badgeText.ifBlank { "FITUR BARU" },
                        iconKey = iconKey,
                        entryPoint = entryPoint,
                        blocks = blocks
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
        target: ModuleTargetSpec = ModuleTargetSpec(),
        uninstalled: Boolean = false,
        coverThemes: List<String> = if (feature == BuiltInFeatureModule.FULLSCREEN_COVER) {
            ScreenCoverTheme.entries.map { it.name }
        } else {
            emptyList()
        },
        customCoverThemes: List<CustomCoverThemeSpec> = emptyList(),
        defaultCoverThemeId: String = "",
        customAppearanceThemes: List<CustomAppearanceThemeSpec> = emptyList(),
        defaultAppearanceThemeId: String = ""
    ): String {
        val normTarget = target.normalized()
        val normalizedCoverThemes = if (feature == BuiltInFeatureModule.FULLSCREEN_COVER) {
            coverThemes.mapNotNull { raw ->
                ScreenCoverTheme.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }?.name
            }.distinct()
        } else {
            emptyList()
        }
        val cleanCustomThemes = if (feature == BuiltInFeatureModule.FULLSCREEN_COVER) {
            customCoverThemes.map { it.sanitized() }.distinctBy { it.id }
        } else {
            emptyList()
        }
        val cleanAppearanceThemes = if (feature == BuiltInFeatureModule.APPEARANCE_THEME) {
            customAppearanceThemes.map { it.sanitized() }.distinctBy { it.id.lowercase() }
        } else {
            emptyList()
        }
        val version = when (feature) {
            BuiltInFeatureModule.FULLSCREEN_COVER -> "1.1.0"
            BuiltInFeatureModule.APPEARANCE_THEME -> if (cleanAppearanceThemes.isNotEmpty()) "1.1.0" else "1.0.0"
            else -> "1.0.0"
        }
        return buildCanonicalJson(
            moduleKey = buildFeatureRuleModuleKey(feature, normTarget),
            name = feature.title,
            description = "${feature.description} (${normTarget.summaryLabel()})".take(240),
            category = AppModuleCategory.FEATURE_TOGGLE,
            version = version,
            authorName = "BukuKredit",
            target = normTarget,
            payload = ModulePayload.FeatureToggle(
                feature = feature,
                defaultEnabled = if (uninstalled) false else enabled,
                uninstalled = uninstalled,
                coverThemes = normalizedCoverThemes,
                customCoverThemes = cleanCustomThemes,
                defaultCoverThemeId = if (feature == BuiltInFeatureModule.FULLSCREEN_COVER) defaultCoverThemeId.trim() else "",
                customAppearanceThemes = cleanAppearanceThemes,
                defaultAppearanceThemeId = if (feature == BuiltInFeatureModule.APPEARANCE_THEME) defaultAppearanceThemeId.trim() else ""
            )
        )
    }

    fun resolveActiveCoverThemes(
        forRole: WorkspaceRole,
        forIdentifiers: Set<String>,
        installedModules: List<InstalledWorkspaceModule>,
        catalogModules: List<AppCatalogModule>
    ): List<ScreenCoverTheme> {
        val options = resolveActiveCoverThemeOptions(
            forRole = forRole,
            forIdentifiers = forIdentifiers,
            installedModules = installedModules,
            catalogModules = catalogModules
        )
        return options.mapNotNull { it.builtInTheme }.ifEmpty { ScreenCoverTheme.entries }
    }

    fun resolveActiveCoverThemeOptions(
        forRole: WorkspaceRole,
        forIdentifiers: Set<String>,
        installedModules: List<InstalledWorkspaceModule>,
        catalogModules: List<AppCatalogModule>
    ): List<ResolvedCoverThemeOption> {
        var bestRank = -1
        var bestTime = Long.MIN_VALUE
        var bestBuiltInList: List<ScreenCoverTheme> = emptyList()
        var hasExplicitBuiltInList = false
        val mergedCustomById = linkedMapOf<String, Pair<Pair<Int, Long>, CustomCoverThemeSpec>>()

        fun considerRule(
            rank: Int,
            updatedAtMillis: Long,
            rawThemes: List<String>,
            customSpecs: List<CustomCoverThemeSpec>
        ) {
            if (rawThemes.isNotEmpty()) {
                val resolved = rawThemes.mapNotNull { raw ->
                    ScreenCoverTheme.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
                }.distinct()
                if (resolved.isNotEmpty()) {
                    if (!hasExplicitBuiltInList || rank > bestRank || (rank == bestRank && updatedAtMillis >= bestTime)) {
                        hasExplicitBuiltInList = true
                        bestRank = rank
                        bestTime = updatedAtMillis
                        bestBuiltInList = resolved
                    }
                }
            }
            customSpecs.forEach { rawSpec ->
                val spec = rawSpec.sanitized()
                val existing = mergedCustomById[spec.id]
                if (existing == null ||
                    rank > existing.first.first ||
                    (rank == existing.first.first && updatedAtMillis >= existing.first.second)
                ) {
                    mergedCustomById[spec.id] = (rank to updatedAtMillis) to spec
                }
            }
        }

        val overriddenInstalledCoverKeys = installedModules.mapNotNull { mod ->
            if (mod.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE) return@mapNotNull null
            val parsedToggle = parsePackageJson(mod.packageJson).getOrNull()?.payload
                as? ModulePayload.FeatureToggle ?: return@mapNotNull null
            if (parsedToggle.feature != BuiltInFeatureModule.FULLSCREEN_COVER) return@mapNotNull null
            val spec = mod.targetSpec()
            if (!spec.matchesActor(forRole, forIdentifiers)) return@mapNotNull null
            mod.moduleKey.trim().lowercase().takeIf { it.isNotEmpty() }
        }.toSet()

        installedModules.forEach { mod ->
            if (!mod.enabled || mod.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE) return@forEach
            val parsedToggle = parsePackageJson(mod.packageJson).getOrNull()?.payload
                as? ModulePayload.FeatureToggle ?: return@forEach
            if (parsedToggle.feature != BuiltInFeatureModule.FULLSCREEN_COVER || parsedToggle.uninstalled) return@forEach
            val spec = mod.targetSpec()
            if (!spec.matchesActor(forRole, forIdentifiers)) return@forEach
            val updatedMillis = mod.updatedAt?.toDate()?.time ?: mod.createdAt?.toDate()?.time ?: 0L
            considerRule(spec.specificityRank(), updatedMillis, parsedToggle.coverThemes, parsedToggle.customCoverThemes)
        }

        catalogModules.forEach { cat ->
            if (!cat.active || cat.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE) return@forEach
            if (cat.moduleKey.trim().lowercase() in overriddenInstalledCoverKeys) return@forEach
            val parsedToggle = parsePackageJson(cat.packageJson).getOrNull()?.payload
                as? ModulePayload.FeatureToggle ?: return@forEach
            if (parsedToggle.feature != BuiltInFeatureModule.FULLSCREEN_COVER || parsedToggle.uninstalled) return@forEach
            val spec = cat.targetSpec()
            if (!spec.matchesActor(forRole, forIdentifiers)) return@forEach
            val updatedMillis = cat.updatedAt?.toDate()?.time ?: cat.createdAt?.toDate()?.time ?: 0L
            considerRule(spec.specificityRank(), updatedMillis, parsedToggle.coverThemes, parsedToggle.customCoverThemes)
        }

        val builtIns = if (hasExplicitBuiltInList) bestBuiltInList else ScreenCoverTheme.entries
        val customSpecs = mergedCustomById.values.map { it.second }
        val customByLowerId = customSpecs.associateBy { it.id.lowercase() }
        val consumedCustomIds = mutableSetOf<String>()

        val result = mutableListOf<ResolvedCoverThemeOption>()
        builtIns.forEach { builtIn ->
            val overrideSpec = customByLowerId[builtIn.name.lowercase()]
            if (overrideSpec != null) {
                consumedCustomIds.add(overrideSpec.id.lowercase())
                result.add(ResolvedCoverThemeOption.fromCustom(overrideSpec))
            } else {
                result.add(ResolvedCoverThemeOption.fromBuiltIn(builtIn))
            }
        }

        val extraCustomOptions = customSpecs
            .filterNot { it.id.lowercase() in consumedCustomIds }
            .map { ResolvedCoverThemeOption.fromCustom(it) }

        if (extraCustomOptions.isNotEmpty()) {
            val clockIdx = result.indexOfLast { it.isPureBlackClock && !it.isFromJson }
            if (clockIdx >= 0) {
                result.addAll(clockIdx, extraCustomOptions)
            } else {
                result.addAll(extraCustomOptions)
            }
        }
        return result.ifEmpty { ScreenCoverTheme.entries.map { ResolvedCoverThemeOption.fromBuiltIn(it) } }
    }

    fun resolveActiveAppearanceThemeOptions(
        forRole: WorkspaceRole,
        forIdentifiers: Set<String>,
        installedModules: List<InstalledWorkspaceModule>,
        catalogModules: List<AppCatalogModule>
    ): List<ResolvedAppearanceThemeOption> {
        val builtIns = ResolvedAppearanceThemeOption.builtInDefaults()
        val builtInIds = builtIns.map { it.id.lowercase() }.toSet()
        val builtInLabels = builtIns.map { it.label.trim().lowercase() }.toSet()
        val mergedCustomById = linkedMapOf<String, Pair<Pair<Int, Long>, CustomAppearanceThemeSpec>>()

        fun considerSpecs(rank: Int, updatedAtMillis: Long, specs: List<CustomAppearanceThemeSpec>) {
            specs.forEach { raw ->
                val clean = raw.sanitized()
                val lowId = clean.id.lowercase()
                val lowLabel = clean.label.trim().lowercase()
                if (lowId in builtInIds || lowLabel in builtInLabels) return@forEach
                val existing = mergedCustomById[lowId]
                if (existing == null ||
                    rank > existing.first.first ||
                    (rank == existing.first.first && updatedAtMillis >= existing.first.second)
                ) {
                    mergedCustomById[lowId] = (rank to updatedAtMillis) to clean
                }
            }
        }

        val overriddenInstalledAppearanceKeys = installedModules.mapNotNull { mod ->
            if (mod.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE) return@mapNotNull null
            val parsedToggle = parsePackageJson(mod.packageJson).getOrNull()?.payload
                as? ModulePayload.FeatureToggle ?: return@mapNotNull null
            if (parsedToggle.feature != BuiltInFeatureModule.APPEARANCE_THEME) return@mapNotNull null
            val spec = mod.targetSpec()
            if (!spec.matchesActor(forRole, forIdentifiers)) return@mapNotNull null
            mod.moduleKey.trim().lowercase().takeIf { it.isNotEmpty() }
        }.toSet()

        installedModules.forEach { mod ->
            if (!mod.enabled || mod.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE) return@forEach
            val parsedToggle = parsePackageJson(mod.packageJson).getOrNull()?.payload
                as? ModulePayload.FeatureToggle ?: return@forEach
            if (parsedToggle.feature != BuiltInFeatureModule.APPEARANCE_THEME || parsedToggle.uninstalled) return@forEach
            val spec = mod.targetSpec()
            if (!spec.matchesActor(forRole, forIdentifiers)) return@forEach
            val updatedMillis = mod.updatedAt?.toDate()?.time ?: mod.createdAt?.toDate()?.time ?: 0L
            considerSpecs(spec.specificityRank(), updatedMillis, parsedToggle.customAppearanceThemes)
        }

        catalogModules.forEach { cat ->
            if (!cat.active || cat.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE) return@forEach
            if (cat.moduleKey.trim().lowercase() in overriddenInstalledAppearanceKeys) return@forEach
            val parsedToggle = parsePackageJson(cat.packageJson).getOrNull()?.payload
                as? ModulePayload.FeatureToggle ?: return@forEach
            if (parsedToggle.feature != BuiltInFeatureModule.APPEARANCE_THEME || parsedToggle.uninstalled) return@forEach
            val spec = cat.targetSpec()
            if (!spec.matchesActor(forRole, forIdentifiers)) return@forEach
            val updatedMillis = cat.updatedAt?.toDate()?.time ?: cat.createdAt?.toDate()?.time ?: 0L
            considerSpecs(spec.specificityRank(), updatedMillis, parsedToggle.customAppearanceThemes)
        }

        val seenLabels = builtInLabels.toMutableSet()
        val extraCustom = mergedCustomById.values
            .map { it.second }
            .filter { spec -> seenLabels.add(spec.label.trim().lowercase()) }
            .map { ResolvedAppearanceThemeOption.fromCustom(it) }

        return builtIns + extraCustom
    }

    fun resolveFeatureMetadataOverride(
        feature: BuiltInFeatureModule,
        forRole: WorkspaceRole,
        forIdentifiers: Set<String>,
        installedModules: List<InstalledWorkspaceModule>,
        catalogModules: List<AppCatalogModule>
    ): FeatureMetadataOverride? {
        var bestRank = -1
        var bestTime = Long.MIN_VALUE
        var bestMeta: FeatureMetadataOverride? = null

        fun consider(rank: Int, updatedAtMillis: Long, meta: FeatureMetadataOverride) {
            if (bestMeta == null || rank > bestRank || (rank == bestRank && updatedAtMillis >= bestTime)) {
                bestRank = rank
                bestTime = updatedAtMillis
                bestMeta = meta
            }
        }

        installedModules.forEach { mod ->
            if (mod.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE) return@forEach
            val parsed = parsePackageJson(mod.packageJson).getOrNull() ?: return@forEach
            val toggle = parsed.payload as? ModulePayload.FeatureToggle ?: return@forEach
            if (toggle.feature != feature) return@forEach
            val spec = mod.targetSpec()
            if (!spec.matchesActor(forRole, forIdentifiers)) return@forEach
            val updatedMillis = mod.updatedAt?.toDate()?.time ?: mod.createdAt?.toDate()?.time ?: 0L
            consider(
                spec.specificityRank(),
                updatedMillis,
                FeatureMetadataOverride(
                    name = parsed.name,
                    description = parsed.description,
                    version = parsed.version,
                    customThemesCount = toggle.customCoverThemes.size + toggle.customAppearanceThemes.size
                )
            )
        }

        catalogModules.forEach { cat ->
            if (!cat.active || cat.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE) return@forEach
            val parsed = parsePackageJson(cat.packageJson).getOrNull() ?: return@forEach
            val toggle = parsed.payload as? ModulePayload.FeatureToggle ?: return@forEach
            if (toggle.feature != feature) return@forEach
            val spec = cat.targetSpec()
            if (!spec.matchesActor(forRole, forIdentifiers)) return@forEach
            val updatedMillis = cat.updatedAt?.toDate()?.time ?: cat.createdAt?.toDate()?.time ?: 0L
            consider(
                spec.specificityRank(),
                updatedMillis,
                FeatureMetadataOverride(
                    name = parsed.name,
                    description = parsed.description,
                    version = parsed.version,
                    customThemesCount = toggle.customCoverThemes.size + toggle.customAppearanceThemes.size
                )
            )
        }

        return bestMeta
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
                feature = BuiltInFeatureModule.FULLSCREEN_COVER,
                enabled = true,
                customCoverThemes = listOf(
                    CustomCoverThemeSpec(
                        id = "kembang_api_spesial",
                        label = "Kembang Api Spesial JSON",
                        subtitle = "Ledakan kembang api malam warna-warni (ditambah via JSON tanpa update APK)",
                        renderer = CoverAnimationRenderer.FIREWORKS,
                        backgroundStartHex = 0xFF020617,
                        backgroundEndHex = 0xFF1E1B4B,
                        primaryHex = 0xFFF43F5E,
                        secondaryHex = 0xFFFBBF24,
                        accentHex = 0xFF38BDF8,
                        density = 1.1f,
                        speedMultiplier = 1.0f,
                        badge = "JSON"
                    )
                )
            )

            AppModuleCategory.BEHAVIOR_HOTFIX -> buildCanonicalJson(
                moduleKey = "patch_validasi_dan_pembulatan_v1",
                name = "Patch Validasi DP & Pembulatan Rp 500",
                description = "Perbaikan perilaku langsung via JSON: pembulatan cicilan ke Rp 500, syarat DP min 10%, dan banner info operasional.",
                category = category,
                version = "1.0.1",
                authorName = "BukuKredit Hotfix",
                target = ModuleTargetSpec(),
                payload = ModulePayload.BehaviorHotfix(
                    priority = 200,
                    minAppVersionCode = 1,
                    maxAppVersionCode = 0,
                    patchNotes = "Memperbaiki pembulatan cicilan ke kelipatan Rp 500 dan menambah pengingat SOP.",
                    uiTextOverrides = mapOf(
                        "dashboard_receivables_title" to "Total Piutang Aktif (Terkini)"
                    ),
                    featureForcedStates = emptyMap(),
                    validationRules = HotfixValidationRules(
                        minDownPaymentPercent = 10.0,
                        maxTenor = 36,
                        requireCustomerPhone = true
                    ),
                    calculatorOverrides = HotfixCalculatorOverrides(
                        roundingUnit = 500L,
                        lateFeePercentPerDay = 0.5,
                        gracePeriodDays = 3
                    ),
                    announcementBanner = HotfixBanner(
                        title = "Patch Operasional Aktif",
                        message = "Pembulatan cicilan diperbarui ke kelipatan Rp 500 dan DP minimal 10% berlaku otomatis.",
                        severity = HotfixBannerSeverity.INFO,
                        dismissible = true
                    )
                )
            )

            AppModuleCategory.FEATURE_BUNDLE -> buildCanonicalJson(
                moduleKey = "fitur_simulasi_komisi_kolektor",
                name = "Simulasi Komisi & Target Kolektor",
                description = "Fitur baru dinamis via JSON: pantau KPI live, checklist harian, dan kalkulator komisi kolektor tanpa update APK.",
                category = category,
                version = "1.0.0",
                authorName = "BukuKredit Studio",
                target = ModuleTargetSpec(),
                payload = ModulePayload.FeatureBundle(
                    screenTitle = "Komisi & Target Kolektor",
                    subtitle = "Hitung estimasi komisi penagihan dan pantau progres operasional harian",
                    badgeText = "FITUR JSON",
                    iconKey = "CALCULATOR",
                    entryPoint = FeatureBundleEntryPoint.BOTH,
                    blocks = listOf(
                        FeatureBundleBlock.MetricKpi(
                            id = "kpi_today_inflow",
                            label = "Pemasukan Hari Ini",
                            metricKey = FeatureMetricKey.TODAY_INFLOW,
                            note = "Terhubung otomatis ke buku kas live"
                        ),
                        FeatureBundleBlock.MetricKpi(
                            id = "kpi_overdue",
                            label = "Kontrak Terlambat",
                            metricKey = FeatureMetricKey.OVERDUE_COUNT,
                            note = "Prioritas kunjungan penagihan"
                        ),
                        FeatureBundleBlock.FormulaCalculator(
                            id = "calc_komisi",
                            title = "Kalkulator Komisi Penagihan",
                            description = "Hitung estimasi insentif dari total tagihan tertagih.",
                            inputs = listOf(
                                FormulaInputDef("tertagih", "Total Tertagih (Rp)", 1500000.0, "Rp"),
                                FormulaInputDef("persen", "Persentase Komisi (%)", 2.5, "%"),
                                FormulaInputDef("bonus", "Bonus Target (Rp)", 25000.0, "Rp")
                            ),
                            formulaExpression = "(tertagih * persen / 100) + bonus",
                            resultLabel = "Estimasi Komisi Diterima",
                            resultPrefix = "Rp ",
                            resultSuffix = "",
                            roundingUnit = 500L
                        ),
                        FeatureBundleBlock.Checklist(
                            id = "cek_harian",
                            title = "Checklist Penutupan Harian",
                            items = listOf(
                                "Cocokkan uang tunai dengan Pemasukan Hari Ini",
                                "Kirim pengingat WA ke kontrak jatuh tempo",
                                "Ajukan Setoran Harian sebelum pukul 17.00"
                            )
                        ),
                        FeatureBundleBlock.QuickAction(
                            id = "aksi_setoran",
                            label = "Buka Setoran Harian",
                            actionTarget = FeatureBundleActionTarget.REMITTANCE,
                            helperText = "Langsung setor hasil penagihan ke Super User"
                        )
                    )
                )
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
                if (payload.uninstalled) {
                    payloadObj.put("uninstalled", true)
                }
                if (payload.feature == BuiltInFeatureModule.FULLSCREEN_COVER && payload.coverThemes.isNotEmpty()) {
                    payloadObj.put("coverThemes", JSONArray().apply {
                        payload.coverThemes.forEach { put(it) }
                    })
                }
                if (payload.feature == BuiltInFeatureModule.FULLSCREEN_COVER && payload.customCoverThemes.isNotEmpty()) {
                    payloadObj.put("customThemes", JSONArray().apply {
                        payload.customCoverThemes.forEach { spec ->
                            val clean = spec.sanitized()
                            put(
                                JSONObject().apply {
                                    put("id", clean.id)
                                    put("label", clean.label)
                                    put("subtitle", clean.subtitle)
                                    put("renderer", clean.renderer.name)
                                    put("backgroundStartHex", CustomCoverThemeSpec.formatHexColor(clean.backgroundStartHex))
                                    put("backgroundEndHex", CustomCoverThemeSpec.formatHexColor(clean.backgroundEndHex))
                                    put("primaryHex", CustomCoverThemeSpec.formatHexColor(clean.primaryHex))
                                    put("secondaryHex", CustomCoverThemeSpec.formatHexColor(clean.secondaryHex))
                                    put("accentHex", CustomCoverThemeSpec.formatHexColor(clean.accentHex))
                                    put("density", clean.density.toDouble())
                                    put("speedMultiplier", clean.speedMultiplier.toDouble())
                                    if (clean.symbols.isNotEmpty()) {
                                        put("symbols", JSONArray().apply { clean.symbols.forEach { put(it) } })
                                    }
                                    if (clean.marqueeText.isNotBlank()) {
                                        put("marqueeText", clean.marqueeText)
                                    }
                                    put("badge", clean.badge)
                                    if (clean.isPureBlackClock) {
                                        put("isPureBlackClock", true)
                                    }
                                }
                            )
                        }
                    })
                }
                if (payload.feature == BuiltInFeatureModule.FULLSCREEN_COVER && payload.defaultCoverThemeId.isNotBlank()) {
                    payloadObj.put("defaultThemeId", payload.defaultCoverThemeId)
                }
                if (payload.feature == BuiltInFeatureModule.APPEARANCE_THEME && payload.customAppearanceThemes.isNotEmpty()) {
                    payloadObj.put("customThemes", JSONArray().apply {
                        payload.customAppearanceThemes.forEach { spec ->
                            val clean = spec.sanitized()
                            put(
                                JSONObject().apply {
                                    put("id", clean.id)
                                    put("label", clean.label)
                                    put("subtitle", clean.subtitle)
                                    put("kind", clean.kind.name)
                                    put("isDark", clean.isDark)
                                    put("primaryHex", CustomAppearanceThemeSpec.formatHexColor(clean.primaryHex))
                                    put("secondaryHex", CustomAppearanceThemeSpec.formatHexColor(clean.secondaryHex))
                                    put("tertiaryHex", CustomAppearanceThemeSpec.formatHexColor(clean.tertiaryHex))
                                    put("backgroundHex", CustomAppearanceThemeSpec.formatHexColor(clean.backgroundHex))
                                    put("surfaceHex", CustomAppearanceThemeSpec.formatHexColor(clean.surfaceHex))
                                    if (clean.kind == AppearanceThemeKind.GLASS) {
                                        put("glassMaterialStyle", clean.glassMaterialStyle.name)
                                        put("backdropStyle", clean.backdropStyle.name)
                                        put("blurRadiusDp", clean.blurRadiusDp.toDouble())
                                        put("glassSurfaceAlpha", clean.glassSurfaceAlpha.toDouble())
                                        put("glassBorderAlpha", clean.glassBorderAlpha.toDouble())
                                    }
                                    put("cornerStyle", clean.cornerStyle.name)
                                    put("floatingShape", clean.floatingShape.name)
                                    put("topBoundaryShape", clean.topBoundaryShape.name)
                                    put("badge", clean.badge)
                                }
                            )
                        }
                    })
                }
                if (payload.feature == BuiltInFeatureModule.APPEARANCE_THEME && payload.defaultAppearanceThemeId.isNotBlank()) {
                    payloadObj.put("defaultThemeId", payload.defaultAppearanceThemeId)
                }
            }

            is ModulePayload.BehaviorHotfix -> {
                payloadObj.put("priority", payload.priority)
                payloadObj.put("minAppVersionCode", payload.minAppVersionCode)
                payloadObj.put("maxAppVersionCode", payload.maxAppVersionCode)
                if (payload.patchNotes.isNotBlank()) {
                    payloadObj.put("patchNotes", payload.patchNotes)
                }
                if (payload.uiTextOverrides.isNotEmpty()) {
                    payloadObj.put("uiTextOverrides", JSONObject().apply {
                        payload.uiTextOverrides.forEach { (k, v) -> put(k, v) }
                    })
                }
                if (payload.featureForcedStates.isNotEmpty()) {
                    payloadObj.put("featureForcedStates", JSONObject().apply {
                        payload.featureForcedStates.forEach { (k, v) -> put(k, v) }
                    })
                }
                val vr = payload.validationRules
                if (vr != HotfixValidationRules()) {
                    payloadObj.put("validationRules", JSONObject().apply {
                        vr.minDownPaymentPercent?.let { put("minDownPaymentPercent", it) }
                        vr.maxTenor?.let { put("maxTenor", it) }
                        vr.maxCreditAmount?.let { put("maxCreditAmount", it) }
                        vr.requireCustomerPhone?.let { put("requireCustomerPhone", it) }
                        vr.requireCustomerKtp?.let { put("requireCustomerKtp", it) }
                        vr.minPasswordLength?.let { put("minPasswordLength", it) }
                    })
                }
                val co = payload.calculatorOverrides
                if (co != HotfixCalculatorOverrides()) {
                    payloadObj.put("calculatorOverrides", JSONObject().apply {
                        co.roundingUnit?.let { put("roundingUnit", it) }
                        co.lateFeePercentPerDay?.let { put("lateFeePercentPerDay", it) }
                        co.gracePeriodDays?.let { put("gracePeriodDays", it) }
                    })
                }
                payload.announcementBanner?.let { banner ->
                    payloadObj.put("announcementBanner", JSONObject().apply {
                        put("title", banner.title)
                        put("message", banner.message)
                        put("severity", banner.severity.name)
                        put("dismissible", banner.dismissible)
                    })
                }
            }

            is ModulePayload.FeatureBundle -> {
                payloadObj.put("screenTitle", payload.screenTitle)
                payloadObj.put("subtitle", payload.subtitle)
                payloadObj.put("badgeText", payload.badgeText)
                payloadObj.put("iconKey", payload.iconKey)
                payloadObj.put("entryPoint", payload.entryPoint.name)
                val blocksArr = JSONArray()
                payload.blocks.forEach { block ->
                    val bObj = JSONObject()
                    bObj.put("id", block.id)
                    when (block) {
                        is FeatureBundleBlock.MetricKpi -> {
                            bObj.put("type", "METRIC_KPI")
                            bObj.put("label", block.label)
                            bObj.put("metricKey", block.metricKey.name)
                            if (block.note.isNotBlank()) bObj.put("note", block.note)
                        }

                        is FeatureBundleBlock.InfoCard -> {
                            bObj.put("type", "INFO_CARD")
                            bObj.put("title", block.title)
                            bObj.put("body", block.body)
                            bObj.put("accent", block.accent)
                        }

                        is FeatureBundleBlock.Checklist -> {
                            bObj.put("type", "CHECKLIST")
                            bObj.put("title", block.title)
                            bObj.put("items", JSONArray().apply { block.items.forEach { put(it) } })
                        }

                        is FeatureBundleBlock.FormulaCalculator -> {
                            bObj.put("type", "FORMULA_CALCULATOR")
                            bObj.put("title", block.title)
                            if (block.description.isNotBlank()) bObj.put("description", block.description)
                            bObj.put("inputs", JSONArray().apply {
                                block.inputs.forEach { inp ->
                                    put(JSONObject().apply {
                                        put("key", inp.key)
                                        put("label", inp.label)
                                        put("defaultValue", inp.defaultValue)
                                        if (inp.unitHint.isNotBlank()) put("unitHint", inp.unitHint)
                                    })
                                }
                            })
                            bObj.put("formulaExpression", block.formulaExpression)
                            bObj.put("resultLabel", block.resultLabel)
                            bObj.put("resultPrefix", block.resultPrefix)
                            bObj.put("resultSuffix", block.resultSuffix)
                            bObj.put("roundingUnit", block.roundingUnit)
                        }

                        is FeatureBundleBlock.QuickAction -> {
                            bObj.put("type", "QUICK_ACTION")
                            bObj.put("label", block.label)
                            bObj.put("actionTarget", block.actionTarget.name)
                            if (block.helperText.isNotBlank()) bObj.put("helperText", block.helperText)
                        }
                    }
                    blocksArr.put(bObj)
                }
                payloadObj.put("blocks", blocksArr)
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
