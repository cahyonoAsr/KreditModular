package com.bukukredit.bukukredit.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.data.model.CashDirection
import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.ContractType
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.CreditStatus
import com.bukukredit.bukukredit.data.model.DueUrgency
import com.bukukredit.bukukredit.data.model.EntryType
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.PaymentMethod
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.UserProfile
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.data.model.computeNextDueDateMillis
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.bukukredit.bukukredit.ui.screens.PaymentWidgetPeriodFilter
import com.bukukredit.bukukredit.ui.screens.isCreditPaidOff
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONArray
import org.json.JSONObject

enum class WidgetStage {
    LIST,
    PAY_FORM,
    RECEIPT;

    companion object {
        fun fromRaw(raw: String?): WidgetStage =
            entries.firstOrNull { it.name == raw } ?: LIST
    }
}

data class HomeWidgetCreditRow(
    val creditId: String,
    val customerName: String,
    val productName: String,
    val paidInstallments: Long,
    val totalInstallments: Long,
    val dueNowAmount: Long,
    val remainingBalance: Long,
    val frequency: InstallmentFrequency,
    val urgency: DueUrgency,
    val progressPercent: Int,
    // Full contract metadata for self-contained widget payment & thermal printing
    val userId: String = "",
    val ownerAccountId: String = "",
    val assignedCollectorId: String = "",
    val customerId: String = "",
    val customerPhone: String = "",
    val customerKtpNumber: String = "",
    val customerGoogleEmail: String = "",
    val customerGoogleUid: String = "",
    val productId: String = "",
    val contractType: String = ContractType.KREDIT.name,
    val appMode: String = AppOperatingMode.KREDIT.name,
    val regionCode: String = "",
    val totalPrice: Long = 0L,
    val downPayment: Long = 0L,
    val principalFinanced: Long = 0L,
    val installmentAmount: Long = 0L,
    val paidInstallmentsAmount: Long = 0L,
    val startDateMillis: Long = 0L,
    val nextDueDateMillis: Long = 0L,
    val finalDueDateMillis: Long = 0L,
    val status: String = CreditStatus.ACTIVE.name,
    val latePenaltyEnabled: Boolean = true,
    val latePenaltyPercent: Long = 10L,
    val latePenaltyRatePercent: Double = 0.0,
    val latePenaltyPeriodsApplied: Long = 0L,
    val latePenaltyAmount: Long = 0L,
    val latePenaltyAppliedAtMillis: Long = 0L
) {
    fun isHutang(): Boolean =
        ContractType.fromRaw(contractType) == ContractType.HUTANG ||
            AppOperatingMode.fromRaw(appMode) == AppOperatingMode.HUTANG_PIUTANG

    fun unitInstallmentAmount(): Long =
        installmentAmount.takeIf { it > 0L } ?: dueNowAmount.coerceAtLeast(1L)

    fun maxInstallmentSteps(): Int {
        val rem = remainingBalance.coerceAtLeast(0L)
        if (rem <= 0L) return 1
        val unit = unitInstallmentAmount().coerceAtLeast(1L)
        return ((rem + unit - 1L) / unit).toInt().coerceIn(1, 50)
    }

    fun amountForSelection(multiplier: Int, payFullRemaining: Boolean): Long {
        val rem = remainingBalance.coerceAtLeast(0L)
        if (rem <= 0L) return 0L
        if (payFullRemaining) return rem
        val unit = unitInstallmentAmount().coerceAtLeast(1L)
        val safeMult = multiplier.coerceIn(1, maxInstallmentSteps())
        return (unit * safeMult.toLong()).coerceIn(1L, rem)
    }

    fun toCreditContract(): CreditContract {
        val resolvedInstallment = installmentAmount.takeIf { it > 0L } ?: dueNowAmount
        val resolvedPrincipal = principalFinanced.takeIf { it > 0L }
            ?: (paidInstallmentsAmount + remainingBalance).coerceAtLeast(remainingBalance)
        val resolvedTotal = totalPrice.takeIf { it > 0L } ?: (resolvedPrincipal + downPayment)
        return CreditContract(
            id = creditId,
            userId = userId,
            ownerAccountId = ownerAccountId,
            assignedCollectorId = assignedCollectorId,
            customerId = customerId,
            customerName = customerName,
            customerPhone = customerPhone,
            customerKtpNumber = customerKtpNumber,
            customerGoogleEmail = customerGoogleEmail,
            customerGoogleUid = customerGoogleUid,
            productId = productId,
            productName = productName,
            contractType = contractType,
            appMode = appMode,
            regionCode = regionCode,
            totalPrice = resolvedTotal,
            downPayment = downPayment,
            principalFinanced = resolvedPrincipal,
            frequency = frequency.name,
            totalInstallments = totalInstallments.coerceAtLeast(1L),
            installmentAmount = resolvedInstallment,
            paidInstallments = paidInstallments,
            paidInstallmentsAmount = paidInstallmentsAmount,
            remainingBalance = remainingBalance,
            startDateMillis = startDateMillis,
            nextDueDateMillis = nextDueDateMillis,
            finalDueDateMillis = finalDueDateMillis,
            status = status,
            latePenaltyEnabled = latePenaltyEnabled,
            latePenaltyPercent = latePenaltyPercent,
            latePenaltyRatePercent = latePenaltyRatePercent,
            latePenaltyPeriodsApplied = latePenaltyPeriodsApplied,
            latePenaltyAmount = latePenaltyAmount,
            latePenaltyAppliedAtMillis = latePenaltyAppliedAtMillis
        )
    }
}

data class HomeWidgetSnapshot(
    val isHutangMode: Boolean = false,
    val totalOutstandingReceivables: Long = 0L,
    val hideBalances: Boolean = false,
    val updatedAtMillis: Long = 0L,
    val items: List<HomeWidgetCreditRow> = emptyList()
)

data class WidgetWorkspaceContext(
    val workspaceId: String = "",
    val ownerAccountId: String = StaffAuthConstants.SUPER_USER_ACCOUNT_ID,
    val actorAccountId: String = StaffAuthConstants.SUPER_USER_ACCOUNT_ID,
    val actorDisplayName: String = "Petugas",
    val currentUserId: String = "",
    val actorEmail: String = "",
    val isLocalMasterSession: Boolean = false,
    val storeName: String = "BukuKredit",
    val storePhone: String = "",
    val storeAddress: String = "",
    val receiptFooterNote: String = DEFAULT_WIDGET_RECEIPT_FOOTER
) {
    fun toReceiptProfile(): UserProfile = UserProfile(
        id = workspaceId,
        userId = workspaceId,
        displayName = actorDisplayName,
        email = actorEmail,
        storeName = storeName.ifBlank { "BukuKredit" },
        storePhone = storePhone,
        storeAddress = storeAddress,
        receiptFooterNote = receiptFooterNote.ifBlank { DEFAULT_WIDGET_RECEIPT_FOOTER }
    )

    companion object {
        const val DEFAULT_WIDGET_RECEIPT_FOOTER = "Simpan Kwitansi Digital Ini Sebagai Bukti Yang Sah"
    }
}

data class WidgetInteractiveState(
    val stage: WidgetStage = WidgetStage.LIST,
    val selectedCreditId: String = "",
    val multiplier: Int = 1,
    val payFullRemaining: Boolean = false,
    val paymentMethod: PaymentMethod = PaymentMethod.TUNAI,
    val isBusy: Boolean = false,
    val busyStartedAtMillis: Long = 0L,
    val statusMessage: String = "",
    val statusIsError: Boolean = false,
    val stateEpoch: Long = 0L
) {
    fun isCurrentlyBusy(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!isBusy) return false
        if (busyStartedAtMillis <= 0L) return false
        return (nowMillis - busyStartedAtMillis) in 0L..11_000L
    }
}

data class WidgetReceiptRecord(
    val entryId: String = "",
    val userId: String = "",
    val ownerAccountId: String = "",
    val appMode: String = AppOperatingMode.KREDIT.name,
    val regionCode: String = "",
    val receiptNumber: String = "",
    val creditId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val customerGoogleEmail: String = "",
    val customerGoogleUid: String = "",
    val productName: String = "",
    val installmentNumber: Long = 0L,
    val totalInstallments: Long = 0L,
    val amount: Long = 0L,
    val remainingAfterPayment: Long = 0L,
    val paymentMethod: String = PaymentMethod.TUNAI.name,
    val notes: String = "",
    val paidAtMillis: Long = 0L,
    val nextDueDateMillis: Long = 0L,
    val finalDueDateMillis: Long = 0L,
    val recordedByUid: String = "",
    val recordedByAccountId: String = "",
    val recordedByName: String = "",
    val contractType: String = ContractType.KREDIT.name,
    val frequency: String = InstallmentFrequency.MONTHLY.name,
    val totalPrice: Long = 0L,
    val downPayment: Long = 0L,
    val principalFinanced: Long = 0L,
    val installmentAmount: Long = 0L,
    val paidInstallmentsAmount: Long = 0L,
    val storeName: String = "BukuKredit",
    val storePhone: String = "",
    val storeAddress: String = "",
    val receiptFooterNote: String = WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER,
    val printerMessage: String = "",
    val printedSuccessfully: Boolean = false,
    val latePenaltyPercent: Long = 10L,
    val latePenaltyRatePercent: Double = 0.0,
    val latePenaltyPeriodsApplied: Long = 0L,
    val latePenaltyAmount: Long = 0L,
    val latePenaltyAppliedAtMillis: Long = 0L
) {
    fun isHutang(): Boolean =
        ContractType.fromRaw(contractType) == ContractType.HUTANG ||
            AppOperatingMode.fromRaw(appMode) == AppOperatingMode.HUTANG_PIUTANG

    fun toReceiptProfile(fallbackCtx: WidgetWorkspaceContext? = null): UserProfile {
        val base = fallbackCtx?.toReceiptProfile()
        return UserProfile(
            id = userId.ifBlank { base?.id.orEmpty() },
            userId = userId.ifBlank { base?.userId.orEmpty() },
            displayName = recordedByName.ifBlank { base?.displayName.orEmpty() },
            email = base?.email.orEmpty(),
            storeName = storeName.takeIf { it.isNotBlank() && it != "BukuKredit" }
                ?: base?.storeName?.takeIf { it.isNotBlank() }
                ?: storeName.ifBlank { "BukuKredit" },
            storePhone = storePhone.ifBlank { base?.storePhone.orEmpty() },
            storeAddress = storeAddress.ifBlank { base?.storeAddress.orEmpty() },
            receiptFooterNote = receiptFooterNote.ifBlank {
                base?.receiptFooterNote?.ifBlank { WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER }
                    ?: WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER
            }
        )
    }

    fun toCashflowEntry(): CashflowEntry = CashflowEntry(
        id = entryId,
        userId = userId,
        ownerAccountId = ownerAccountId,
        appMode = appMode,
        regionCode = regionCode,
        receiptNumber = receiptNumber,
        entryType = EntryType.INSTALLMENT.name,
        direction = CashDirection.IN.name,
        creditId = creditId,
        customerId = customerId,
        customerName = customerName,
        customerGoogleEmail = customerGoogleEmail,
        customerGoogleUid = customerGoogleUid,
        productName = productName,
        installmentNumber = installmentNumber,
        totalInstallments = totalInstallments,
        amount = amount,
        remainingAfterPayment = remainingAfterPayment,
        paymentMethod = paymentMethod,
        notes = notes,
        paidAtMillis = paidAtMillis,
        nextDueDateMillis = nextDueDateMillis,
        finalDueDateMillis = finalDueDateMillis,
        recordedByUid = recordedByUid,
        recordedByAccountId = recordedByAccountId,
        recordedByName = recordedByName
    )

    fun toRelatedCreditContract(): CreditContract {
        val resolvedPrincipal = principalFinanced.takeIf { it > 0L }
            ?: (paidInstallmentsAmount + remainingAfterPayment).coerceAtLeast(remainingAfterPayment)
        val resolvedTotal = totalPrice.takeIf { it > 0L } ?: (resolvedPrincipal + downPayment)
        return CreditContract(
            id = creditId,
            userId = userId,
            ownerAccountId = ownerAccountId,
            customerId = customerId,
            customerName = customerName,
            customerGoogleEmail = customerGoogleEmail,
            customerGoogleUid = customerGoogleUid,
            productName = productName,
            contractType = contractType,
            appMode = appMode,
            regionCode = regionCode,
            totalPrice = resolvedTotal,
            downPayment = downPayment,
            principalFinanced = resolvedPrincipal,
            frequency = frequency,
            totalInstallments = totalInstallments,
            installmentAmount = installmentAmount,
            paidInstallments = installmentNumber,
            paidInstallmentsAmount = paidInstallmentsAmount,
            remainingBalance = remainingAfterPayment,
            nextDueDateMillis = nextDueDateMillis,
            finalDueDateMillis = finalDueDateMillis,
            status = if (remainingAfterPayment == 0L) CreditStatus.PAID_OFF.name else CreditStatus.ACTIVE.name,
            latePenaltyPercent = latePenaltyPercent,
            latePenaltyRatePercent = latePenaltyRatePercent,
            latePenaltyPeriodsApplied = latePenaltyPeriodsApplied,
            latePenaltyAmount = latePenaltyAmount,
            latePenaltyAppliedAtMillis = latePenaltyAppliedAtMillis
        )
    }

    companion object {
        fun fromPaymentResult(
            entry: CashflowEntry,
            credit: CreditContract,
            storeName: String,
            printerMessage: String,
            printedSuccessfully: Boolean,
            storePhone: String = "",
            storeAddress: String = "",
            receiptFooterNote: String = WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER
        ): WidgetReceiptRecord {
            val resolvedPrincipal = credit.principalFinanced.takeIf { it > 0L }
                ?: (credit.paidInstallmentsAmount + entry.remainingAfterPayment).coerceAtLeast(entry.remainingAfterPayment)
            val resolvedTotal = credit.totalPrice.takeIf { it > 0L } ?: (resolvedPrincipal + credit.downPayment)
            return WidgetReceiptRecord(
                entryId = entry.id,
                userId = entry.userId,
                ownerAccountId = entry.ownerAccountId,
                appMode = entry.appMode,
                regionCode = entry.regionCode,
                receiptNumber = entry.receiptNumber,
                creditId = entry.creditId,
                customerId = entry.customerId,
                customerName = entry.customerName,
                customerGoogleEmail = entry.customerGoogleEmail,
                customerGoogleUid = entry.customerGoogleUid,
                productName = entry.productName,
                installmentNumber = entry.installmentNumber,
                totalInstallments = entry.totalInstallments,
                amount = entry.amount,
                remainingAfterPayment = entry.remainingAfterPayment,
                paymentMethod = entry.paymentMethod,
                notes = entry.notes,
                paidAtMillis = entry.paidAtMillis,
                nextDueDateMillis = entry.nextDueDateMillis,
                finalDueDateMillis = entry.finalDueDateMillis.takeIf { it > 0L } ?: credit.effectiveFinalDueDateMillis(),
                recordedByUid = entry.recordedByUid,
                recordedByAccountId = entry.recordedByAccountId,
                recordedByName = entry.recordedByName,
                contractType = credit.contractType,
                frequency = credit.frequency,
                totalPrice = resolvedTotal,
                downPayment = credit.downPayment,
                principalFinanced = resolvedPrincipal,
                installmentAmount = credit.installmentAmount,
                paidInstallmentsAmount = credit.paidInstallmentsAmount,
                storeName = storeName.ifBlank { "BukuKredit" },
                storePhone = storePhone,
                storeAddress = storeAddress,
                receiptFooterNote = receiptFooterNote.ifBlank { WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER },
                printerMessage = printerMessage,
                printedSuccessfully = printedSuccessfully,
                latePenaltyPercent = credit.latePenaltyPercent,
                latePenaltyRatePercent = credit.latePenaltyRatePercent,
                latePenaltyPeriodsApplied = credit.latePenaltyPeriodsApplied,
                latePenaltyAmount = credit.latePenaltyAmount,
                latePenaltyAppliedAtMillis = credit.latePenaltyAppliedAtMillis
            )
        }
    }
}

/**
 * Persistent local snapshot & interactive state bridge between the in-app LedgerWorkspaceData
 * and the Android Home Screen Payment Widget. Uses lightweight JSON in SharedPreferences so the
 * widget renders, records payments, and formats/prints receipts even when MainActivity is closed.
 */
object HomePaymentWidgetStore {
    private const val PREFS_NAME = "bukukredit_home_payment_widget_v1"
    private const val KEY_SNAPSHOT_JSON = "snapshot_json"
    private const val KEY_SNAPSHOT_FINGERPRINT = "snapshot_fingerprint"
    private const val KEY_WORKSPACE_CTX_JSON = "workspace_ctx_json"
    private const val KEY_LAST_RECEIPT_JSON = "last_receipt_json"
    private const val KEY_PERIOD_PREFIX = "period_widget_"
    private const val KEY_INTERACTIVE_PREFIX = "interactive_widget_"
    private const val MAX_WIDGET_ITEMS = 120

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadPeriod(context: Context, appWidgetId: Int): PaymentWidgetPeriodFilter {
        val raw = prefs(context).getString("$KEY_PERIOD_PREFIX$appWidgetId", null)
        return PaymentWidgetPeriodFilter.fromRaw(raw)
    }

    fun savePeriod(context: Context, appWidgetId: Int, period: PaymentWidgetPeriodFilter) {
        prefs(context).edit()
            .putString("$KEY_PERIOD_PREFIX$appWidgetId", period.name)
            .commit()
    }

    fun cyclePeriod(context: Context, appWidgetId: Int): PaymentWidgetPeriodFilter {
        val current = loadPeriod(context, appWidgetId)
        val entries = PaymentWidgetPeriodFilter.entries
        val next = entries[(entries.indexOf(current) + 1) % entries.size]
        savePeriod(context, appWidgetId, next)
        return next
    }

    fun loadInteractiveState(context: Context, appWidgetId: Int): WidgetInteractiveState {
        val raw = prefs(context).getString("$KEY_INTERACTIVE_PREFIX$appWidgetId", null)
            ?: return WidgetInteractiveState()
        return deserializeInteractiveState(raw)
    }

    fun saveInteractiveState(context: Context, appWidgetId: Int, state: WidgetInteractiveState) {
        prefs(context).edit()
            .putString("$KEY_INTERACTIVE_PREFIX$appWidgetId", serializeInteractiveState(state))
            .commit()
    }

    fun loadWorkspaceContext(context: Context): WidgetWorkspaceContext {
        val raw = prefs(context).getString(KEY_WORKSPACE_CTX_JSON, null)
            ?: return WidgetWorkspaceContext()
        return deserializeWorkspaceContext(raw)
    }

    fun saveWorkspaceContext(context: Context, ctx: WidgetWorkspaceContext) {
        prefs(context).edit()
            .putString(KEY_WORKSPACE_CTX_JSON, serializeWorkspaceContext(ctx))
            .apply()
    }

    fun loadLastReceipt(context: Context): WidgetReceiptRecord? {
        val raw = prefs(context).getString(KEY_LAST_RECEIPT_JSON, null) ?: return null
        return deserializeReceiptRecord(raw)
    }

    fun saveLastReceipt(context: Context, receipt: WidgetReceiptRecord) {
        prefs(context).edit()
            .putString(KEY_LAST_RECEIPT_JSON, serializeReceiptRecord(receipt))
            .commit()
    }

    fun clearWidgetConfig(context: Context, appWidgetId: Int) {
        prefs(context).edit()
            .remove("$KEY_PERIOD_PREFIX$appWidgetId")
            .remove("$KEY_INTERACTIVE_PREFIX$appWidgetId")
            .apply()
    }

    fun buildSnapshot(
        data: LedgerWorkspaceData,
        hideBalances: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): HomeWidgetSnapshot = buildSnapshotFromCredits(
        credits = data.credits,
        isHutangMode = data.appMode == AppOperatingMode.HUTANG_PIUTANG,
        totalOutstandingReceivables = data.totalOutstandingReceivables,
        hideBalances = hideBalances,
        nowMillis = nowMillis
    )

    fun buildSnapshotFromCredits(
        credits: List<CreditContract>,
        isHutangMode: Boolean,
        totalOutstandingReceivables: Long,
        hideBalances: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): HomeWidgetSnapshot {
        val unpaidRows = credits
            .asSequence()
            .filter { !isCreditPaidOff(it) }
            .map { credit ->
                val dueNow = credit.installmentAmount
                    .coerceAtMost(credit.remainingBalance)
                    .coerceAtLeast(0L)
                val urgency = credit.dueUrgency(nowMillis)
                HomeWidgetCreditRow(
                    creditId = credit.id,
                    customerName = credit.customerName.ifBlank { "Tanpa Nama" },
                    productName = credit.productName,
                    paidInstallments = credit.paidInstallments,
                    totalInstallments = credit.totalInstallments,
                    dueNowAmount = dueNow,
                    remainingBalance = credit.remainingBalance.coerceAtLeast(0L),
                    frequency = credit.frequencyEnum(),
                    urgency = urgency,
                    progressPercent = (credit.progressFraction() * 100f).toInt().coerceIn(0, 100),
                    userId = credit.userId,
                    ownerAccountId = credit.ownerAccountId,
                    assignedCollectorId = credit.assignedCollectorId,
                    customerId = credit.customerId,
                    customerPhone = credit.customerPhone,
                    customerKtpNumber = credit.customerKtpNumber,
                    customerGoogleEmail = credit.customerGoogleEmail,
                    customerGoogleUid = credit.customerGoogleUid,
                    productId = credit.productId,
                    contractType = credit.contractType,
                    appMode = credit.appMode,
                    regionCode = credit.regionCode,
                    totalPrice = credit.totalPrice,
                    downPayment = credit.downPayment,
                    principalFinanced = credit.principalFinanced,
                    installmentAmount = credit.installmentAmount,
                    paidInstallmentsAmount = credit.paidInstallmentsAmount,
                    startDateMillis = credit.startDateMillis,
                    nextDueDateMillis = credit.nextDueDateMillis,
                    finalDueDateMillis = credit.finalDueDateMillis,
                    status = credit.status,
                    latePenaltyEnabled = credit.latePenaltyEnabled,
                    latePenaltyPercent = credit.latePenaltyPercent,
                    latePenaltyRatePercent = credit.latePenaltyRatePercent,
                    latePenaltyPeriodsApplied = credit.latePenaltyPeriodsApplied,
                    latePenaltyAmount = credit.latePenaltyAmount,
                    latePenaltyAppliedAtMillis = credit.latePenaltyAppliedAtMillis
                ) to credit
            }
            .sortedWith(
                compareBy<Pair<HomeWidgetCreditRow, CreditContract>>(
                    { urgencyRank(it.first.urgency) },
                    { if (it.second.nextDueDateMillis > 0L) it.second.nextDueDateMillis else Long.MAX_VALUE },
                    { it.first.customerName.lowercase() }
                )
            )
            .take(MAX_WIDGET_ITEMS)
            .map { it.first }
            .toList()

        return HomeWidgetSnapshot(
            isHutangMode = isHutangMode,
            totalOutstandingReceivables = totalOutstandingReceivables.coerceAtLeast(0L),
            hideBalances = hideBalances,
            updatedAtMillis = nowMillis,
            items = unpaidRows
        )
    }

    fun filterRows(
        snapshot: HomeWidgetSnapshot,
        period: PaymentWidgetPeriodFilter
    ): List<HomeWidgetCreditRow> = when (period) {
        PaymentWidgetPeriodFilter.ALL -> snapshot.items
        PaymentWidgetPeriodFilter.DAILY -> snapshot.items.filter { it.frequency == InstallmentFrequency.DAILY }
        PaymentWidgetPeriodFilter.WEEKLY -> snapshot.items.filter { it.frequency == InstallmentFrequency.WEEKLY }
        PaymentWidgetPeriodFilter.MONTHLY -> snapshot.items.filter { it.frequency == InstallmentFrequency.MONTHLY }
    }

    fun findRow(snapshot: HomeWidgetSnapshot, creditId: String): HomeWidgetCreditRow? =
        if (creditId.isBlank()) null else snapshot.items.firstOrNull { it.creditId == creditId }

    /**
     * Optimistically patches the widget snapshot immediately after a payment is recorded inside
     * the widget so customer lists, "Total Belum Lunas", and "Target Bayar" update live even when
     * the main application is completely closed.
     */
    fun applyLocalPaymentToSnapshot(
        context: Context,
        creditId: String,
        entry: CashflowEntry,
        nowMillis: Long = System.currentTimeMillis()
    ): HomeWidgetSnapshot {
        val current = loadSnapshot(context)
        val updatedItems = current.items.mapNotNull { row ->
            if (row.creditId != creditId) {
                row
            } else {
                val newRemaining = entry.remainingAfterPayment.coerceAtLeast(0L)
                if (newRemaining == 0L) {
                    null // Paid off -> remove from unpaid queue
                } else {
                    val newPaidAmount = row.paidInstallmentsAmount + entry.amount
                    val updatedNextDue = if (entry.nextDueDateMillis > 0L) {
                        entry.nextDueDateMillis
                    } else {
                        val baseDue = maxOf(row.nextDueDateMillis, nowMillis - 86_400_000L)
                        computeNextDueDateMillis(baseDue, row.frequency, 1)
                    }
                    val updatedContract = row.copy(
                        paidInstallments = entry.installmentNumber.coerceAtMost(row.totalInstallments.coerceAtLeast(1L)),
                        paidInstallmentsAmount = newPaidAmount,
                        remainingBalance = newRemaining,
                        nextDueDateMillis = updatedNextDue
                    ).toCreditContract()
                    val newDueNow = updatedContract.installmentAmount
                        .coerceAtMost(newRemaining)
                        .coerceAtLeast(0L)
                    row.copy(
                        paidInstallments = updatedContract.paidInstallments,
                        paidInstallmentsAmount = newPaidAmount,
                        dueNowAmount = newDueNow,
                        remainingBalance = newRemaining,
                        nextDueDateMillis = updatedNextDue,
                        urgency = updatedContract.dueUrgency(nowMillis),
                        progressPercent = (updatedContract.progressFraction() * 100f).toInt().coerceIn(0, 100)
                    )
                }
            }
        }
        val updatedSnapshot = current.copy(
            totalOutstandingReceivables = (current.totalOutstandingReceivables - entry.amount).coerceAtLeast(0L),
            updatedAtMillis = nowMillis,
            items = updatedItems
        )
        prefs(context).edit()
            .putString(KEY_SNAPSHOT_JSON, serializeSnapshot(updatedSnapshot))
            .putString(KEY_SNAPSHOT_FINGERPRINT, computeFingerprint(updatedSnapshot))
            .apply()
        return updatedSnapshot
    }

    fun syncFromWorkspaceData(
        context: Context,
        data: LedgerWorkspaceData,
        hideBalances: Boolean
    ) {
        val wsCtx = buildWorkspaceContext(data)
        saveWorkspaceContext(context, wsCtx)

        val snapshot = buildSnapshot(data, hideBalances)
        val fingerprint = computeFingerprint(snapshot)
        val p = prefs(context)
        val previousFingerprint = p.getString(KEY_SNAPSHOT_FINGERPRINT, null)
        if (previousFingerprint == fingerprint) return

        val serialized = serializeSnapshot(snapshot)
        p.edit()
            .putString(KEY_SNAPSHOT_JSON, serialized)
            .putString(KEY_SNAPSHOT_FINGERPRINT, fingerprint)
            .apply()

        HomePaymentWidgetProvider.requestRefreshAll(context)
    }

    fun saveResolvedCacheSnapshot(
        context: Context,
        credits: List<CreditContract>,
        isHutangMode: Boolean,
        totalOutstandingReceivables: Long,
        hideBalances: Boolean,
        wsCtx: WidgetWorkspaceContext? = null
    ) {
        if (wsCtx != null && wsCtx.workspaceId.isNotBlank()) {
            saveWorkspaceContext(context, wsCtx)
        }
        val snapshot = buildSnapshotFromCredits(
            credits = credits,
            isHutangMode = isHutangMode,
            totalOutstandingReceivables = totalOutstandingReceivables,
            hideBalances = hideBalances
        )
        val fingerprint = computeFingerprint(snapshot)
        val p = prefs(context)
        val serialized = serializeSnapshot(snapshot)
        p.edit()
            .putString(KEY_SNAPSHOT_JSON, serialized)
            .putString(KEY_SNAPSHOT_FINGERPRINT, fingerprint)
            .apply()
    }

    private fun buildWorkspaceContext(data: LedgerWorkspaceData): WidgetWorkspaceContext {
        val ownerId = when (data.currentRole) {
            WorkspaceRole.SUPER_USER -> StaffAuthConstants.SUPER_USER_ACCOUNT_ID
            WorkspaceRole.USER -> data.staffSession.staffAccountId.ifBlank { StaffAuthConstants.SUPER_USER_ACCOUNT_ID }
            WorkspaceRole.COLEKTOR -> (data.activeStaffAccount?.parentAccountId ?: data.staffSession.parentAccountId)
                .ifBlank { StaffAuthConstants.SUPER_USER_ACCOUNT_ID }
        }
        val actorId = when (data.currentRole) {
            WorkspaceRole.SUPER_USER -> StaffAuthConstants.SUPER_USER_ACCOUNT_ID
            WorkspaceRole.USER, WorkspaceRole.COLEKTOR ->
                data.activeStaffAccount?.id?.ifBlank { data.staffSession.staffAccountId }
                    ?: data.staffSession.staffAccountId
        }
        val actorName = data.staffSession.displayName.ifBlank {
            data.activeStaffAccount?.displayName ?: data.profile?.displayName ?: "Petugas"
        }
        val authUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val isLocalMaster = authUser == null && data.staffSession.firebaseUid == StaffAuthConstants.LOCAL_MASTER_UID
        return WidgetWorkspaceContext(
            workspaceId = data.activeWorkspaceId.ifBlank { data.currentUserId },
            ownerAccountId = ownerId,
            actorAccountId = actorId,
            actorDisplayName = actorName,
            currentUserId = data.currentUserId,
            actorEmail = data.actorGoogleEmail.ifBlank { authUser?.email.orEmpty() },
            isLocalMasterSession = isLocalMaster,
            storeName = data.profile?.storeName?.ifBlank { "BukuKredit" } ?: "BukuKredit",
            storePhone = data.profile?.storePhone.orEmpty(),
            storeAddress = data.profile?.storeAddress.orEmpty(),
            receiptFooterNote = data.profile?.receiptFooterNote?.ifBlank {
                WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER
            } ?: WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER
        )
    }

    fun saveSnapshotForTest(context: Context, snapshot: HomeWidgetSnapshot) {
        prefs(context).edit()
            .putString(KEY_SNAPSHOT_JSON, serializeSnapshot(snapshot))
            .putString(KEY_SNAPSHOT_FINGERPRINT, computeFingerprint(snapshot))
            .apply()
    }

    fun loadSnapshot(context: Context): HomeWidgetSnapshot {
        val raw = prefs(context).getString(KEY_SNAPSHOT_JSON, null) ?: return HomeWidgetSnapshot()
        return deserializeSnapshot(raw)
    }

    fun requestPinWidget(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            val manager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, HomePaymentWidgetProvider::class.java)
            if (manager.isRequestPinAppWidgetSupported) {
                manager.requestPinAppWidget(provider, null, null)
            } else {
                false
            }
        }.getOrDefault(false)
    }

    internal fun serializeSnapshot(snapshot: HomeWidgetSnapshot): String {
        val root = JSONObject().apply {
            put("isHutangMode", snapshot.isHutangMode)
            put("totalOutstandingReceivables", snapshot.totalOutstandingReceivables)
            put("hideBalances", snapshot.hideBalances)
            put("updatedAtMillis", snapshot.updatedAtMillis)
            val arr = JSONArray()
            snapshot.items.forEach { row ->
                arr.put(
                    JSONObject().apply {
                        put("id", row.creditId)
                        put("name", row.customerName)
                        put("prod", row.productName)
                        put("paid", row.paidInstallments)
                        put("total", row.totalInstallments)
                        put("due", row.dueNowAmount)
                        put("rem", row.remainingBalance)
                        put("freq", row.frequency.name)
                        put("urg", row.urgency.name)
                        put("pct", row.progressPercent)
                        put("uid", row.userId)
                        put("owner", row.ownerAccountId)
                        put("col", row.assignedCollectorId)
                        put("cid", row.customerId)
                        put("phone", row.customerPhone)
                        put("ktp", row.customerKtpNumber)
                        put("cmail", row.customerGoogleEmail)
                        put("cuid", row.customerGoogleUid)
                        put("pid", row.productId)
                        put("ctype", row.contractType)
                        put("amode", row.appMode)
                        put("reg", row.regionCode)
                        put("tprice", row.totalPrice)
                        put("dp", row.downPayment)
                        put("pfin", row.principalFinanced)
                        put("instAmt", row.installmentAmount)
                        put("paidAmt", row.paidInstallmentsAmount)
                        put("startMs", row.startDateMillis)
                        put("nextMs", row.nextDueDateMillis)
                        put("finalMs", row.finalDueDateMillis)
                        put("status", row.status)
                        put("lpEn", row.latePenaltyEnabled)
                        put("lpPct", row.latePenaltyPercent)
                        put("lpRate", row.latePenaltyRatePercent)
                        put("lpPer", row.latePenaltyPeriodsApplied)
                        put("lpAmt", row.latePenaltyAmount)
                        put("lpAt", row.latePenaltyAppliedAtMillis)
                    }
                )
            }
            put("items", arr)
        }
        return root.toString()
    }

    internal fun deserializeSnapshot(raw: String): HomeWidgetSnapshot {
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("items") ?: JSONArray()
            val rows = buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val freq = runCatching {
                        InstallmentFrequency.valueOf(obj.optString("freq", InstallmentFrequency.DAILY.name))
                    }.getOrDefault(InstallmentFrequency.DAILY)
                    val urg = runCatching {
                        DueUrgency.valueOf(obj.optString("urg", DueUrgency.UPCOMING.name))
                    }.getOrDefault(DueUrgency.UPCOMING)
                    add(
                        HomeWidgetCreditRow(
                            creditId = obj.optString("id"),
                            customerName = obj.optString("name", "Tanpa Nama"),
                            productName = obj.optString("prod", ""),
                            paidInstallments = obj.optLong("paid", 0L),
                            totalInstallments = obj.optLong("total", 0L),
                            dueNowAmount = obj.optLong("due", 0L),
                            remainingBalance = obj.optLong("rem", 0L),
                            frequency = freq,
                            urgency = urg,
                            progressPercent = obj.optInt("pct", 0).coerceIn(0, 100),
                            userId = obj.optString("uid", ""),
                            ownerAccountId = obj.optString("owner", ""),
                            assignedCollectorId = obj.optString("col", ""),
                            customerId = obj.optString("cid", ""),
                            customerPhone = obj.optString("phone", ""),
                            customerKtpNumber = obj.optString("ktp", ""),
                            customerGoogleEmail = obj.optString("cmail", ""),
                            customerGoogleUid = obj.optString("cuid", ""),
                            productId = obj.optString("pid", ""),
                            contractType = obj.optString("ctype", ContractType.KREDIT.name),
                            appMode = obj.optString("amode", AppOperatingMode.KREDIT.name),
                            regionCode = obj.optString("reg", ""),
                            totalPrice = obj.optLong("tprice", 0L),
                            downPayment = obj.optLong("dp", 0L),
                            principalFinanced = obj.optLong("pfin", 0L),
                            installmentAmount = obj.optLong("instAmt", 0L),
                            paidInstallmentsAmount = obj.optLong("paidAmt", 0L),
                            startDateMillis = obj.optLong("startMs", 0L),
                            nextDueDateMillis = obj.optLong("nextMs", 0L),
                            finalDueDateMillis = obj.optLong("finalMs", 0L),
                            status = obj.optString("status", CreditStatus.ACTIVE.name),
                            latePenaltyEnabled = obj.optBoolean("lpEn", true),
                            latePenaltyPercent = obj.optLong("lpPct", 10L),
                            latePenaltyRatePercent = obj.optDouble("lpRate", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                            latePenaltyPeriodsApplied = obj.optLong("lpPer", 0L),
                            latePenaltyAmount = obj.optLong("lpAmt", 0L),
                            latePenaltyAppliedAtMillis = obj.optLong("lpAt", 0L)
                        )
                    )
                }
            }
            HomeWidgetSnapshot(
                isHutangMode = root.optBoolean("isHutangMode", false),
                totalOutstandingReceivables = root.optLong("totalOutstandingReceivables", 0L),
                hideBalances = root.optBoolean("hideBalances", false),
                updatedAtMillis = root.optLong("updatedAtMillis", 0L),
                items = rows
            )
        }.getOrDefault(HomeWidgetSnapshot())
    }

    private fun serializeWorkspaceContext(ctx: WidgetWorkspaceContext): String = JSONObject().apply {
        put("wsId", ctx.workspaceId)
        put("ownerId", ctx.ownerAccountId)
        put("actorId", ctx.actorAccountId)
        put("actorName", ctx.actorDisplayName)
        put("curUid", ctx.currentUserId)
        put("actorEmail", ctx.actorEmail)
        put("localMaster", ctx.isLocalMasterSession)
        put("storeName", ctx.storeName)
        put("storePhone", ctx.storePhone)
        put("storeAddr", ctx.storeAddress)
        put("footer", ctx.receiptFooterNote)
    }.toString()

    private fun deserializeWorkspaceContext(raw: String): WidgetWorkspaceContext = runCatching {
        val o = JSONObject(raw)
        WidgetWorkspaceContext(
            workspaceId = o.optString("wsId", ""),
            ownerAccountId = o.optString("ownerId", StaffAuthConstants.SUPER_USER_ACCOUNT_ID),
            actorAccountId = o.optString("actorId", StaffAuthConstants.SUPER_USER_ACCOUNT_ID),
            actorDisplayName = o.optString("actorName", "Petugas"),
            currentUserId = o.optString("curUid", ""),
            actorEmail = o.optString("actorEmail", ""),
            isLocalMasterSession = o.optBoolean("localMaster", false),
            storeName = o.optString("storeName", "BukuKredit"),
            storePhone = o.optString("storePhone", ""),
            storeAddress = o.optString("storeAddr", ""),
            receiptFooterNote = o.optString("footer", WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER)
        )
    }.getOrDefault(WidgetWorkspaceContext())

    private fun serializeInteractiveState(state: WidgetInteractiveState): String = JSONObject().apply {
        put("stage", state.stage.name)
        put("creditId", state.selectedCreditId)
        put("mult", state.multiplier)
        put("full", state.payFullRemaining)
        put("method", state.paymentMethod.name)
        put("busy", state.isBusy)
        put("busyAt", state.busyStartedAtMillis)
        put("msg", state.statusMessage)
        put("err", state.statusIsError)
        put("epoch", state.stateEpoch)
    }.toString()

    private fun deserializeInteractiveState(raw: String): WidgetInteractiveState = runCatching {
        val o = JSONObject(raw)
        val rawBusy = o.optBoolean("busy", false)
        val rawBusyAt = o.optLong("busyAt", 0L)
        val stillValidBusy = rawBusy && rawBusyAt > 0L && (System.currentTimeMillis() - rawBusyAt) in 0L..11_000L
        WidgetInteractiveState(
            stage = WidgetStage.fromRaw(o.optString("stage")),
            selectedCreditId = o.optString("creditId", ""),
            multiplier = o.optInt("mult", 1).coerceAtLeast(1),
            payFullRemaining = o.optBoolean("full", false),
            paymentMethod = PaymentMethod.fromRaw(o.optString("method", PaymentMethod.TUNAI.name)),
            isBusy = stillValidBusy,
            busyStartedAtMillis = if (stillValidBusy) rawBusyAt else 0L,
            statusMessage = o.optString("msg", ""),
            statusIsError = o.optBoolean("err", false),
            stateEpoch = o.optLong("epoch", 0L)
        )
    }.getOrDefault(WidgetInteractiveState())

    private fun serializeReceiptRecord(rec: WidgetReceiptRecord): String = JSONObject().apply {
        put("entryId", rec.entryId)
        put("userId", rec.userId)
        put("ownerId", rec.ownerAccountId)
        put("appMode", rec.appMode)
        put("reg", rec.regionCode)
        put("rcpNo", rec.receiptNumber)
        put("creditId", rec.creditId)
        put("custId", rec.customerId)
        put("custName", rec.customerName)
        put("custMail", rec.customerGoogleEmail)
        put("custUid", rec.customerGoogleUid)
        put("prod", rec.productName)
        put("instNo", rec.installmentNumber)
        put("totInst", rec.totalInstallments)
        put("amt", rec.amount)
        put("rem", rec.remainingAfterPayment)
        put("method", rec.paymentMethod)
        put("notes", rec.notes)
        put("paidMs", rec.paidAtMillis)
        put("nextMs", rec.nextDueDateMillis)
        put("finalMs", rec.finalDueDateMillis)
        put("byUid", rec.recordedByUid)
        put("byAcct", rec.recordedByAccountId)
        put("byName", rec.recordedByName)
        put("ctype", rec.contractType)
        put("freq", rec.frequency)
        put("tprice", rec.totalPrice)
        put("dp", rec.downPayment)
        put("pfin", rec.principalFinanced)
        put("instAmt", rec.installmentAmount)
        put("paidAmt", rec.paidInstallmentsAmount)
        put("storeName", rec.storeName)
        put("storePhone", rec.storePhone)
        put("storeAddr", rec.storeAddress)
        put("footer", rec.receiptFooterNote)
        put("pMsg", rec.printerMessage)
        put("pOk", rec.printedSuccessfully)
        put("lpPct", rec.latePenaltyPercent)
        put("lpRate", rec.latePenaltyRatePercent)
        put("lpPer", rec.latePenaltyPeriodsApplied)
        put("lpAmt", rec.latePenaltyAmount)
        put("lpAt", rec.latePenaltyAppliedAtMillis)
    }.toString()

    private fun deserializeReceiptRecord(raw: String): WidgetReceiptRecord? = runCatching {
        val o = JSONObject(raw)
        val no = o.optString("rcpNo", "")
        if (no.isBlank()) return@runCatching null
        WidgetReceiptRecord(
            entryId = o.optString("entryId", ""),
            userId = o.optString("userId", ""),
            ownerAccountId = o.optString("ownerId", ""),
            appMode = o.optString("appMode", AppOperatingMode.KREDIT.name),
            regionCode = o.optString("reg", ""),
            receiptNumber = no,
            creditId = o.optString("creditId", ""),
            customerId = o.optString("custId", ""),
            customerName = o.optString("custName", ""),
            customerGoogleEmail = o.optString("custMail", ""),
            customerGoogleUid = o.optString("custUid", ""),
            productName = o.optString("prod", ""),
            installmentNumber = o.optLong("instNo", 0L),
            totalInstallments = o.optLong("totInst", 0L),
            amount = o.optLong("amt", 0L),
            remainingAfterPayment = o.optLong("rem", 0L),
            paymentMethod = o.optString("method", PaymentMethod.TUNAI.name),
            notes = o.optString("notes", ""),
            paidAtMillis = o.optLong("paidMs", 0L),
            nextDueDateMillis = o.optLong("nextMs", 0L),
            finalDueDateMillis = o.optLong("finalMs", 0L),
            recordedByUid = o.optString("byUid", ""),
            recordedByAccountId = o.optString("byAcct", ""),
            recordedByName = o.optString("byName", ""),
            contractType = o.optString("ctype", ContractType.KREDIT.name),
            frequency = o.optString("freq", InstallmentFrequency.MONTHLY.name),
            totalPrice = o.optLong("tprice", 0L),
            downPayment = o.optLong("dp", 0L),
            principalFinanced = o.optLong("pfin", 0L),
            installmentAmount = o.optLong("instAmt", 0L),
            paidInstallmentsAmount = o.optLong("paidAmt", 0L),
            storeName = o.optString("storeName", "BukuKredit"),
            storePhone = o.optString("storePhone", ""),
            storeAddress = o.optString("storeAddr", ""),
            receiptFooterNote = o.optString("footer", WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER),
            printerMessage = o.optString("pMsg", ""),
            printedSuccessfully = o.optBoolean("pOk", false),
            latePenaltyPercent = o.optLong("lpPct", 10L),
            latePenaltyRatePercent = o.optDouble("lpRate", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            latePenaltyPeriodsApplied = o.optLong("lpPer", 0L),
            latePenaltyAmount = o.optLong("lpAmt", 0L),
            latePenaltyAppliedAtMillis = o.optLong("lpAt", 0L)
        )
    }.getOrNull()

    private fun computeFingerprint(snapshot: HomeWidgetSnapshot): String {
        val sb = StringBuilder()
        sb.append(snapshot.isHutangMode).append('|')
            .append(snapshot.totalOutstandingReceivables).append('|')
            .append(snapshot.hideBalances).append('|')
            .append(snapshot.items.size)
        snapshot.items.forEach { row ->
            sb.append(';')
                .append(row.creditId).append(':')
                .append(row.customerName).append(':')
                .append(row.paidInstallments).append('/')
                .append(row.totalInstallments).append(':')
                .append(row.dueNowAmount).append(':')
                .append(row.remainingBalance).append(':')
                .append(row.installmentAmount).append(':')
                .append(row.nextDueDateMillis).append(':')
                .append(row.frequency.ordinal).append(':')
                .append(row.urgency.ordinal)
        }
        return sb.toString()
    }

    private fun urgencyRank(urgency: DueUrgency): Int = when (urgency) {
        DueUrgency.OVERDUE -> 0
        DueUrgency.DUE_TODAY -> 1
        DueUrgency.DUE_SOON -> 2
        DueUrgency.UPCOMING -> 3
        DueUrgency.PAID_OFF -> 4
    }
}
