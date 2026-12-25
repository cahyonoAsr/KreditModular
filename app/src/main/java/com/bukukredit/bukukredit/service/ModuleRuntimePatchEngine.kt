package com.bukukredit.bukukredit.service

import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Play-compliant declarative runtime patch & formula interpreter.
 * Zero dynamic code loading (.dex/.jar/.so) — strictly evaluates sanitized JSON data & arithmetic expressions.
 */
data class ResolvedHotfixBanner(
    val moduleKey: String,
    val title: String,
    val message: String,
    val severity: ModulePackageCodec.HotfixBannerSeverity,
    val dismissible: Boolean
)

data class EffectiveRuntimeHotfix(
    val appliedHotfixKeys: List<String> = emptyList(),
    val uiTextOverrides: Map<String, String> = emptyMap(),
    val featureForcedStates: Map<BuiltInFeatureModule, Boolean> = emptyMap(),
    val minDownPaymentPercent: Double? = null,
    val maxTenor: Int? = null,
    val maxCreditAmount: Long? = null,
    val requireCustomerPhone: Boolean = false,
    val requireCustomerKtp: Boolean = false,
    val minPasswordLength: Int = 6,
    val calculatorRoundingUnit: Long? = null,
    val lateFeePercentPerDay: Double? = null,
    val gracePeriodDays: Int? = null,
    val announcementBanners: List<ResolvedHotfixBanner> = emptyList()
) {
    val hasActivePatches: Boolean
        get() = appliedHotfixKeys.isNotEmpty()

    fun resolveText(key: String, defaultValue: String): String {
        val override = uiTextOverrides[key]
        return if (!override.isNullOrBlank()) override else defaultValue
    }

    fun applyCalculatorRounding(rawAmount: Double, defaultRoundToThousand: Boolean): Long {
        if (rawAmount.isNaN() || rawAmount.isInfinite() || rawAmount <= 0.0) return 0L
        val unit = calculatorRoundingUnit
        return when {
            unit != null && unit > 0L -> (ceil(rawAmount / unit.toDouble()).toLong()) * unit
            unit == 0L -> rawAmount.roundToLong()
            defaultRoundToThousand -> (ceil(rawAmount / 1000.0).toLong()) * 1000L
            else -> rawAmount.roundToLong()
        }
    }

    fun validateCreditDraft(
        totalAmount: Long,
        downPayment: Long,
        tenor: Int,
        customerPhone: String,
        customerKtp: String
    ): List<String> {
        val errors = mutableListOf<String>()
        maxCreditAmount?.let { maxAmt ->
            if (totalAmount > maxAmt) {
                errors.add("Nominal kontrak melebihi batas hotfix Rp ${formatNumberId(maxAmt)}.")
            }
        }
        minDownPaymentPercent?.let { minDpPct ->
            if (totalAmount > 0L && minDpPct > 0.0) {
                val actualPct = (downPayment.toDouble() / totalAmount.toDouble()) * 100.0
                if (actualPct + 1e-6 < minDpPct) {
                    val requiredRp = ceil(totalAmount * (minDpPct / 100.0)).toLong()
                    errors.add("DP minimal sesuai kebijakan patch adalah ${trimDecimal(minDpPct)}% (Rp ${formatNumberId(requiredRp)}).")
                }
            }
        }
        maxTenor?.let { maxT ->
            if (tenor > maxT) {
                errors.add("Tenor maksimal sesuai kebijakan patch adalah $maxT kali angsuran.")
            }
        }
        if (requireCustomerPhone && customerPhone.trim().length < 8) {
            errors.add("Nomor HP/WhatsApp pelanggan wajib diisi (minimal 8 digit).")
        }
        if (requireCustomerKtp && customerKtp.trim().length < 12) {
            errors.add("NIK / nomor identitas pelanggan wajib diisi sesuai kebijakan patch.")
        }
        return errors
    }

    companion object {
        private fun formatNumberId(value: Long): String {
            return NumberFormat.getNumberInstance(Locale("in", "ID")).format(value)
        }

        private fun trimDecimal(v: Double): String {
            return if (floor(v) == v) v.toLong().toString() else String.format(Locale.US, "%.1f", v)
        }
    }
}

object ModuleRuntimePatchEngine {

    /**
     * Merges all active BEHAVIOR_HOTFIX modules matching [appVersionCode].
     * Higher specificityRank (BY_ACCOUNT > BY_ROLE > ALL), then higher priority, then newer updatedAt wins.
     */
    fun resolveEffectiveHotfix(
        activeCustomModules: List<InstalledWorkspaceModule>,
        appVersionCode: Int
    ): EffectiveRuntimeHotfix {
        val candidates = activeCustomModules.mapNotNull { mod ->
            if (!mod.enabled || mod.categoryEnum() != AppModuleCategory.BEHAVIOR_HOTFIX) return@mapNotNull null
            val payload = ModulePackageCodec.parsePackageJson(mod.packageJson).getOrNull()?.payload
                as? ModulePackageCodec.ModulePayload.BehaviorHotfix ?: return@mapNotNull null
            val matchesMin = payload.minAppVersionCode <= 0 || appVersionCode >= payload.minAppVersionCode
            val matchesMax = payload.maxAppVersionCode <= 0 || appVersionCode <= payload.maxAppVersionCode
            if (!matchesMin || !matchesMax) return@mapNotNull null
            val updatedMillis = mod.updatedAt?.toDate()?.time ?: mod.createdAt?.toDate()?.time ?: 0L
            Triple(mod, payload, updatedMillis)
        }.sortedWith(
            compareBy<Triple<InstalledWorkspaceModule, ModulePackageCodec.ModulePayload.BehaviorHotfix, Long>> {
                it.first.targetSpec().specificityRank()
            }.thenBy { it.second.priority }
                .thenBy { it.third }
                .thenBy { it.first.moduleKey }
        )

        if (candidates.isEmpty()) return EffectiveRuntimeHotfix()

        val appliedKeys = mutableListOf<String>()
        val mergedTexts = linkedMapOf<String, String>()
        val mergedFeatures = linkedMapOf<BuiltInFeatureModule, Boolean>()
        var minDpPercent: Double? = null
        var maxTenor: Int? = null
        var maxCredit: Long? = null
        var requirePhone = false
        var requireKtp = false
        var minPassLen = 6
        var roundingUnit: Long? = null
        var lateFeePercent: Double? = null
        var graceDays: Int? = null
        val banners = mutableListOf<ResolvedHotfixBanner>()

        candidates.forEach { (mod, hotfix, _) ->
            val key = mod.moduleKey.ifBlank { mod.id }
            appliedKeys.add(key)
            mergedTexts.putAll(hotfix.uiTextOverrides)
            hotfix.featureForcedStates.forEach { (featKey, forcedVal) ->
                BuiltInFeatureModule.fromKey(featKey)?.let { feat ->
                    mergedFeatures[feat] = forcedVal
                }
            }
            hotfix.validationRules.minDownPaymentPercent?.let { minDpPercent = it }
            hotfix.validationRules.maxTenor?.let { maxTenor = it }
            hotfix.validationRules.maxCreditAmount?.let { maxCredit = it }
            hotfix.validationRules.requireCustomerPhone?.let { requirePhone = it }
            hotfix.validationRules.requireCustomerKtp?.let { requireKtp = it }
            hotfix.validationRules.minPasswordLength?.let { minPassLen = it }

            hotfix.calculatorOverrides.roundingUnit?.let { roundingUnit = it }
            hotfix.calculatorOverrides.lateFeePercentPerDay?.let { lateFeePercent = it }
            hotfix.calculatorOverrides.gracePeriodDays?.let { graceDays = it }

            hotfix.announcementBanner?.let { banner ->
                banners.add(
                    ResolvedHotfixBanner(
                        moduleKey = key,
                        title = banner.title,
                        message = banner.message,
                        severity = banner.severity,
                        dismissible = banner.dismissible
                    )
                )
            }
        }

        val severityOrder = mapOf(
            ModulePackageCodec.HotfixBannerSeverity.CRITICAL to 0,
            ModulePackageCodec.HotfixBannerSeverity.WARNING to 1,
            ModulePackageCodec.HotfixBannerSeverity.INFO to 2
        )

        return EffectiveRuntimeHotfix(
            appliedHotfixKeys = appliedKeys,
            uiTextOverrides = mergedTexts,
            featureForcedStates = mergedFeatures,
            minDownPaymentPercent = minDpPercent,
            maxTenor = maxTenor,
            maxCreditAmount = maxCredit,
            requireCustomerPhone = requirePhone,
            requireCustomerKtp = requireKtp,
            minPasswordLength = minPassLen,
            calculatorRoundingUnit = roundingUnit,
            lateFeePercentPerDay = lateFeePercent,
            gracePeriodDays = graceDays,
            announcementBanners = banners.sortedBy { severityOrder[it.severity] ?: 3 }
        )
    }

    fun resolveLiveMetricValue(
        metricKey: ModulePackageCodec.FeatureMetricKey,
        data: LedgerWorkspaceData
    ): String {
        val nf = NumberFormat.getNumberInstance(Locale("in", "ID"))
        return when (metricKey) {
            ModulePackageCodec.FeatureMetricKey.TOTAL_RECEIVABLES ->
                "Rp ${nf.format(data.totalOutstandingReceivables)}"
            ModulePackageCodec.FeatureMetricKey.ACTIVE_CREDITS ->
                "${data.activeCreditsCount} kontrak"
            ModulePackageCodec.FeatureMetricKey.OVERDUE_COUNT ->
                "${data.overdueCount} terlambat"
            ModulePackageCodec.FeatureMetricKey.TODAY_INFLOW ->
                "Rp ${nf.format(data.todayInflow)}"
            ModulePackageCodec.FeatureMetricKey.TODAY_OUTFLOW ->
                "Rp ${nf.format(data.todayOutflow)}"
            ModulePackageCodec.FeatureMetricKey.MONTH_NET ->
                "Rp ${nf.format(data.monthInflow - data.monthOutflow)}"
            ModulePackageCodec.FeatureMetricKey.CUSTOMERS_COUNT ->
                "${data.customers.size} orang"
            ModulePackageCodec.FeatureMetricKey.PAID_OFF_COUNT ->
                "${data.paidOffCreditsCount} lunas"
            ModulePackageCodec.FeatureMetricKey.PENDING_REMITTANCES ->
                "${data.pendingRemittancesCount} menunggu"
            ModulePackageCodec.FeatureMetricKey.BAD_DEBT_COUNT ->
                "${data.totalBadDebtBadgeCount} tercatat"
        }
    }
}

/**
 * Pure Kotlin recursive-descent arithmetic evaluator for declarative JSON FORMULA_CALCULATOR blocks.
 * Supports only +, -, *, /, unary +/-, parentheses, numeric literals, and declared variable names.
 * Zero reflection, zero eval, zero DCL.
 */
object SafeFormulaEvaluator {
    private const val MAX_EXPRESSION_LENGTH = 160
    private const val MAX_PAREN_DEPTH = 16
    private val ALLOWED_CHARS_REGEX = Regex("^[0-9a-zA-Z_+\\-*/().\\s]+$")
    private val FORBIDDEN_SUBSTRINGS = listOf(".dex", ".jar", ".so", "class", "runtime", "script", "eval", "exec")

    fun isSafeSyntax(expression: String, declaredVariables: Set<String>): Boolean {
        val trimmed = expression.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_EXPRESSION_LENGTH) return false
        if (!ALLOWED_CHARS_REGEX.matches(trimmed)) return false
        val lower = trimmed.lowercase()
        if (FORBIDDEN_SUBSTRINGS.any { lower.contains(it) }) return false
        val sampleVars = declaredVariables.associate { it.lowercase() to 10.0 }
        val result = evaluate(trimmed, sampleVars, allowDivideByZeroCheckOnly = true)
        return result.isSuccess
    }

    fun evaluate(
        expression: String,
        variables: Map<String, Double>,
        roundingUnit: Long = 0L,
        allowDivideByZeroCheckOnly: Boolean = false
    ): Result<Double> {
        return runCatching {
            val trimmed = expression.trim()
            require(trimmed.isNotEmpty() && trimmed.length <= MAX_EXPRESSION_LENGTH) {
                "Ekspresi rumus kosong atau terlalu panjang."
            }
            require(ALLOWED_CHARS_REGEX.matches(trimmed)) {
                "Karakter tidak diizinkan pada rumus."
            }
            val lowerVars = variables.entries.associate { (k, v) -> k.trim().lowercase() to v }
            val parser = Parser(trimmed, lowerVars, allowDivideByZeroCheckOnly)
            val raw = parser.parseExpression()
            parser.ensureFinished()
            require(!raw.isNaN() && !raw.isInfinite()) {
                "Hasil perhitungan tidak terdefinisi (pembagian nol atau overflow)."
            }
            if (roundingUnit > 0L) {
                (ceil(raw / roundingUnit.toDouble()).toLong() * roundingUnit).toDouble()
            } else {
                raw
            }
        }
    }

    private class Parser(
        private val input: String,
        private val variables: Map<String, Double>,
        private val allowDivideByZeroCheckOnly: Boolean
    ) {
        private var pos = 0
        private var depth = 0

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        private fun peek(): Char? {
            skipWhitespace()
            return if (pos < input.length) input[pos] else null
        }

        fun ensureFinished() {
            skipWhitespace()
            require(pos == input.length) { "Token tidak terduga pada posisi $pos: '${input.substring(pos)}'" }
        }

        fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                when (peek()) {
                    '+' -> {
                        pos++
                        left += parseTerm()
                    }
                    '-' -> {
                        pos++
                        left -= parseTerm()
                    }
                    else -> return left
                }
            }
        }

        private fun parseTerm(): Double {
            var left = parseUnary()
            while (true) {
                when (peek()) {
                    '*' -> {
                        pos++
                        left *= parseUnary()
                    }
                    '/' -> {
                        pos++
                        val right = parseUnary()
                        if (right == 0.0) {
                            if (allowDivideByZeroCheckOnly) {
                                left = 0.0
                            } else {
                                throw ArithmeticException("Pembagian dengan nol tidak diizinkan.")
                            }
                        } else {
                            left /= right
                        }
                    }
                    else -> return left
                }
            }
        }

        private fun parseUnary(): Double {
            return when (peek()) {
                '+' -> {
                    pos++
                    parseUnary()
                }
                '-' -> {
                    pos++
                    -parseUnary()
                }
                else -> parsePrimary()
            }
        }

        private fun parsePrimary(): Double {
            val ch = peek() ?: throw IllegalArgumentException("Akhir ekspresi tidak terduga.")
            return when {
                ch == '(' -> {
                    depth++
                    require(depth <= MAX_PAREN_DEPTH) { "Tanda kurung terlalu dalam." }
                    pos++
                    val value = parseExpression()
                    require(peek() == ')') { "Kurung tutup ')' hilang." }
                    pos++
                    depth--
                    value
                }
                ch.isDigit() || ch == '.' -> parseNumber()
                ch.isLetter() || ch == '_' -> parseVariable()
                else -> throw IllegalArgumentException("Karakter tidak valid: '$ch'")
            }
        }

        private fun parseNumber(): Double {
            skipWhitespace()
            val start = pos
            var seenDot = false
            while (pos < input.length) {
                val c = input[pos]
                if (c.isDigit()) {
                    pos++
                } else if (c == '.' && !seenDot) {
                    seenDot = true
                    pos++
                } else {
                    break
                }
            }
            val token = input.substring(start, pos)
            return token.toDoubleOrNull() ?: throw IllegalArgumentException("Angka tidak valid: '$token'")
        }

        private fun parseVariable(): Double {
            skipWhitespace()
            val start = pos
            while (pos < input.length && (input[pos].isLetterOrDigit() || input[pos] == '_')) {
                pos++
            }
            val name = input.substring(start, pos).lowercase()
            return variables[name]
                ?: throw IllegalArgumentException("Variabel '$name' belum dideklarasikan di inputs.")
        }
    }
}
