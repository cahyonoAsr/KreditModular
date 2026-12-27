package com.bukukredit.bukukredit.widget

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import com.bukukredit.bukukredit.data.firebase.BukuKreditRepository
import com.bukukredit.bukukredit.data.firebase.FirestoreProvider
import com.bukukredit.bukukredit.data.firebase.NetworkSyncMonitor
import com.bukukredit.bukukredit.data.firebase.configureAppCheck
import com.bukukredit.bukukredit.data.model.CashflowEntry
import com.bukukredit.bukukredit.data.model.CreditContract
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.data.model.UserProfile
import com.bukukredit.bukukredit.data.preferences.AppCustomizationStore
import com.bukukredit.bukukredit.service.BluetoothPrinterInfo
import com.bukukredit.bukukredit.service.BluetoothPrinterManager
import com.bukukredit.bukukredit.service.BluetoothThermalPrinterService
import com.bukukredit.bukukredit.service.DiscoveredBluetoothDevice
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

/**
 * Self-contained background engine enabling full installment payment recording (Cloud Firestore
 * + optimistic offline cache) and Bluetooth ESC/POS thermal receipt printing directly from the
 * Home Screen AppWidget without launching MainActivity.
 */
object WidgetPaymentProcessor {

    data class ProcessOutcome(
        val success: Boolean,
        val receipt: WidgetReceiptRecord? = null,
        val message: String
    )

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

        val wsCtx = HomePaymentWidgetStore.loadWorkspaceContext(appCtx)
        val authUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val isLocalMaster = wsCtx.isLocalMasterSession ||
            (authUser == null && wsCtx.currentUserId == StaffAuthConstants.LOCAL_MASTER_UID)

        if (authUser == null && !isLocalMaster) {
            return ProcessOutcome(
                success = false,
                message = "Sesi akun belum aktif. Ketuk tombol buka aplikasi di pojok kanan atas."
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
        val db = FirestoreProvider.getDatabase(appCtx)
        val netMonitor = NetworkSyncMonitor(appCtx)
        val fallbackUid = if (isLocalMaster) {
            wsCtx.currentUserId.ifBlank { StaffAuthConstants.LOCAL_MASTER_UID }
        } else {
            null
        }
        val fallbackEmail = if (isLocalMaster) wsCtx.actorEmail else null

        val repository = BukuKreditRepository(
            db = db,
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
                message = "Workspace belum tersinkron. Ketuk tombol buka aplikasi di pojok kanan atas."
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

        val payResult = repository.recordInstallmentPayment(
            userId = targetUserId,
            ownerAccountId = ownerAccountId,
            credit = contract,
            amountPaid = amountPaid,
            paymentMethod = state.paymentMethod,
            notes = noteText,
            recordedByAccountId = wsCtx.actorAccountId,
            actorNameOverride = wsCtx.actorDisplayName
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

        val profile = wsCtx.toReceiptProfile()
        val (printedOk, printerStatusMsg) = if (printAfterPay) {
            printEntryOverBluetooth(
                context = appCtx,
                entry = entry,
                profile = profile,
                relatedCredit = contract
            )
        } else {
            false to "Pembayaran tersimpan. Siap dicetak kapan saja."
        }

        val receiptRecord = WidgetReceiptRecord.fromPaymentResult(
            entry = entry,
            credit = contract,
            storeName = profile.storeName,
            printerMessage = printerStatusMsg,
            printedSuccessfully = printedOk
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
        val wsCtx = HomePaymentWidgetStore.loadWorkspaceContext(appCtx)
        val profile = wsCtx.toReceiptProfile().copy(
            storeName = lastReceipt.storeName.ifBlank { wsCtx.storeName }
        )
        val entry = lastReceipt.toCashflowEntry()
        val contract = lastReceipt.toRelatedCreditContract()

        val (printedOk, printerMsg) = printEntryOverBluetooth(
            context = appCtx,
            entry = entry,
            profile = profile,
            relatedCredit = contract
        )

        val updatedReceipt = lastReceipt.copy(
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
                return Result.failure(IllegalStateException("Izin Bluetooth belum aktif. Buka izin lewat tombol di pojok kanan atas."))
            }
            if (!printerManager.isBluetoothEnabled()) {
                return Result.failure(IllegalStateException("Bluetooth HP sedang mati. Nyalakan Bluetooth terlebih dahulu."))
            }
            val paired = getSortedPairedPrinters(appCtx)
            if (paired.isEmpty()) {
                return Result.failure(IllegalStateException("Belum ada printer Bluetooth terpasang. Pasangkan printer di pengaturan Bluetooth HP."))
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
        val printer = runCatching {
            BluetoothPrinterManager(context.applicationContext).settingsFlow.value.savedPrinter
        }.getOrNull()
        return printer?.name?.takeIf { it.isNotBlank() }
            ?: "Belum dipilih (ketuk Ganti)"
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
            val result = printerManager.printReceipt(
                printerAddress = targetPrinter.address,
                entry = entry,
                profile = profile,
                relatedCredit = relatedCredit,
                nextDueDateMillis = entry.nextDueDateMillis,
                receiptPrefs = receiptPrefs
            )
            result.fold(
                onSuccess = { true to "Struk tercetak ke ${targetPrinter.name}" },
                onFailure = { err ->
                    false to (err.localizedMessage ?: "Gagal terhubung ke ${targetPrinter.name}")
                }
            )
        } finally {
            runCatching { printerManager.release() }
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
