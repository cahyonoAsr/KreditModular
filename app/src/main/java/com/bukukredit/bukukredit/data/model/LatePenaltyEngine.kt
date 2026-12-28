package com.bukukredit.bukukredit.data.model

import com.bukukredit.bukukredit.data.preferences.CalculatorRatePreferences
import kotlin.math.ceil
import kotlin.math.round

/**
 * Result of calculating recurring automatic late penalty accrual for a contract that
 * has not been paid off past its final due date (`effectiveFinalDueDateMillis()`).
 *
 * The rate follows `CalculatorRatePreferences` matched to `credit.frequencyEnum()`:
 * - DAILY   -> `dailyPercentPerDay` per 1 day past final due date
 * - WEEKLY  -> `weeklyPercentPer7Days` per 7 days (1 week) past final due date
 * - MONTHLY -> `monthlyPercentPer30Days` per 30 days (1 month) past final due date
 */
data class LatePenaltyCalculation(
    val frequency: InstallmentFrequency,
    val ratePercent: Double,
    val penaltyPercent: Long,
    val periodsAdded: Long,
    val totalPeriodsApplied: Long,
    val baseUnpaidBalance: Long,
    val addedPenaltyAmount: Long,
    val newCumulativePenaltyAmount: Long,
    val newRemainingBalance: Long,
    val newPrincipalFinanced: Long,
    val newTotalPrice: Long,
    val newTotalInstallments: Long,
    val newInstallmentAmount: Long,
    val finalDueDateMillis: Long,
    val appliedAtMillis: Long
) {
    /** Convenience alias for the newly added penalty Rupiah in this evaluation. */
    val penaltyAmount: Long get() = addedPenaltyAmount
}

/**
 * Pure, deterministic engine for recurring automatic late penalties aligned with
 * the Credit Calculator interest rate settings (Harian / Mingguan / Bulanan).
 *
 * Rules:
 * 1. Triggers strictly AFTER the final due date day ends (`nowMillis > endOfDayMillis(finalDueDateMillis)`).
 * 2. Applies ONLY to active (`CreditStatus.ACTIVE`) contracts with `remainingBalance > 0L`
 *    and `latePenaltyEnabled == true`.
 * 3. Rate source follows `CalculatorRatePreferences` matching contract frequency:
 *    - DAILY   -> `dailyPercentPerDay` (accrues every 1 day past final due date)
 *    - WEEKLY  -> `weeklyPercentPer7Days` (accrues every 7 days / 1 week past final due date)
 *    - MONTHLY -> `monthlyPercentPer30Days` (accrues every 30 days / 1 month past final due date)
 * 4. Period-by-period recurring accrual:
 *    - Day +1 past final due date -> Period 1 applied.
 *    - For DAILY: Day +2 -> Period 2 added, Day +3 -> Period 3 added, etc.
 *    - For WEEKLY: Day +8 (past another 1 week) -> Period 2 added, Day +15 -> Period 3 added, etc.
 *    - For MONTHLY: Day +31 (past another 1 month / 30 days) -> Period 2 added, Day +61 -> Period 3 added, etc.
 * 5. Strictly idempotent within the same overdue period (`deltaPeriods == 0` -> returns `null`).
 * 6. Catch-up safe & path-independent: if multiple periods elapsed since the last evaluation,
 *    each missed period compounds sequentially on the running unpaid balance so catching up
 *    produces the exact same balance as evaluating on each period boundary.
 * 7. Stops automatically once the contract is `PAID_OFF` or `remainingBalance == 0L`.
 */
object LatePenaltyEngine {

    const val DEFAULT_LATE_PENALTY_PERCENT: Long = 10L
    const val MAX_INSTALLMENTS: Long = 3650L
    const val MAX_PENALTY_PERIODS: Long = 36500L
    private const val DAY_MS: Long = 24L * 60L * 60L * 1000L

    fun periodDaysFor(frequency: InstallmentFrequency): Long = when (frequency) {
        InstallmentFrequency.DAILY -> 1L
        InstallmentFrequency.WEEKLY -> 7L
        InstallmentFrequency.MONTHLY -> 30L
    }

    fun periodUnitShort(frequency: InstallmentFrequency): String = when (frequency) {
        InstallmentFrequency.DAILY -> "hari"
        InstallmentFrequency.WEEKLY -> "minggu"
        InstallmentFrequency.MONTHLY -> "bulan"
    }

    fun periodUnitLong(frequency: InstallmentFrequency): String = when (frequency) {
        InstallmentFrequency.DAILY -> "per hari"
        InstallmentFrequency.WEEKLY -> "per minggu (7 hari)"
        InstallmentFrequency.MONTHLY -> "per bulan (30 hari)"
    }

    fun formatRatePerPeriodLabel(frequency: InstallmentFrequency, ratePercent: Double): String {
        val num = CalculatorRatePreferences.formatRateNumber(ratePercent.coerceIn(0.0, 500.0))
        return "$num%/${periodUnitShort(frequency)}"
    }

    fun roundedLegacyPercent(ratePercent: Double): Long =
        round(ratePercent.coerceIn(0.0, 500.0)).toLong().coerceIn(0L, 500L)

    fun isPastFinalDueDate(
        credit: CreditContract,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (credit.statusEnum() == CreditStatus.PAID_OFF || credit.remainingBalance <= 0L) {
            return false
        }
        val finalDue = credit.effectiveFinalDueDateMillis()
        if (finalDue <= 0L) return false
        return nowMillis > endOfDayMillis(finalDue)
    }

    /**
     * Returns total overdue periods elapsed past `finalDueDateMillis`:
     * - 0 when not yet past final due date (or paid off)
     * - DAILY:   1 on Day +1, 2 on Day +2, N on Day +N
     * - WEEKLY:  1 on Day +1..+7, 2 on Day +8..+14, N on Day +((N-1)*7 + 1)..+(N*7)
     * - MONTHLY: 1 on Day +1..+30, 2 on Day +31..+60, N on Day +((N-1)*30 + 1)..+(N*30)
     */
    fun elapsedOverduePeriods(
        credit: CreditContract,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        if (!isPastFinalDueDate(credit, nowMillis)) return 0L
        val finalDue = credit.effectiveFinalDueDateMillis()
        val startFinal = startOfDayMillis(finalDue)
        val startNow = startOfDayMillis(nowMillis)
        val overdueDays = round((startNow - startFinal).toDouble() / DAY_MS.toDouble())
            .toLong()
            .coerceAtLeast(1L)
        val periodDays = periodDaysFor(credit.frequencyEnum())
        return (1L + (overdueDays - 1L) / periodDays).coerceIn(1L, MAX_PENALTY_PERIODS)
    }

    fun isEligibleForAutoLatePenalty(
        credit: CreditContract,
        calculatorRates: CalculatorRatePreferences = CalculatorRatePreferences(),
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!credit.latePenaltyEnabled) return false
        if (credit.statusEnum() != CreditStatus.ACTIVE) return false
        if (credit.remainingBalance <= 0L) return false
        val ratePercent = calculatorRates.rateFor(credit.frequencyEnum()).coerceIn(0.0, 500.0)
        if (ratePercent <= 0.0) return false
        val duePeriods = elapsedOverduePeriods(credit, nowMillis)
        if (duePeriods <= 0L) return false
        val alreadyAppliedPeriods = credit.effectiveLatePenaltyPeriodsApplied()
        return duePeriods > alreadyAppliedPeriods
    }

    fun evaluate(
        credit: CreditContract,
        calculatorRates: CalculatorRatePreferences = CalculatorRatePreferences(),
        nowMillis: Long = System.currentTimeMillis()
    ): LatePenaltyCalculation? {
        if (!isEligibleForAutoLatePenalty(credit, calculatorRates, nowMillis)) return null

        val frequency = credit.frequencyEnum()
        val finalDue = credit.effectiveFinalDueDateMillis()
        val ratePercent = calculatorRates.rateFor(frequency).coerceIn(0.0, 500.0)
        if (ratePercent <= 0.0) return null

        val duePeriods = elapsedOverduePeriods(credit, nowMillis)
        val alreadyAppliedPeriods = credit.effectiveLatePenaltyPeriodsApplied()
        val deltaPeriods = (duePeriods - alreadyAppliedPeriods)
            .coerceAtLeast(0L)
            .coerceAtMost(MAX_INSTALLMENTS)
        if (deltaPeriods <= 0L) return null

        val baseUnpaid = credit.remainingBalance
        var runningBalance = baseUnpaid
        var addedPenalty = 0L
        var actualSteps = 0L
        val maxAdditionalAllowed = (baseUnpaid * 100L).coerceAtLeast(baseUnpaid)

        for (step in 0L until deltaPeriods) {
            val stepPenalty = round(runningBalance.toDouble() * ratePercent / 100.0)
                .toLong()
                .coerceAtLeast(1L)
            if (runningBalance > Long.MAX_VALUE - stepPenalty) break
            if (addedPenalty + stepPenalty > maxAdditionalAllowed) break
            runningBalance += stepPenalty
            addedPenalty += stepPenalty
            actualSteps++
        }
        if (addedPenalty <= 0L || actualSteps <= 0L) return null

        val totalPeriodsApplied = (alreadyAppliedPeriods + actualSteps).coerceAtMost(MAX_PENALTY_PERIODS)
        val newRemaining = baseUnpaid + addedPenalty
        val newPrincipal = credit.principalFinanced + addedPenalty
        val newTotalPrice = credit.totalPrice + addedPenalty
        val newCumulativePenalty = credit.latePenaltyAmount + addedPenalty

        // Ensure at least 1 unpaid installment slot remains so the added penalty can always be paid
        // through normal installment flows without exceeding totalInstallments.
        val newTotalInstallments = maxOf(credit.totalInstallments, credit.paidInstallments + 1L)
            .coerceIn(1L, MAX_INSTALLMENTS)

        val remainingSlots = (newTotalInstallments - credit.paidInstallments).coerceAtLeast(1L)
        val newInstallmentAmount = when {
            credit.paidInstallments == 0L -> {
                // No installment paid yet: distribute the added penalty evenly across all cicilan
                ceil(newRemaining.toDouble() / newTotalInstallments.toDouble())
                    .toLong()
                    .coerceAtLeast(1L)
            }
            remainingSlots <= 1L -> {
                // Final remaining installment slot: include full remaining + penalty directly
                maxOf(credit.installmentAmount, newRemaining).coerceAtLeast(1L)
            }
            else -> {
                // Keep historical per-installment base intact; penalty adds into total sisa & final cicilan
                credit.installmentAmount.coerceAtLeast(1L)
            }
        }

        val appliedAt = maxOf(nowMillis, credit.latePenaltyAppliedAtMillis + 1L).coerceAtLeast(1L)

        return LatePenaltyCalculation(
            frequency = frequency,
            ratePercent = ratePercent,
            penaltyPercent = roundedLegacyPercent(ratePercent),
            periodsAdded = actualSteps,
            totalPeriodsApplied = totalPeriodsApplied,
            baseUnpaidBalance = baseUnpaid,
            addedPenaltyAmount = addedPenalty,
            newCumulativePenaltyAmount = newCumulativePenalty,
            newRemainingBalance = newRemaining,
            newPrincipalFinanced = newPrincipal,
            newTotalPrice = newTotalPrice,
            newTotalInstallments = newTotalInstallments,
            newInstallmentAmount = newInstallmentAmount,
            finalDueDateMillis = finalDue,
            appliedAtMillis = appliedAt
        )
    }

    fun applyToContract(
        credit: CreditContract,
        calculation: LatePenaltyCalculation
    ): CreditContract {
        return credit.copy(
            totalPrice = calculation.newTotalPrice,
            principalFinanced = calculation.newPrincipalFinanced,
            totalInstallments = calculation.newTotalInstallments,
            installmentAmount = calculation.newInstallmentAmount,
            remainingBalance = calculation.newRemainingBalance,
            latePenaltyEnabled = true,
            latePenaltyPercent = calculation.penaltyPercent,
            latePenaltyRatePercent = calculation.ratePercent,
            latePenaltyPeriodsApplied = calculation.totalPeriodsApplied,
            latePenaltyAmount = calculation.newCumulativePenaltyAmount,
            latePenaltyAppliedAtMillis = calculation.appliedAtMillis
        )
    }

    fun findEligibleCredits(
        credits: List<CreditContract>,
        calculatorRates: CalculatorRatePreferences = CalculatorRatePreferences(),
        nowMillis: Long = System.currentTimeMillis()
    ): List<Pair<CreditContract, LatePenaltyCalculation>> {
        if (credits.isEmpty()) return emptyList()
        return credits.mapNotNull { credit ->
            if (credit.id.isBlank()) return@mapNotNull null
            val calc = evaluate(credit, calculatorRates, nowMillis) ?: return@mapNotNull null
            credit to calc
        }
    }

    /**
     * Suggests the default 1x payment amount for payment dialogs and widgets.
     * On the final remaining installment slot, returns full `remainingBalance` so
     * any automatic late penalty added to the final cicilan is settled cleanly.
     */
    fun suggestedNextPaymentAmount(credit: CreditContract): Long {
        if (credit.remainingBalance <= 0L) return 0L
        val remainingSlots = (credit.totalInstallments - credit.paidInstallments).coerceAtLeast(1L)
        return if (remainingSlots <= 1L) {
            credit.remainingBalance
        } else {
            credit.installmentAmount.coerceAtLeast(1L).coerceAtMost(credit.remainingBalance)
        }
    }

    fun buildAutoPenaltyClauseText(
        frequency: InstallmentFrequency = InstallmentFrequency.MONTHLY,
        ratePercent: Double = CalculatorRatePreferences().rateFor(frequency),
        finalDueFormatted: String,
        isHutang: Boolean = false
    ): String {
        val safeRate = ratePercent.coerceIn(0.0, 500.0)
        val rateText = CalculatorRatePreferences.formatRateNumber(safeRate)
        val obligationWord = if (isHutang) "sisa hutang" else "sisa tagihan"
        val installmentWord = if (isHutang) "sisa angsuran" else "sisa cicilan/angsuran"
        val (freqLabel, unitPhrase, repeatPhrase) = when (frequency) {
            InstallmentFrequency.DAILY -> Triple(
                "Harian",
                "per hari",
                "setiap hari keterlambatan berikutnya (per hari)"
            )
            InstallmentFrequency.WEEKLY -> Triple(
                "Mingguan",
                "per minggu (7 hari)",
                "setiap melewati 1 (satu) minggu berikutnya (per minggu)"
            )
            InstallmentFrequency.MONTHLY -> Triple(
                "Bulanan",
                "per bulan (30 hari)",
                "setiap melewati 1 (satu) bulan berikutnya (per bulan)"
            )
        }
        return "Apabila sampai dengan tanggal jatuh tempo akhir ($finalDueFormatted) PIHAK KEDUA belum melunasi seluruh kewajiban pembayarannya, maka PIHAK KEDUA dikenakan denda keterlambatan secara otomatis mengikuti setelan bunga kalkulator $freqLabel sebesar $rateText% $unitPhrase dari $obligationWord yang belum lunas. Denda tersebut secara otomatis ditambahkan ke dalam $installmentWord dan akan terus ditambahkan kembali $repeatPhrase apabila masih belum lunas, hingga seluruh kewajiban dilunasi oleh PIHAK KEDUA."
    }
}
