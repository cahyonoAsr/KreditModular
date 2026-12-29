package com.bukukredit.bukukredit.widget

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import com.bukukredit.bukukredit.data.firebase.BukuKreditRepository
import com.bukukredit.bukukredit.data.firebase.FirestoreProvider
import com.bukukredit.bukukredit.data.firebase.LocalFirstDeltaSyncEngine
import com.bukukredit.bukukredit.data.firebase.NetworkSyncMonitor
import com.bukukredit.bukukredit.data.firebase.configureAppCheck
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.LatePenaltyEngine
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.UserProfile
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.data.preferences.AppCustomizationStore
import com.bukukredit.bukukredit.service.BluetoothPrinterInfo
import com.bukukredit.bukukredit.service.BluetoothPrinterManager
import com.bukukredit.bukukredit.service.BluetoothThermalPrinterService
import com.bukukredit.bukukredit.service.DiscoveredBluetoothDevice
import com.bukukredit.bukukredit.ui.screens.isCreditPaidOff
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Self-contained background engine enabling live cache refresh, installment payment recording
 * (Cloud Firestore + optimistic offline cache), and bounded-timeout Bluetooth ESC/POS thermal
 * receipt printing directly inside the Home Screen AppWidget without launching MainActivity.
 */
object WidgetPaymentProcessor {

    private const val BT_PRINT_TIMEOUT_MS = 7_000L

    data class ProcessOutcome(
        val success: Boolean,
        val receipt: WidgetReceiptRecord? = null,
        val message: String
    )

    suspend fun refreshSnapshotFromCacheOrFirestore(context: Context): Boolean {
        val appCtx = context.applicationContext
        return runCatching {
            runCatching { configureAppCheck(appCtx, null) }
            val wsCtx = resolveEffectiveWorkspaceContext(appCtx)
            val wsId = wsCtx.workspaceId
            if (wsId.isBlank()) return@runCatching false

            val db = FirestoreProvider.getActiveBusinessDatabase(appCtx)
            val hydratedCtx = hydrateStoreProfileFromFirestore(appCtx, db, wsCtx)
            val appMode = AppCustomizationStore.readSyncAppMode(appCtx)
            val hideBalances = AppCustomizationStore.readSyncAppearance(appCtx).hideBalancesOnDashboard
            val netOnline = NetworkSyncMonitor(appCtx).checkCurrentlyOnline()

            val creditsRef = db.collection("users").document(wsId).collection("credits")
            val snap = withTimeoutOrNull(800L) {
                runCatching { creditsRef.get(Source.CACHE).await() }.getOrNull()
            }?.takeIf { !it.isEmpty }
                ?: if (netOnline && !hydratedCtx.isLocalMasterSession) {
                    withTimeoutOrNull(2_500L) {
                        runCatching { creditsRef.get().await() }.getOrNull()
                    }
                } else {
                    null
                } ?: return@runCatching false

            val allCredits = snap.documents.mapNotNull { doc ->
                runCatching { doc.toObject(CreditContract::class.java)?.copy(id = doc.id) }.getOrNull()
            }
            val modeCredits = allCredits.filter { it.appModeEnum() == appMode }
            val outstanding = modeCredits
                .filter { !isCreditPaidOff(it) }
                .sumOf { it.remainingBalance.coerceAtLeast(0L) }

            HomePaymentWidgetStore.saveResolvedCacheSnapshot(
                context = appCtx,
                credits = modeCredits,
                isHutangMode = appMode == AppOperatingMode.HUTANG_PIUTANG,
                totalOutstandingReceivables = outstanding,
                hideBalances = hideBalances,
                wsCtx = hydratedCtx
            )
            true
        }.getOrDefault(false)
    }

    suspend fun executePayment(
        context: Context,
        appWidgetId: Int,
        printAfterPay: Boolean
    ): ProcessOutcome {
        val appCtx = context.applicationContext
        val snapshot = HomePaymentWidgetStore.loadSnapshot(appCtx)
        val state = HomePaymentWidgetStore.loadInteractiveState(appCtx, appWidgetId)
        val row = HomePaymentWidgetStore.findRow(snapshot, state.selectedCreditId)
            ?: return ProcessOutcome(
                success = false,
                message = "Data tagihan tidak ditemukan atau sudah lunas."
            )

        val activeAuth = FirestoreProvider.getActiveBusinessAuth(appCtx)
        val wsCtx = resolveEffectiveWorkspaceContext(appCtx, row)
        val authUser = runCatching { activeAuth.currentUser ?: Firebase.auth.currentUser }.getOrNull()
        val isLocalMaster = wsCtx.isLocalMasterSession ||
            (authUser == null && wsCtx.currentUserId == StaffAuthConstants.LOCAL_MASTER_UID)

        if (authUser == null && !isLocalMaster) {
            return ProcessOutcome(
                success = false,
                message = "Sesi akun belum aktif. Ketuk ikon pojok kanan atas untuk masuk."
            )
        }

        val amountPaid = row.amountForSelection(state.multiplier, state.payFullRemaining)
        if (amountPaid <= 0L) {
            return ProcessOutcome(
                success = false,
                message = "Nominal pembayaran harus lebih dari Rp 0."
            )
        }

        runCatching { configureAppCheck(appCtx, null) }
        val db = FirestoreProvider.getActiveBusinessDatabase(appCtx)
        val netMonitor = NetworkSyncMonitor(appCtx)
        val fallbackUid = if (isLocalMaster) {
            wsCtx.currentUserId.ifBlank { StaffAuthConstants.LOCAL_MASTER_UID }
        } else {
            null
        }
        val fallbackEmail = if (isLocalMaster) wsCtx.actorEmail else null

        val repository = BukuKreditRepository(
            db = db,
            auth = activeAuth,
            isOnlineProvider = { netMonitor.checkCurrentlyOnline() },
            fallbackLocalUid = fallbackUid,
            fallbackLocalEmail = fallbackEmail
        )

        val contract = row.toCreditContract()
        val targetUserId = wsCtx.workspaceId
            .ifBlank { contract.userId }
            .ifBlank { authUser?.uid.orEmpty() }
            .ifBlank { fallbackUid.orEmpty() }

        if (targetUserId.isBlank()) {
            return ProcessOutcome(
                success = false,
                message = "Workspace belum tersinkron. Ketuk ikon pojok kanan atas."
            )
        }

        val ownerAccountId = contract.ownerAccountId
            .ifBlank { wsCtx.ownerAccountId }
            .ifBlank { StaffAuthConstants.SUPER_USER_ACCOUNT_ID }

        val noteText = if (state.payFullRemaining || amountPaid >= contract.remainingBalance) {
            "Pelunasan via Widget"
        } else {
            "Bayar via Widget"
        }

        val calculatorRates = com.bukukredit.bukukredit.data.preferences.AppCustomizationStore(appCtx).calculatorRatesFlow.value

        val payResult = repository.recordInstallmentPayment(
            userId = targetUserId,
            ownerAccountId = ownerAccountId,
            credit = contract,
            amountPaid = amountPaid,
            paymentMethod = state.paymentMethod,
            notes = noteText,
            recordedByAccountId = wsCtx.actorAccountId,
            actorNameOverride = wsCtx.actorDisplayName,
            calculatorRates = calculatorRates
        )

        val entry = payResult.getOrElse { err ->
            return ProcessOutcome(
                success = false,
                message = err.localizedMessage ?: "Gagal mencatat pembayaran."
            )
        }

        // Update local widget snapshot immediately so totals and row list update live
        HomePaymentWidgetStore.applyLocalPaymentToSnapshot(
            context = appCtx,
            creditId = row.creditId,
            entry = entry
        )

        val hydratedCtx = hydrateStoreProfileFromFirestore(appCtx, db, wsCtx.copy(workspaceId = targetUserId))
        val profile = hydratedCtx.toReceiptProfile()
        val baseContractAfterPenalty = LatePenaltyEngine.evaluate(contract, calculatorRates)?.let { calc ->
            LatePenaltyEngine.applyToContract(contract, calc)
        } ?: contract
        val postPayContract = baseContractAfterPenalty.copy(
            paidInstallments = entry.installmentNumber.coerceAtMost(baseContractAfterPenalty.totalInstallments.coerceAtLeast(1L)),
            paidInstallmentsAmount = baseContractAfterPenalty.paidInstallmentsAmount + entry.amount,
            remainingBalance = entry.remainingAfterPayment,
            nextDueDateMillis = entry.nextDueDateMillis.takeIf { it > 0L } ?: baseContractAfterPenalty.nextDueDateMillis,
            finalDueDateMillis = entry.finalDueDateMillis.takeIf { it > 0L } ?: baseContractAfterPenalty.effectiveFinalDueDateMillis()
        )

        val (printedOk, printerStatusMsg) = if (printAfterPay) {
            printEntryOverBluetooth(
                context = appCtx,
                entry = entry,
                profile = profile,
                relatedCredit = postPayContract
            )
        } else {
            false to "Pembayaran tersimpan. Siap dicetak kapan saja."
        }

        val receiptRecord = WidgetReceiptRecord.fromPaymentResult(
            entry = entry,
            credit = postPayContract,
            storeName = profile.storeName,
            printerMessage = printerStatusMsg,
            printedSuccessfully = printedOk,
            storePhone = profile.storePhone,
            storeAddress = profile.storeAddress,
            receiptFooterNote = profile.receiptFooterNote
        )
        HomePaymentWidgetStore.saveLastReceipt(appCtx, receiptRecord)

        val bannerMessage = when {
            printAfterPay && printedOk -> "Berhasil bayar & $printerStatusMsg"
            printAfterPay -> "Pembayaran tercatat. $printerStatusMsg"
            entry.remainingAfterPayment == 0L -> "Pembayaran LUNAS berhasil dicatat!"
            else -> "Pembayaran berhasil dicatat!"
        }

        return ProcessOutcome(
            success = true,
            receipt = receiptRecord,
            message = bannerMessage
        )
    }

    suspend fun reprintLastReceipt(context: Context): ProcessOutcome {
        val appCtx = context.applicationContext
        val lastReceipt = HomePaymentWidgetStore.loadLastReceipt(appCtx)
            ?: return ProcessOutcome(
                success = false,
                message = "Belum ada struk transaksi untuk dicetak."
            )
        val baseCtx = resolveEffectiveWorkspaceContext(appCtx)
        val effectiveWsId = baseCtx.workspaceId.ifBlank { lastReceipt.userId }
        val wsCtx = runCatching {
            val db = FirestoreProvider.getActiveBusinessDatabase(appCtx)
            hydrateStoreProfileFromFirestore(appCtx, db, baseCtx.copy(workspaceId = effectiveWsId))
        }.getOrDefault(baseCtx)
        val profile = lastReceipt.toReceiptProfile(wsCtx)
        val entry = lastReceipt.toCashflowEntry()
        val contract = lastReceipt.toRelatedCreditContract()

        val (printedOk, printerMsg) = printEntryOverBluetooth(
            context = appCtx,
            entry = entry,
            profile = profile,
            relatedCredit = contract
        )

        val updatedReceipt = lastReceipt.copy(
            storeName = profile.storeName,
            storePhone = profile.storePhone,
            storeAddress = profile.storeAddress,
            receiptFooterNote = profile.receiptFooterNote,
            printerMessage = printerMsg,
            printedSuccessfully = printedOk
        )
        HomePaymentWidgetStore.saveLastReceipt(appCtx, updatedReceipt)

        return ProcessOutcome(
            success = printedOk,
            receipt = updatedReceipt,
            message = printerMsg
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun cyclePairedPrinter(context: Context): Result<BluetoothPrinterInfo> {
        val appCtx = context.applicationContext
        val printerManager = BluetoothPrinterManager(appCtx)
        return try {
            if (!printerManager.isBluetoothSupported()) {
                return Result.failure(IllegalStateException("Perangkat tidak mendukung Bluetooth."))
            }
            if (!printerManager.hasPermissions()) {
                return Result.failure(IllegalStateException("Izin Bluetooth belum aktif. Atur izin di aplikasi."))
            }
            if (!printerManager.isBluetoothEnabled()) {
                return Result.failure(IllegalStateException("Bluetooth HP sedang mati. Nyalakan Bluetooth terlebih dahulu."))
            }
            val paired = getSortedPairedPrinters(appCtx)
            if (paired.isEmpty()) {
                return Result.failure(IllegalStateException("Belum ada printer terpasang. Pasangkan printer di Bluetooth HP."))
            }
            val currentAddr = printerManager.settingsFlow.value.savedPrinter?.address
            val currentIdx = paired.indexOfFirst { it.address.equals(currentAddr, ignoreCase = true) }
            val nextDevice = paired[(currentIdx + 1) % paired.size]
            val chosen = nextDevice.toPrinterInfo()
            printerManager.savePreferredPrinter(chosen)
            Result.success(chosen)
        } finally {
            runCatching { printerManager.release() }
        }
    }

    fun currentSavedPrinterLabel(context: Context): String {
        val printer = BluetoothPrinterManager.readSavedPrinterSync(context)
        return printer?.name?.takeIf { it.isNotBlank() }
            ?: "Belum dipilih (ketuk Ganti)"
    }

    private fun resolveEffectiveWorkspaceContext(
        context: Context,
        row: HomeWidgetCreditRow? = null
    ): WidgetWorkspaceContext {
        val stored = HomePaymentWidgetStore.loadWorkspaceContext(context)
        val staffSession = AppCustomizationStore.readSyncStaffSession(context)
        val authUser = runCatching {
            FirestoreProvider.getActiveBusinessAuth(context).currentUser ?: Firebase.auth.currentUser
        }.getOrNull()

        val resolvedUid = stored.currentUserId
            .ifBlank { authUser?.uid.orEmpty() }
            .ifBlank { staffSession.firebaseUid }

        val resolvedWsId = stored.workspaceId
            .ifBlank { row?.userId.orEmpty() }
            .ifBlank { LocalFirstDeltaSyncEngine.getLastResolvedWorkspaceId(resolvedUid) }
            .ifBlank { resolvedUid }

        val resolvedOwnerId = stored.ownerAccountId
            .ifBlank { row?.ownerAccountId.orEmpty() }
            .ifBlank {
                when (staffSession.role) {
                    WorkspaceRole.SUPER_USER -> StaffAuthConstants.SUPER_USER_ACCOUNT_ID
                    WorkspaceRole.USER -> staffSession.staffAccountId.ifBlank { StaffAuthConstants.SUPER_USER_ACCOUNT_ID }
                    WorkspaceRole.COLEKTOR -> staffSession.parentAccountId.ifBlank { StaffAuthConstants.SUPER_USER_ACCOUNT_ID }
                }
            }

        val resolvedActorId = stored.actorAccountId
            .ifBlank { staffSession.staffAccountId.ifBlank { StaffAuthConstants.SUPER_USER_ACCOUNT_ID } }

        val resolvedActorName = stored.actorDisplayName
            .ifBlank { staffSession.displayName }
            .ifBlank { authUser?.displayName.orEmpty() }
            .ifBlank { "Petugas" }

        val isLocalMaster = stored.isLocalMasterSession ||
            (authUser == null && staffSession.firebaseUid == StaffAuthConstants.LOCAL_MASTER_UID)

        return stored.copy(
            workspaceId = resolvedWsId,
            ownerAccountId = resolvedOwnerId,
            actorAccountId = resolvedActorId,
            actorDisplayName = resolvedActorName,
            currentUserId = resolvedUid,
            actorEmail = stored.actorEmail.ifBlank { authUser?.email.orEmpty() },
            isLocalMasterSession = isLocalMaster
        )
    }

    private suspend fun hydrateStoreProfileFromFirestore(
        context: Context,
        db: com.google.firebase.firestore.FirebaseFirestore,
        baseCtx: WidgetWorkspaceContext
    ): WidgetWorkspaceContext {
        val wsId = baseCtx.workspaceId
        if (wsId.isBlank()) return baseCtx
        val needsStoreInfo = baseCtx.storeName.isBlank() ||
            baseCtx.storeName == "BukuKredit" ||
            baseCtx.storePhone.isBlank() ||
            baseCtx.storeAddress.isBlank()
        val userDocRef = db.collection("users").document(wsId)
        val profileSnap = withTimeoutOrNull(600L) {
            runCatching { userDocRef.get(Source.CACHE).await() }.getOrNull()
        }?.takeIf { it.exists() }
            ?: if (needsStoreInfo && !baseCtx.isLocalMasterSession && NetworkSyncMonitor(context).checkCurrentlyOnline()) {
                withTimeoutOrNull(1_500L) {
                    runCatching { userDocRef.get().await() }.getOrNull()
                }
            } else {
                null
            }

        val profile = profileSnap?.let { runCatching { it.toObject(UserProfile::class.java) }.getOrNull() }
            ?: return baseCtx

        val merged = baseCtx.copy(
            storeName = profile.storeName.takeIf { it.isNotBlank() } ?: baseCtx.storeName,
            storePhone = profile.storePhone.takeIf { it.isNotBlank() } ?: baseCtx.storePhone,
            storeAddress = profile.storeAddress.takeIf { it.isNotBlank() } ?: baseCtx.storeAddress,
            receiptFooterNote = profile.receiptFooterNote.takeIf { it.isNotBlank() }
                ?: baseCtx.receiptFooterNote.ifBlank { WidgetWorkspaceContext.DEFAULT_WIDGET_RECEIPT_FOOTER }
        )
        HomePaymentWidgetStore.saveWorkspaceContext(context, merged)
        return merged
    }

    @SuppressLint("MissingPermission")
    private suspend fun printEntryOverBluetooth(
        context: Context,
        entry: CashflowEntry,
        profile: UserProfile,
        relatedCredit: CreditContract
    ): Pair<Boolean, String> {
        val printerManager = BluetoothPrinterManager(context)
        return try {
            if (!printerManager.isBluetoothSupported()) {
                return false to "Perangkat tidak mendukung Bluetooth."
            }
            if (!printerManager.hasPermissions()) {
                return false to "Izin Bluetooth belum aktif."
            }
            if (!printerManager.isBluetoothEnabled()) {
                return false to "Bluetooth HP mati. Nyalakan lalu tekan Cetak Lagi."
            }

            var targetPrinter = printerManager.settingsFlow.value.savedPrinter
            if (targetPrinter == null) {
                val paired = getSortedPairedPrinters(context)
                val autoPicked = paired.firstOrNull { it.isLikelyPrinter } ?: paired.firstOrNull()
                if (autoPicked != null) {
                    targetPrinter = autoPicked.toPrinterInfo()
                    printerManager.savePreferredPrinter(targetPrinter)
                }
            }

            if (targetPrinter == null) {
                return false to "Belum ada printer terpasang. Pasangkan printer di Bluetooth HP."
            }

            val receiptPrefs = AppCustomizationStore.readSyncReceiptDisplay(context)
            val printJob = CoroutineScope(SupervisorJob() + Dispatchers.IO).async {
                printerManager.printReceipt(
                    printerAddress = targetPrinter.address,
                    entry = entry,
                    profile = profile,
                    relatedCredit = relatedCredit,
                    nextDueDateMillis = entry.nextDueDateMillis,
                    receiptPrefs = receiptPrefs
                )
            }
            val result = withTimeoutOrNull(BT_PRINT_TIMEOUT_MS) {
                printJob.await()
            }
            if (result == null) {
                printJob.cancel()
                return false to "Koneksi ke ${targetPrinter.name} timeout. Pastikan printer menyala lalu tekan Cetak Lagi."
            }
            result.fold(
                onSuccess = { true to "Struk tercetak ke ${targetPrinter.name}" },
                onFailure = { err ->
                    false to (err.localizedMessage ?: "Gagal terhubung ke ${targetPrinter.name}")
                }
            )
        } finally {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching { printerManager.release() }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun getSortedPairedPrinters(context: Context): List<DiscoveredBluetoothDevice> {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return emptyList()
        val adapter = manager.adapter ?: return emptyList()
        val bonded = runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
        val items = bonded.mapNotNull { dev ->
            val addr = dev.address ?: return@mapNotNull null
            val name = runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Perangkat Bluetooth"
            val major = runCatching { dev.bluetoothClass?.majorDeviceClass }.getOrNull()
            DiscoveredBluetoothDevice(
                name = name,
                address = addr,
                isBonded = true,
                isLikelyPrinter = BluetoothThermalPrinterService.isLikelyThermalPrinter(name, major)
            )
        }
        return BluetoothThermalPrinterService.sortDevices(items)
    }
}
