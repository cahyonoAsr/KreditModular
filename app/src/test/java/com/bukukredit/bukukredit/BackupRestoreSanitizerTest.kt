package com.bukukredit.bukukredit

import com.bukukredit.bukukredit.data.firebase.BackupRestoreSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupRestoreSanitizerTest {

    @Test
    fun parseAndBuildPlan_rewritesPaymentRecordedByUidToCurrentActorAndFixesEmptyReceipt() {
        val backupJson = "\uFEFF" + """
            {
              "schemaVersion": 3,
              "storeName": "Toko Maju Jaya",
              "receiptFooterNote": "${"A".repeat(260)}",
              "agreementTemplate": "${"B".repeat(5600)}",
              "storeLogoBase64": "${"C".repeat(235000)}",
              "customers": [
                {
                  "id": "cust_1",
                  "name": "Budi Santoso",
                  "phone": "08123456789",
                  "address": null,
                  "notes": null
                }
              ],
              "products": [
                {
                  "id": "prod_1",
                  "name": "Kulkas 2 Pintu",
                  "category": "Elektronik",
                  "cashPrice": 2500000,
                  "creditMarginPercent": null,
                  "defaultCreditPrice": 3000000,
                  "stock": 3
                }
              ],
              "credits": [
                {
                  "id": "cred_1",
                  "customerId": "cust_1",
                  "customerName": "Budi Santoso",
                  "productId": "prod_1",
                  "productName": "Kulkas 2 Pintu",
                  "totalPrice": 3000000,
                  "downPayment": 500000,
                  "principalFinanced": 2500000,
                  "frequency": "MONTHLY",
                  "totalInstallments": 10,
                  "installmentAmount": 250000,
                  "paidInstallments": 1,
                  "paidInstallmentsAmount": 250000,
                  "remainingBalance": 2250000,
                  "startDateMillis": 1700000000000,
                  "status": "ACTIVE"
                }
              ],
              "payments": [
                {
                  "id": "pay_old_uid",
                  "recordedByUid": "old_project_uid_xyz",
                  "receiptNumber": "",
                  "entryType": "INSTALLMENT",
                  "direction": "IN",
                  "creditId": "cred_1",
                  "customerId": "cust_1",
                  "customerName": "Budi Santoso",
                  "productName": "Kulkas 2 Pintu",
                  "amount": 250000,
                  "paymentMethod": "TUNAI",
                  "paidAtMillis": 1700086400000
                },
                {
                  "id": "pay_empty_uid",
                  "recordedByUid": "",
                  "receiptNumber": "KW-001",
                  "entryType": "DOWN_PAYMENT",
                  "direction": "IN",
                  "creditId": "cred_1",
                  "customerId": "cust_1",
                  "customerName": "Budi Santoso",
                  "productName": "Kulkas 2 Pintu",
                  "amount": 500000,
                  "paymentMethod": "TRANSFER",
                  "paidAtMillis": 1700000000000
                }
              ],
              "staffAccounts": [
                {
                  "id": "staff_valid",
                  "username": "kolektor1",
                  "passwordHash": "0123456789abcdef0123456789abcdef",
                  "displayName": "Kolektor Satu",
                  "role": "COLEKTOR",
                  "allowedRegionCodes": ["W1","W2","W3","W4","W5","W6","W7","W8","W9","W10","W11","W12"]
                },
                {
                  "id": "staff_invalid_role",
                  "username": "boss",
                  "passwordHash": "0123456789abcdef0123456789abcdef",
                  "role": "SUPER_USER"
                },
                {
                  "id": "staff_short_hash",
                  "username": "ab",
                  "passwordHash": "short",
                  "role": "USER"
                }
              ]
            }
        """.trimIndent()

        val plan = BackupRestoreSanitizer.parseAndBuildPlan(
            workspaceId = "new_workspace_uid",
            actorUid = "new_actor_uid_123",
            rawJsonText = backupJson
        )

        // Profile fields strictly respect firestore.rules isValidUserProfile max sizes
        assertEquals(200, (plan.profileUpdates["receiptFooterNote"] as String).length)
        assertEquals(5000, (plan.profileUpdates["agreementTemplate"] as String).length)
        assertEquals(220_000, (plan.profileUpdates["storeLogoBase64"] as String).length)

        // JSON null values do not turn into literal "null"
        val customerOp = plan.documents.first { it.collection == BackupRestoreSanitizer.COLLECTION_CUSTOMERS }
        assertEquals("", customerOp.fields["address"])
        assertEquals("", customerOp.fields["notes"])

        // Product null margin stays finite and within 0..1000
        val productOp = plan.documents.first { it.collection == BackupRestoreSanitizer.COLLECTION_PRODUCTS }
        val margin = productOp.fields["creditMarginPercent"] as Double
        assertTrue(margin.isFinite() && margin in 0.0..1000.0)

        // Payments ALWAYS carry actorUid matching request.auth.uid and non-blank receiptNumber
        val paymentOps = plan.documents.filter { it.collection == BackupRestoreSanitizer.COLLECTION_PAYMENTS }
        assertEquals(2, paymentOps.size)
        for (pay in paymentOps) {
            assertEquals("new_actor_uid_123", pay.fields["recordedByUid"])
            val receipt = pay.fields["receiptNumber"] as String
            assertTrue("receiptNumber must be non-blank", receipt.isNotBlank())
            assertTrue("receiptNumber <= 40", receipt.length <= 40)
        }

        // Staff accounts: only valid USER/COLEKTOR with >=16-char hash kept, allowedRegionCodes capped at 10
        val staffOps = plan.documents.filter { it.collection == BackupRestoreSanitizer.COLLECTION_STAFF_ACCOUNTS }
        assertEquals(1, staffOps.size)
        assertEquals("staff_valid", staffOps.first().docId)
        @Suppress("UNCHECKED_CAST")
        val regions = staffOps.first().fields["allowedRegionCodes"] as List<String>
        assertEquals(10, regions.size)
        assertEquals(2, plan.skippedInvalidCount)
    }

    @Test
    fun chunkByOpsAndBytes_splitsPhotoHeavyBackupsBelowFirestoreBatchLimit() {
        val bigFace = "x".repeat(250_000)
        val bigKtp = "y".repeat(300_000)
        val customersJson = (0 until 25).joinToString(",") { idx ->
            """{"id":"cust_$idx","name":"Pelanggan $idx","facePhotoBase64":"$bigFace","ktpPhotoBase64":"$bigKtp"}"""
        }
        val plan = BackupRestoreSanitizer.parseAndBuildPlan(
            workspaceId = "ws_1",
            actorUid = "uid_1",
            rawJsonText = """{"customers":[$customersJson]}"""
        )

        val chunks = BackupRestoreSanitizer.chunkByOpsAndBytes(plan.documents)
        assertTrue("25 photo-heavy customers must split into multiple safe batches", chunks.size >= 5)
        for (chunk in chunks) {
            assertTrue(chunk.size <= BackupRestoreSanitizer.MAX_OPS_PER_BATCH)
            val totalBytes = chunk.sumOf { it.estimatedBytes }
            assertTrue("Each batch must stay below 3MB cap, got $totalBytes", totalBytes <= BackupRestoreSanitizer.MAX_BYTES_PER_BATCH)
        }
        assertEquals(25, chunks.sumOf { it.size })
    }

    @Test
    fun parseAndBuildPlan_deduplicatesDuplicateDocumentIds() {
        val plan = BackupRestoreSanitizer.parseAndBuildPlan(
            workspaceId = "ws_1",
            actorUid = "uid_1",
            rawJsonText = """
                {
                  "customers": [
                    {"id": "dup_1", "name": "Versi Lama"},
                    {"id": "dup_1", "name": "Versi Baru"}
                  ]
                }
            """.trimIndent()
        )
        assertEquals(1, plan.documents.size)
        assertEquals("Versi Baru", plan.documents.first().fields["name"])
        assertFalse(plan.documents.first().fields.containsKey("createdAt"))
    }
}
