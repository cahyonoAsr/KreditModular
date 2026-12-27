package com.bukukredit.bukukredit.data.model

import kotlin.math.ceil
import kotlin.math.round

/**
 * Result of calculating an automatic late penalty for a contract that has not been
 * paid off past its final due date (`effectiveFinalDueDateMillis()`).
 */
data class LatePenaltyCalculation(
    val penaltyPercent: Long,
    val baseUnpaidBalance: Long,
    val penaltyAmount: Long,
    val newRemainingBalance: Long,
    val newPrincipalFinanced: Long,
    val newTotalPrice: Long,
    val newTotalInstallments: Long,
    val newInstallmentAmount: Long,
    val finalDueDateMillis: Long,
    val appliedAtMillis: Long
)

/**
 * Pure, deterministic engine for automatic 10% late penalty calculation & installment addition.
 *
 * Rules:
 * 1. Triggers strictly AFTER the final due date day ends (`nowMillis > endOfDayMillis(finalDueDateMillis)`).
 * 2. Applies ONLY to active (`CreditStatus.ACTIVE`) contracts with `remainingBalance > 0L`
 *    and `latePenaltyEnabled == true`.
 * 3. Strictly idempotent: once `latePenaltyAppliedAtMillis > 0L` or `latePenaltyAmount > 0L`,
 *    it will NEVER be applied a second time.
 * 4. Penalty amount is `round(remainingBalance * penaltyPercent / 100.0)` (default 10%, min Rp 1),
 *    and is automatically added to `remainingBalance`, `principalFinanced`, `totalPrice`, and
 *    the unpaid installment schedule/cicilan.
 */
object LatePenaltyEngine {

    const val DEFAULT_LATE_PENALTY_PERCENT: Long = 10L
    const val MAX_INSTALLMENTS: Long = 3650L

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

    fun isEligibleForAutoLatePenalty(
        credit: CreditContract,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!credit.latePenaltyEnabled) return false
        if (credit.statusEnum() != CreditStatus.ACTIVE) return false
        if (credit.remainingBalance <= 0L) return false
        if (credit.latePenaltyAppliedAtMillis > 0L || credit.latePenaltyAmount > 0L) return false
        return isPastFinalDueDate(credit, nowMillis)
    }

    fun evaluate(
        credit: CreditContract,
        nowMillis: Long = System.currentTimeMillis()
    ): LatePenaltyCalculation? {
        if (!isEligibleForAutoLatePenalty(credit, nowMillis)) return null

        val finalDue = credit.effectiveFinalDueDateMillis()
        val percent = credit.latePenaltyPercent.takeIf { it in 1L..100L } ?: DEFAULT_LATE_PENALTY_PERCENT
        val baseUnpaid = credit.remainingBalance
        val penaltyAmount = round(baseUnpaid.toDouble() * percent.toDouble() / 100.0)
            .toLong()
            .coerceIn(1L, baseUnpaid)

        val newRemaining = baseUnpaid + penaltyAmount
        val newPrincipal = credit.principalFinanced + penaltyAmount
        val newTotalPrice = credit.totalPrice + penaltyAmount

        // Ensure at least 1 unpaid installment slot remains so the added penalty can always be paid
        // through normal installment flows without exceeding totalInstallments.
        val newTotalInstallments = maxOf(credit.totalInstallments, credit.paidInstallments + 1L)
            .coerceIn(1L, MAX_INSTALLMENTS)

        val remainingSlots = (newTotalInstallments - credit.paidInstallments).coerceAtLeast(1L)
        val newInstallmentAmount = when {
            credit.paidInstallments == 0L -> {
                // No installment paid yet: distribute the 10% penalty evenly across all cicilan
                ceil(newRemaining.toDouble() / newTotalInstallments.toDouble())
                    .toLong()
                    .coerceAtLeast(1L)
            }
            remainingSlots <= 1L -> {
                // Final remaining installment slot: include full remaining + 10% penalty directly
                maxOf(credit.installmentAmount, newRemaining).coerceAtLeast(1L)
            }
            else -> {
                // Keep historical per-installment base intact; penalty adds into total sisa & final cicilan
                credit.installmentAmount.coerceAtLeast(1L)
            }
        }

        return LatePenaltyCalculation(
            penaltyPercent = percent,
            baseUnpaidBalance = baseUnpaid,
            penaltyAmount = penaltyAmount,
            newRemainingBalance = newRemaining,
            newPrincipalFinanced = newPrincipal,
            newTotalPrice = newTotalPrice,
            newTotalInstallments = newTotalInstallments,
            newInstallmentAmount = newInstallmentAmount,
            finalDueDateMillis = finalDue,
            appliedAtMillis = nowMillis.coerceAtLeast(1L)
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
            latePenaltyAmount = calculation.penaltyAmount,
            latePenaltyAppliedAtMillis = calculation.appliedAtMillis
        )
    }

    fun findEligibleCredits(
        credits: List<CreditContract>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<Pair<CreditContract, LatePenaltyCalculation>> {
        if (credits.isEmpty()) return emptyList()
        return credits.mapNotNull { credit ->
            if (credit.id.isBlank()) return@mapNotNull null
            val calc = evaluate(credit, nowMillis) ?: return@mapNotNull null
            credit to calc
        }
    }

    /**
     * Suggests the default 1x payment amount for payment dialogs and widgets.
     * On the final remaining installment slot, returns full `remainingBalance` so
     * any automatic 10% late penalty added to the final cicilan is settled cleanly.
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
        percent: Long = DEFAULT_LATE_PENALTY_PERCENT,
        finalDueFormatted: String,
        isHutang: Boolean = false
    ): String {
        val safePercent = percent.takeIf { it in 1L..100L } ?: DEFAULT_LATE_PENALTY_PERCENT
        val percentWords = if (safePercent == 10L) " (sepuluh persen)" else ""
        val obligationWord = if (isHutang) "sisa hutang" else "sisa tagihan"
        val installmentWord = if (isHutang) "sisa angsuran" else "sisa cicilan/angsuran"
        return "Apabila sampai dengan tanggal jatuh tempo akhir ($finalDueFormatted) PIHAK KEDUA belum melunasi seluruh kewajiban pembayarannya, maka PIHAK KEDUA dikenakan denda keterlambatan secara otomatis sebesar $safePercent%$percentWords dari $obligationWord yang belum lunas, dan nominal denda tersebut secara otomatis ditambahkan ke dalam $installmentWord yang wajib dilunasi oleh PIHAK KEDUA."
    }
}
