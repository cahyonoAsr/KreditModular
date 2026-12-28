package com.bukukredit.bukukredit.data.firebase

import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.data.model.CashDirection
import com.bukukredit.bukukredit.data.model.ContractType
import com.bukukredit.bukukredit.data.model.CreditStatus
import com.bukukredit.bukukredit.data.model.EntryType
import com.bukukredit.bukukredit.data.model.FormatUtils
import com.bukukredit.bukukredit.data.model.InstallmentFrequency
import com.bukukredit.bukukredit.data.model.PaymentMethod
import com.bukukredit.bukukredit.data.model.RegionCatalog
import com.bukukredit.bukukredit.data.model.StaffAllowedAppMode
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import org.json.JSONArray
import org.json.JSONObject

data class RestoreDocumentOp(
    val collection: String,
    val docId: String,
    val fields: Map<String, Any>,
    val estimatedBytes: Int
)

data class RestorePlan(
    val profileUpdates: Map<String, Any>,
    val documents: List<RestoreDocumentOp>,
    val skippedInvalidCount: Int
)

data class RestoreExecutionSummary(
    val restoredCount: Int,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val savedOfflinePendingSync: Boolean = false
)

/**
 * Parses and sanitizes backup JSON into payloads strictly aligned with `firestore.rules`
 * and chunks writes by both document count and estimated payload bytes so Firestore never
 * rejects or rolls back a restore batch.
 */
object BackupRestoreSanitizer {
    const val COLLECTION_CUSTOMERS = "customers"
    const val COLLECTION_PRODUCTS = "products"
    const val COLLECTION_CREDITS = "credits"
    const val COLLECTION_PAYMENTS = "payments"
    const val COLLECTION_STAFF_ACCOUNTS = "staffAccounts"

    // Conservative caps well below Firestore's 500-op and 10 MiB WriteBatch limits
    const val MAX_OPS_PER_BATCH = 40
    const val MAX_BYTES_PER_BATCH = 3_000_000

    private val VALID_DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
    private val INVALID_DOC_ID_CHAR_REGEX = Regex("[^a-zA-Z0-9_\\-]")

    fun parseAndBuildPlan(
        workspaceId: String,
        actorUid: String,
        rawJsonText: String,
        nowMillis: Long = System.currentTimeMillis()
    ): RestorePlan {
        require(workspaceId.isNotBlank()) { "Workspace aktif tidak valid." }
        require(actorUid.isNotBlank()) { "Pengguna belum terautentikasi." }

        val cleanedJson = rawJsonText
            .removePrefix("\uFEFF")
            .trim()
        require(cleanedJson.isNotEmpty()) { "File backup kosong." }

        val root = JSONObject(cleanedJson)
        val ops = mutableListOf<RestoreDocumentOp>()
        var skipped = 0

        // 1. Customers
        val customerIdMap = HashMap<String, String>()
        val custArr = root.optJSONArray(COLLECTION_CUSTOMERS) ?: JSONArray()
        for (i in 0 until custArr.length()) {
            val obj = custArr.optJSONObject(i)
            if (obj == null) {
                skipped++
                continue
            }
            val rawId = obj.optCleanString("id")
            val docId = sanitizeDocId(rawId, "restored_cust_$i")
            if (rawId.isNotBlank()) {
                customerIdMap[rawId] = docId
            }

            val fields = linkedMapOf<String, Any>(
                "userId" to workspaceId,
                "ownerAccountId" to obj.optCleanString("ownerAccountId").take(128),
                "appMode" to AppOperatingMode.fromRaw(obj.optCleanString("appMode", AppOperatingMode.KREDIT.name)).name,
                "regionCode" to RegionCatalog.normalizeCode(obj.optCleanString("regionCode")),
                "name" to obj.optCleanString("name", "Pelanggan").trim().ifBlank { "Pelanggan" }.take(80),
                "ktpNumber" to obj.optCleanString("ktpNumber").take(32),
                "phone" to obj.optCleanString("phone").take(30),
                "address" to obj.optCleanString("address").take(200),
                "notes" to obj.optCleanString("notes").take(200),
                "facePhotoBase64" to obj.optCleanString("facePhotoBase64").take(250_000),
                "ktpPhotoBase64" to obj.optCleanString("ktpPhotoBase64").take(300_000),
                "signatureBase64" to obj.optCleanString("signatureBase64").take(120_000)
            )
            obj.optCleanString("googleEmail").take(120).takeIf { it.isNotBlank() }?.let {
                fields["googleEmail"] = it
            }
            obj.optCleanString("googleUid").take(128).takeIf { it.isNotBlank() }?.let {
                fields["googleUid"] = it
            }
            if (obj.has("creditLimitRupiah") && !obj.isNull("creditLimitRupiah")) {
                fields["creditLimitRupiah"] = obj.optLong("creditLimitRupiah", 0L).coerceIn(0L, 10_000_000_000L)
            }
            if (obj.has("onlinePortalEnabled") && !obj.isNull("onlinePortalEnabled")) {
                fields["onlinePortalEnabled"] = obj.optBoolean("onlinePortalEnabled", false)
            }

            ops.add(
                RestoreDocumentOp(
                    collection = COLLECTION_CUSTOMERS,
                    docId = docId,
                    fields = fields,
                    estimatedBytes = estimatePayloadBytes(fields)
                )
            )
        }

        // 2. Products
        val productIdMap = HashMap<String, String>()
        val prodArr = root.optJSONArray(COLLECTION_PRODUCTS) ?: JSONArray()
        for (i in 0 until prodArr.length()) {
            val obj = prodArr.optJSONObject(i)
            if (obj == null) {
                skipped++
                continue
            }
            val rawId = obj.optCleanString("id")
            val docId = sanitizeDocId(rawId, "restored_prod_$i")
            if (rawId.isNotBlank()) {
                productIdMap[rawId] = docId
            }

            val rawMargin = obj.optDouble("creditMarginPercent", 20.0)
            val safeMargin = if (rawMargin.isFinite()) rawMargin.coerceIn(0.0, 1000.0) else 20.0
            val fields = linkedMapOf<String, Any>(
                "userId" to workspaceId,
                "ownerAccountId" to obj.optCleanString("ownerAccountId").take(128),
                "appMode" to AppOperatingMode.fromRaw(obj.optCleanString("appMode", AppOperatingMode.KREDIT.name)).name,
                "regionCode" to RegionCatalog.normalizeCode(obj.optCleanString("regionCode")),
                "name" to obj.optCleanString("name", "Barang").trim().ifBlank { "Barang" }.take(100),
                "category" to obj.optCleanString("category", "Umum").take(60),
                "cashPrice" to obj.optLong("cashPrice", 0L).coerceAtLeast(0L),
                "creditMarginPercent" to safeMargin,
                "defaultCreditPrice" to obj.optLong("defaultCreditPrice", 0L).coerceAtLeast(0L),
                "stock" to obj.optLong("stock", 0L).coerceAtLeast(0L),
                "photoBase64" to obj.optCleanString("photoBase64").take(250_000)
            )

            ops.add(
                RestoreDocumentOp(
                    collection = COLLECTION_PRODUCTS,
                    docId = docId,
                    fields = fields,
                    estimatedBytes = estimatePayloadBytes(fields)
                )
            )
        }

        // 3. Credits
        val creditIdMap = HashMap<String, String>()
        val credArr = root.optJSONArray(COLLECTION_CREDITS) ?: JSONArray()
        for (i in 0 until credArr.length()) {
            val obj = credArr.optJSONObject(i)
            if (obj == null) {
                skipped++
                continue
            }
            val rawId = obj.optCleanString("id")
            val docId = sanitizeDocId(rawId, "restored_cred_$i")
            if (rawId.isNotBlank()) {
                creditIdMap[rawId] = docId
            }

            val totalPrice = obj.optLong("totalPrice", 1L).coerceAtLeast(1L)
            val dp = obj.optLong("downPayment", 0L).coerceIn(0L, totalPrice)
            val restoredType = ContractType.fromRaw(obj.optCleanString("contractType", ContractType.KREDIT.name))
            val restoredModeRaw = obj.optCleanString("appMode")
            val restoredMode = if (restoredModeRaw.isNotBlank()) {
                AppOperatingMode.fromRaw(restoredModeRaw)
            } else if (restoredType == ContractType.HUTANG) {
                AppOperatingMode.HUTANG_PIUTANG
            } else {
                AppOperatingMode.KREDIT
            }

            val rawCustomerId = obj.optCleanString("customerId", "unknown")
            val mappedCustomerId = (customerIdMap[rawCustomerId] ?: rawCustomerId).trim().ifBlank { "unknown" }.take(128)
            val rawProductId = obj.optCleanString("productId", "unknown")
            val mappedProductId = (productIdMap[rawProductId] ?: rawProductId).trim().ifBlank { "unknown" }.take(128)
            val startMillis = obj.optLong("startDateMillis", nowMillis).let { if (it > 0L) it else nowMillis.coerceAtLeast(1L) }

            val fields = linkedMapOf<String, Any>(
                "userId" to workspaceId,
                "ownerAccountId" to obj.optCleanString("ownerAccountId").take(128),
                "assignedCollectorId" to obj.optCleanString("assignedCollectorId").take(128),
                "customerId" to mappedCustomerId,
                "customerName" to obj.optCleanString("customerName", "Pelanggan").trim().ifBlank { "Pelanggan" }.take(80),
                "customerPhone" to obj.optCleanString("customerPhone").take(30),
                "customerKtpNumber" to obj.optCleanString("customerKtpNumber").take(32),
                "productId" to mappedProductId,
                "productName" to obj.optCleanString("productName", "Barang").trim().ifBlank { "Barang" }.take(100),
                "contractType" to restoredType.name,
                "appMode" to restoredMode.name,
                "regionCode" to RegionCatalog.normalizeCode(obj.optCleanString("regionCode")),
                "totalPrice" to totalPrice,
                "downPayment" to dp,
                "principalFinanced" to obj.optLong("principalFinanced", totalPrice - dp).coerceAtLeast(0L),
                "frequency" to InstallmentFrequency.fromRaw(obj.optCleanString("frequency")).name,
                "totalInstallments" to obj.optLong("totalInstallments", 1L).coerceIn(1L, 3650L),
                "installmentAmount" to obj.optLong("installmentAmount", 1L).coerceAtLeast(1L),
                "paidInstallments" to obj.optLong("paidInstallments", 0L).coerceAtLeast(0L),
                "paidInstallmentsAmount" to obj.optLong("paidInstallmentsAmount", 0L).coerceAtLeast(0L),
                "remainingBalance" to obj.optLong("remainingBalance", 0L).coerceAtLeast(0L),
                "startDateMillis" to startMillis,
                "nextDueDateMillis" to obj.optLong("nextDueDateMillis", 0L).coerceAtLeast(0L),
                "finalDueDateMillis" to obj.optLong("finalDueDateMillis", 0L).coerceAtLeast(0L),
                "status" to CreditStatus.fromRaw(obj.optCleanString("status")).name,
                "handoverPhotoBase64" to obj.optCleanString("handoverPhotoBase64").take(250_000),
                "agreementTemplateId" to obj.optCleanString("agreementTemplateId", "FIDUSIA_KUHPERDATA").take(60),
                "agreementText" to obj.optCleanString("agreementText").take(6000),
                "customerSignatureBase64" to obj.optCleanString("customerSignatureBase64").take(120_000),
                "firstPartySignatureBase64" to obj.optCleanString("firstPartySignatureBase64").take(120_000),
                "witness1Name" to obj.optCleanString("witness1Name").take(80),
                "witness1SignatureBase64" to obj.optCleanString("witness1SignatureBase64").take(120_000),
                "witness2Name" to obj.optCleanString("witness2Name").take(80),
                "witness2SignatureBase64" to obj.optCleanString("witness2SignatureBase64").take(120_000),
                "agreementSignedAtMillis" to obj.optLong("agreementSignedAtMillis", 0L).coerceAtLeast(0L),
                "latePenaltyEnabled" to obj.optBoolean("latePenaltyEnabled", true),
                "latePenaltyPercent" to obj.optLong("latePenaltyPercent", 10L).coerceIn(0L, 500L),
                "latePenaltyRatePercent" to (obj.optDouble("latePenaltyRatePercent", 0.0).takeIf { !it.isNaN() && !it.isInfinite() } ?: 0.0).coerceIn(0.0, 500.0),
                "latePenaltyPeriodsApplied" to obj.optLong("latePenaltyPeriodsApplied", 0L).coerceIn(0L, 36500L),
                "latePenaltyAmount" to obj.optLong("latePenaltyAmount", 0L).coerceAtLeast(0L),
                "latePenaltyAppliedAtMillis" to obj.optLong("latePenaltyAppliedAtMillis", 0L).coerceAtLeast(0L)
            )
            obj.optCleanString("customerGoogleEmail").take(120).takeIf { it.isNotBlank() }?.let {
                fields["customerGoogleEmail"] = it
            }
            obj.optCleanString("customerGoogleUid").take(128).takeIf { it.isNotBlank() }?.let {
                fields["customerGoogleUid"] = it
            }

            ops.add(
                RestoreDocumentOp(
                    collection = COLLECTION_CREDITS,
                    docId = docId,
                    fields = fields,
                    estimatedBytes = estimatePayloadBytes(fields)
                )
            )
        }

        // 4. Payments
        // CRITICAL: firestore.rules enforces (!('recordedByUid' in incoming()) || incoming().recordedByUid == request.auth.uid).
        // Always stamp recordedByUid = actorUid so backups from older projects or other staff accounts pass security rules!
        val payArr = root.optJSONArray(COLLECTION_PAYMENTS) ?: JSONArray()
        for (i in 0 until payArr.length()) {
            val obj = payArr.optJSONObject(i)
            if (obj == null) {
                skipped++
                continue
            }
            val rawId = obj.optCleanString("id")
            val docId = sanitizeDocId(rawId, "restored_pay_$i")
            val receiptNum = obj.optCleanString("receiptNumber").trim()
                .ifBlank { FormatUtils.generateReceiptNumber() }
                .take(40)
            val paidAtMillis = obj.optLong("paidAtMillis", nowMillis).let { if (it > 0L) it else nowMillis.coerceAtLeast(1L) }
            val rawCreditId = obj.optCleanString("creditId")
            val mappedCreditId = (creditIdMap[rawCreditId] ?: rawCreditId).take(128)
            val rawCustomerId = obj.optCleanString("customerId")
            val mappedCustomerId = (customerIdMap[rawCustomerId] ?: rawCustomerId).take(128)

            val fields = linkedMapOf<String, Any>(
                "userId" to workspaceId,
                "ownerAccountId" to obj.optCleanString("ownerAccountId").take(128),
                "appMode" to AppOperatingMode.fromRaw(obj.optCleanString("appMode", AppOperatingMode.KREDIT.name)).name,
                "regionCode" to RegionCatalog.normalizeCode(obj.optCleanString("regionCode")),
                "recordedByUid" to actorUid.take(128),
                "recordedByAccountId" to obj.optCleanString("recordedByAccountId").take(128),
                "recordedByName" to obj.optCleanString("recordedByName").take(80),
                "receiptNumber" to receiptNum,
                "entryType" to EntryType.fromRaw(obj.optCleanString("entryType")).name,
                "direction" to CashDirection.fromRaw(obj.optCleanString("direction")).name,
                "creditId" to mappedCreditId,
                "customerId" to mappedCustomerId,
                "customerName" to obj.optCleanString("customerName").take(80),
                "productName" to obj.optCleanString("productName").take(100),
                "installmentNumber" to obj.optLong("installmentNumber", 0L).coerceAtLeast(0L),
                "totalInstallments" to obj.optLong("totalInstallments", 0L).coerceAtLeast(0L),
                "amount" to obj.optLong("amount", 1L).coerceAtLeast(1L),
                "remainingAfterPayment" to obj.optLong("remainingAfterPayment", 0L).coerceAtLeast(0L),
                "paymentMethod" to PaymentMethod.fromRaw(obj.optCleanString("paymentMethod")).name,
                "notes" to obj.optCleanString("notes").take(200),
                "paidAtMillis" to paidAtMillis,
                "nextDueDateMillis" to obj.optLong("nextDueDateMillis", 0L).coerceAtLeast(0L),
                "finalDueDateMillis" to obj.optLong("finalDueDateMillis", 0L).coerceAtLeast(0L)
            )
            obj.optCleanString("customerGoogleEmail").take(120).takeIf { it.isNotBlank() }?.let {
                fields["customerGoogleEmail"] = it
            }
            obj.optCleanString("customerGoogleUid").take(128).takeIf { it.isNotBlank() }?.let {
                fields["customerGoogleUid"] = it
            }

            ops.add(
                RestoreDocumentOp(
                    collection = COLLECTION_PAYMENTS,
                    docId = docId,
                    fields = fields,
                    estimatedBytes = estimatePayloadBytes(fields)
                )
            )
        }

        // 5. Staff accounts
        // firestore.rules isValidStaffAccount enforces:
        //   username: 2..60, passwordHash: 16..128, role in ['USER', 'COLEKTOR'], allowedRegionCodes <= 10
        val staffArr = root.optJSONArray(COLLECTION_STAFF_ACCOUNTS) ?: JSONArray()
        for (i in 0 until staffArr.length()) {
            val obj = staffArr.optJSONObject(i)
            if (obj == null) {
                skipped++
                continue
            }
            val rawId = obj.optCleanString("id")
            val docId = sanitizeDocId(rawId, "restored_staff_$i")
            val username = obj.optCleanString("username").trim().take(60)
            val passwordHash = obj.optCleanString("passwordHash").trim().take(128)
            val roleNormalized = when (obj.optCleanString("role").trim().uppercase()) {
                "USER" -> "USER"
                "COLEKTOR", "COLLECTOR" -> "COLEKTOR"
                else -> ""
            }
            if (username.length < 2 || passwordHash.length < 16 || roleNormalized.isBlank()) {
                skipped++
                continue
            }

            val rawRegionList = mutableListOf<String>()
            val regionArr = obj.optJSONArray("allowedRegionCodes")
            if (regionArr != null) {
                for (idx in 0 until regionArr.length()) {
                    if (!regionArr.isNull(idx)) {
                        rawRegionList.add(regionArr.optString(idx, ""))
                    }
                }
            }
            val normalizedRegions = RegionCatalog
                .normalizeCodeList(rawRegionList, obj.optCleanString("regionCode"))
                .take(10)

            val fields = linkedMapOf<String, Any>(
                "userId" to workspaceId,
                "username" to username,
                "passwordHash" to passwordHash,
                "displayName" to obj.optCleanString("displayName", username).trim().ifBlank { username }.take(80),
                "role" to roleNormalized,
                "parentAccountId" to obj.optCleanString("parentAccountId", StaffAuthConstants.SUPER_USER_ACCOUNT_ID).take(128),
                "phone" to obj.optCleanString("phone").take(30),
                "ktpNumber" to obj.optCleanString("ktpNumber").take(32),
                "address" to obj.optCleanString("address").take(200),
                "facePhotoBase64" to obj.optCleanString("facePhotoBase64").take(250_000),
                "ktpPhotoBase64" to obj.optCleanString("ktpPhotoBase64").take(300_000),
                "active" to obj.optBoolean("active", true),
                "canCreateCustomer" to obj.optBoolean("canCreateCustomer", true),
                "canEditCustomer" to obj.optBoolean("canEditCustomer", true),
                "canCreateProduct" to obj.optBoolean("canCreateProduct", true),
                "canCreateCredit" to obj.optBoolean("canCreateCredit", true),
                "canEditAgreement" to obj.optBoolean("canEditAgreement", true),
                "canCancelPayment" to obj.optBoolean("canCancelPayment", false),
                "canViewReports" to obj.optBoolean("canViewReports", true),
                "canExportBackup" to obj.optBoolean("canExportBackup", false),
                "canAddCollector" to obj.optBoolean("canAddCollector", true),
                "allowedAppMode" to StaffAllowedAppMode.fromRaw(
                    obj.optCleanString("allowedAppMode", StaffAllowedAppMode.KREDIT.name)
                ).name,
                "regionCode" to normalizedRegions.firstOrNull().orEmpty(),
                "allowedRegionCodes" to normalizedRegions
            )
            obj.optCleanString("googleEmail").take(120).takeIf { it.isNotBlank() }?.let {
                fields["googleEmail"] = it
            }

            ops.add(
                RestoreDocumentOp(
                    collection = COLLECTION_STAFF_ACCOUNTS,
                    docId = docId,
                    fields = fields,
                    estimatedBytes = estimatePayloadBytes(fields)
                )
            )
        }

        // 6. Store profile metadata — strictly aligned with firestore.rules isValidUserProfile limits
        // (storeLogoBase64 <= 220000, receiptFooterNote <= 200, agreementTemplate <= 5000)
        val profileUpdates = linkedMapOf<String, Any>()
        root.optCleanString("storeName").trim().take(80).takeIf { it.isNotBlank() }?.let {
            profileUpdates["storeName"] = it
        }
        root.optCleanString("storePhone").trim().take(30).takeIf { it.isNotBlank() }?.let {
            profileUpdates["storePhone"] = it
        }
        root.optCleanString("storeAddress").trim().take(200).takeIf { it.isNotBlank() }?.let {
            profileUpdates["storeAddress"] = it
        }
        root.optCleanString("receiptFooterNote").trim().take(200).takeIf { it.isNotBlank() }?.let {
            profileUpdates["receiptFooterNote"] = it
        }
        root.optCleanString("agreementTemplate").trim().take(5000).takeIf { it.isNotBlank() }?.let {
            profileUpdates["agreementTemplate"] = it
        }
        root.optCleanString("storeLogoBase64").trim().take(220_000).takeIf { it.isNotBlank() }?.let {
            profileUpdates["storeLogoBase64"] = it
        }
        root.optCleanString("firstPartySignatureBase64").trim().take(120_000).takeIf { it.isNotBlank() }?.let {
            profileUpdates["firstPartySignatureBase64"] = it
        }
        root.optCleanString("defaultWitness1Name").trim().take(80).takeIf { it.isNotBlank() }?.let {
            profileUpdates["defaultWitness1Name"] = it
        }
        root.optCleanString("defaultWitness1SignatureBase64").trim().take(120_000).takeIf { it.isNotBlank() }?.let {
            profileUpdates["defaultWitness1SignatureBase64"] = it
        }
        root.optCleanString("defaultWitness2Name").trim().take(80).takeIf { it.isNotBlank() }?.let {
            profileUpdates["defaultWitness2Name"] = it
        }
        root.optCleanString("defaultWitness2SignatureBase64").trim().take(120_000).takeIf { it.isNotBlank() }?.let {
            profileUpdates["defaultWitness2SignatureBase64"] = it
        }

        val dedupedOps = LinkedHashMap<String, RestoreDocumentOp>(ops.size)
        for (op in ops) {
            dedupedOps["${op.collection}/${op.docId}"] = op
        }

        return RestorePlan(
            profileUpdates = profileUpdates,
            documents = dedupedOps.values.toList(),
            skippedInvalidCount = skipped
        )
    }

    /**
     * Groups restore operations into batches respecting BOTH Firestore's operation-count cap
     * and wire payload byte limit (avoiding 10 MiB WriteBatch rejections when photos are present).
     */
    fun chunkByOpsAndBytes(
        ops: List<RestoreDocumentOp>,
        maxOps: Int = MAX_OPS_PER_BATCH,
        maxBytes: Int = MAX_BYTES_PER_BATCH
    ): List<List<RestoreDocumentOp>> {
        if (ops.isEmpty()) return emptyList()
        val batches = mutableListOf<List<RestoreDocumentOp>>()
        var current = mutableListOf<RestoreDocumentOp>()
        var currentBytes = 0

        for (op in ops) {
            val opBytes = op.estimatedBytes.coerceAtLeast(256)
            if (current.isNotEmpty() && (current.size >= maxOps || currentBytes + opBytes > maxBytes)) {
                batches.add(current)
                current = mutableListOf()
                currentBytes = 0
            }
            current.add(op)
            currentBytes += opBytes
        }
        if (current.isNotEmpty()) {
            batches.add(current)
        }
        return batches
    }

    internal fun sanitizeDocId(rawId: String, fallbackId: String): String {
        val trimmed = rawId.trim()
        if (VALID_DOC_ID_REGEX.matches(trimmed)) return trimmed
        val cleaned = trimmed.replace(INVALID_DOC_ID_CHAR_REGEX, "_").trim('_').take(128)
        if (VALID_DOC_ID_REGEX.matches(cleaned)) return cleaned
        return fallbackId.take(128)
    }

    internal fun estimatePayloadBytes(fields: Map<String, Any>): Int {
        var total = 256 // document path & timestamp overhead
        for ((k, v) in fields) {
            total += k.length + 16
            total += when (v) {
                is String -> v.length
                is List<*> -> v.sumOf { (it?.toString()?.length ?: 4) + 8 }
                else -> 16
            }
        }
        return total
    }

    private fun JSONObject.optCleanString(key: String, default: String = ""): String {
        if (!has(key) || isNull(key)) return default
        val value = optString(key, default)
        return if (value == "null") default else value
    }
}
