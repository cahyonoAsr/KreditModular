package com.bukukredit.bukukredit

import android.content.Context
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.bukukredit.bukukredit.data.local.HybridDriveFolderCategory
import com.bukukredit.bukukredit.data.local.HybridMediaStorageMode
import com.bukukredit.bukukredit.data.local.HybridMediaVault
import com.bukukredit.bukukredit.data.model.StaffAuthConstants
import com.bukukredit.bukukredit.service.MasterEmailAlertForwarder
import com.bukukredit.bukukredit.service.SuperUserNotificationStateStore
import com.bukukredit.bukukredit.util.CustomerMediaUtils
import com.bukukredit.bukukredit.util.VectorSignatureCodec
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HybridMediaVaultAndVectorSignatureTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SuperUserNotificationStateStore.setActiveSignedInEmail("")
        HybridMediaVault.setActiveAccountEmail(context, "")
        HybridMediaVault.initialize(context)
        HybridMediaVault.saveConfig(
            context = context,
            mode = HybridMediaStorageMode.LOCAL_ONLY,
            driveAppsScriptUrl = "",
            driveSecretToken = "",
            vectorSignatureEnabled = true
        )
        // Clean vault directory for deterministic test runs
        File(context.filesDir, "media_vault").listFiles()?.forEach { it.delete() }
    }

    @After
    fun tearDown() {
        SuperUserNotificationStateStore.setActiveSignedInEmail("")
        HybridMediaVault.setActiveAccountEmail(context, "")
    }

    @Test
    fun vectorSignatureCodec_encodesCompactlyAndRendersBitmapAndPng() {
        val strokes = listOf(
            listOf(
                Offset(40f, 120f),
                Offset(90f, 80f),
                Offset(160f, 140f),
                Offset(240f, 95f),
                Offset(320f, 150f)
            ),
            listOf(
                Offset(120f, 190f),
                Offset(290f, 190f)
            )
        )

        val encoded = VectorSignatureCodec.encodeStrokes(strokes, 600f, 260f)
        assertTrue("Must start with vec_sig://v1;", VectorSignatureCodec.isVectorSignature(encoded))
        assertTrue("Vector signature must stay ultra-compact (< 1 KB), got ${encoded.length}", encoded.length < 1024)

        val parsed = VectorSignatureCodec.parse(encoded)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.normalizedStrokes.size)

        val bmp = VectorSignatureCodec.renderToBitmap(encoded)
        assertNotNull(bmp)
        assertEquals(600, bmp!!.width)
        assertEquals(260, bmp.height)
        bmp.recycle()

        val pngBytes = VectorSignatureCodec.renderToPngBytes(encoded)
        assertNotNull(pngBytes)
        assertTrue("Rendered PNG must be non-empty", pngBytes!!.isNotEmpty())
    }

    @Test
    fun customerMediaUtils_encodesSignatureAsVectorByDefault() {
        val strokes = listOf(listOf(Offset(20f, 20f), Offset(200f, 100f)))
        val out = CustomerMediaUtils.encodeSignatureStrokesToBase64(strokes, 400f, 200f)
        assertTrue(VectorSignatureCodec.isVectorSignature(out))
        val decodedBmp = CustomerMediaUtils.decodeRawToAndroidBitmap(out, context)
        assertNotNull(decodedBmp)
        decodedBmp?.recycle()
    }

    @Test
    fun hybridMediaVault_storesLocalPointerZeroBase64AndComputesStats() {
        val fakeWebp = ByteArray(18_432) { (it % 251).toByte() }
        val ref = HybridMediaVault.storeMediaBytes(
            context = context,
            bytes = fakeWebp,
            extension = "webp",
            mimeType = "image/webp"
        )

        assertTrue("Pointer must start with local_media://", HybridMediaVault.isLocalMediaRef(ref))
        assertTrue("Pointer string stored in Firestore must be tiny (< 64 chars), got ${ref.length}", ref.length < 64)

        val loaded = HybridMediaVault.loadMediaBytes(context, ref)
        assertNotNull(loaded)
        assertArrayEquals(fakeWebp, loaded)

        val stats = HybridMediaVault.computeVaultStats(context)
        assertEquals(1, stats.imageFileCount)
        assertEquals(fakeWebp.size.toLong(), stats.totalLocalBytes)
        assertTrue(
            "Estimated Firestore Base64 saved must exceed raw local bytes",
            stats.estimatedFirestoreSavedBytes > fakeWebp.size.toLong()
        )
    }

    @Test
    fun hybridMediaVault_validatesAppsScriptUrlsAndDrivePointersSafely() {
        assertTrue(
            HybridMediaVault.isValidAppsScriptUrl(
                "https://script.google.com/macros/s/AKfycbxTestDeployment12345/exec"
            )
        )
        assertFalse(HybridMediaVault.isValidAppsScriptUrl("http://script.google.com/macros/s/abc/exec"))
        assertFalse(HybridMediaVault.isValidAppsScriptUrl("https://evil.example.com/macros/s/abc/exec"))
        assertFalse(HybridMediaVault.isValidAppsScriptUrl("https://script.google.com/macros/s/abc/dev"))

        val driveRef = "gdrive_media://1AbCdEfGhIjKlMnOpQr?local=a1b2c3d4e5f6.webp"
        assertTrue(HybridMediaVault.isGoogleDriveMediaRef(driveRef))
        assertEquals("1AbCdEfGhIjKlMnOpQr", HybridMediaVault.extractDriveFileId(driveRef))
        assertEquals("a1b2c3d4e5f6.webp", HybridMediaVault.extractLocalFileName(driveRef))

        // Path traversal must be stripped safely
        val maliciousRef = "local_media://../../etc/passwd"
        assertEquals("passwd", HybridMediaVault.extractLocalFileName(maliciousRef))
    }

    @Test
    fun hybridMediaVault_zipExportAndImportRoundTripRestoresAllMedia() {
        runBlocking {
            val sampleA = "RIFF1234WEBPsample_image_a".toByteArray()
            val sampleB = "RIFF5678WEBPsample_image_b".toByteArray()
            val refA = HybridMediaVault.storeMediaBytes(context, sampleA, "webp", "image/webp")
            val refB = HybridMediaVault.storeMediaBytes(context, sampleB, "webp", "image/webp")

            val zipFile = File(context.cacheDir, "test_media_vault_backup.zip").apply { delete() }
            val exportRes = HybridMediaVault.exportVaultToZip(context, Uri.fromFile(zipFile))
            assertTrue("ZIP export must succeed: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)
            assertEquals(2, exportRes.getOrThrow().fileCount)

            // Simulate switching to a brand new phone (clear local vault)
            File(context.filesDir, "media_vault").listFiles()?.forEach { it.delete() }
            assertEquals(0, HybridMediaVault.computeVaultStats(context).totalFileCount)

            val importRes = HybridMediaVault.importVaultFromZip(context, Uri.fromFile(zipFile))
            assertTrue("ZIP import must succeed: ${importRes.exceptionOrNull()}", importRes.isSuccess)
            assertEquals(2, importRes.getOrThrow().fileCount)

            assertArrayEquals(sampleA, HybridMediaVault.loadMediaBytes(context, refA))
            assertArrayEquals(sampleB, HybridMediaVault.loadMediaBytes(context, refB))
            zipFile.delete()
        }
    }

    @Test
    fun builtInDefaults_areActiveOnlyForMasterSuperUserAndEmptyForOtherAccounts() {
        // Clear preferences to simulate a brand-new installation
        context.getSharedPreferences("bukukredit_hybrid_media_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("super_user_bg_notif_store", Context.MODE_PRIVATE)
            .edit().clear().commit()

        // 1. Signed-out / guest state MUST remain empty
        SuperUserNotificationStateStore.setActiveSignedInEmail("")
        HybridMediaVault.setActiveAccountEmail(context, "")
        val guestCfg = HybridMediaVault.currentConfig()
        assertEquals(HybridMediaStorageMode.LOCAL_ONLY, guestCfg.mode)
        assertEquals("", guestCfg.driveAppsScriptUrl)
        assertFalse(guestCfg.isBuiltInMasterDefaultEligible)
        assertFalse(guestCfg.isDriveSyncReady)
        assertEquals("", SuperUserNotificationStateStore.getEmailWebhookUrl(context))

        // 2. Master Super User (saputragadel@gmail.com) gets both built-in URLs automatically
        SuperUserNotificationStateStore.setActiveSignedInEmail(StaffAuthConstants.SUPER_USER_ID)
        HybridMediaVault.setActiveAccountEmail(context, StaffAuthConstants.SUPER_USER_ID)
        val masterCfg = HybridMediaVault.currentConfig()
        assertEquals(HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE, masterCfg.mode)
        assertEquals(HybridMediaVault.DEFAULT_DRIVE_APPS_SCRIPT_URL, masterCfg.driveAppsScriptUrl)
        assertTrue(masterCfg.isBuiltInMasterDefaultEligible)
        assertTrue(masterCfg.isDriveSyncReady)

        val masterEmailUrl = SuperUserNotificationStateStore.getEmailWebhookUrl(context)
        assertEquals(SuperUserNotificationStateStore.DEFAULT_EMAIL_WEBHOOK_URL, masterEmailUrl)
        assertTrue(MasterEmailAlertForwarder.isValidAppsScriptUrl(masterEmailUrl))
        assertTrue(SuperUserNotificationStateStore.getEmailForwardStats(context).enabled)

        // 3. Switching to another account on the same device MUST stay completely empty (no leak from Master)
        val otherEmail = "klien.lain@gmail.com"
        SuperUserNotificationStateStore.setActiveSignedInEmail(otherEmail)
        HybridMediaVault.setActiveAccountEmail(context, otherEmail)
        val otherCfg = HybridMediaVault.currentConfig()
        assertEquals(HybridMediaStorageMode.LOCAL_ONLY, otherCfg.mode)
        assertEquals("", otherCfg.driveAppsScriptUrl)
        assertFalse(otherCfg.isBuiltInMasterDefaultEligible)
        assertFalse(otherCfg.isDriveSyncReady)
        assertEquals("", SuperUserNotificationStateStore.getEmailWebhookUrl(context))
        val otherEmailStats = SuperUserNotificationStateStore.getEmailForwardStats(context)
        assertFalse(otherEmailStats.enabled)
        assertEquals("", otherEmailStats.webhookUrl)

        // 4. Non-Master saving a custom Drive URL stays isolated to that account only
        val customClientUrl = "https://script.google.com/macros/s/AKfycbxCustomClientOwnScript999/exec"
        HybridMediaVault.saveConfig(
            context = context,
            mode = HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE,
            driveAppsScriptUrl = customClientUrl,
            driveSecretToken = "client-token",
            vectorSignatureEnabled = true
        )
        assertEquals(customClientUrl, HybridMediaVault.currentConfig().driveAppsScriptUrl)

        // Another non-Master account still starts completely empty
        HybridMediaVault.setActiveAccountEmail(context, "kolektor.baru@gmail.com")
        assertEquals("", HybridMediaVault.currentConfig().driveAppsScriptUrl)
        assertEquals(HybridMediaStorageMode.LOCAL_ONLY, HybridMediaVault.currentConfig().mode)

        // 5. Switching back to Master restores Master's built-in URLs cleanly
        SuperUserNotificationStateStore.setActiveSignedInEmail(StaffAuthConstants.SUPER_USER_ID)
        HybridMediaVault.setActiveAccountEmail(context, StaffAuthConstants.SUPER_USER_ID)
        assertEquals(HybridMediaVault.DEFAULT_DRIVE_APPS_SCRIPT_URL, HybridMediaVault.currentConfig().driveAppsScriptUrl)
        assertEquals(HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE, HybridMediaVault.currentConfig().mode)
        assertEquals(
            SuperUserNotificationStateStore.DEFAULT_EMAIL_WEBHOOK_URL,
            SuperUserNotificationStateStore.getEmailWebhookUrl(context)
        )
    }

    @Test
    fun masterHierarchyStaffAndOtherSuperUserCloudRestore_workAutomatically() {
        context.getSharedPreferences("bukukredit_hybrid_media_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()

        val expectedNewDefaultUrl =
            "https://script.google.com/macros/s/AKfycbwgCoMqIDfwBaxR4RIhxg-fSf7Wu9xf7T5fK4FlysMaBwRtTE55Hbp0V9-jJSyKUFgoWw/exec"
        val legacyDefaultUrl =
            "https://script.google.com/macros/s/AKfycbxQjKhxlw6OgGerwDYjke7fauU026GqfDxuwsxmnJwTVQoKuHhD3dixkzZtFqRcNsLkNg/exec"
        assertEquals(expectedNewDefaultUrl, HybridMediaVault.DEFAULT_DRIVE_APPS_SCRIPT_URL)

        // 1. USER under Master Super User automatically inherits Master's built-in Drive URL
        HybridMediaVault.setActiveWorkspaceContext(
            context = context,
            accountEmail = "user.tim@gmail.com",
            workspaceId = "ws_master_uid",
            workspaceOwnerEmail = StaffAuthConstants.SUPER_USER_ID,
            isUnderMasterHierarchy = true
        )
        val masterUserCfg = HybridMediaVault.currentConfig()
        assertEquals(HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE, masterUserCfg.mode)
        assertEquals(expectedNewDefaultUrl, masterUserCfg.driveAppsScriptUrl)
        assertTrue(masterUserCfg.isBuiltInMasterDefaultEligible)
        assertTrue(masterUserCfg.isDriveSyncReady)

        // 2. COLEKTOR under Master Super User also automatically inherits Master's built-in Drive URL
        //    and auto-upgrades if cloud/local still holds the legacy built-in URL
        HybridMediaVault.setActiveWorkspaceContext(
            context = context,
            accountEmail = "kolektor.lapangan@gmail.com",
            workspaceId = "ws_master_uid",
            workspaceOwnerEmail = StaffAuthConstants.SUPER_USER_ID,
            isUnderMasterHierarchy = true,
            cloudModeRaw = HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE.id,
            cloudDriveUrl = legacyDefaultUrl
        )
        val masterCollectorCfg = HybridMediaVault.currentConfig()
        assertEquals(HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE, masterCollectorCfg.mode)
        assertEquals(expectedNewDefaultUrl, masterCollectorCfg.driveAppsScriptUrl)
        assertTrue(masterCollectorCfg.isBuiltInMasterDefaultEligible)
        assertTrue(masterCollectorCfg.isDriveSyncReady)

        // 3. Other Super User (never saved a URL yet) stays empty
        HybridMediaVault.setActiveWorkspaceContext(
            context = context,
            accountEmail = "toko.budi@gmail.com",
            workspaceId = "ws_budi_uid",
            workspaceOwnerEmail = "toko.budi@gmail.com",
            isUnderMasterHierarchy = false,
            cloudModeRaw = "",
            cloudDriveUrl = "",
            cloudDriveSecret = ""
        )
        val budiFreshCfg = HybridMediaVault.currentConfig()
        assertEquals(HybridMediaStorageMode.LOCAL_ONLY, budiFreshCfg.mode)
        assertEquals("", budiFreshCfg.driveAppsScriptUrl)
        assertFalse(budiFreshCfg.isBuiltInMasterDefaultEligible)
        assertFalse(budiFreshCfg.isDriveSyncReady)

        // 4. Tahap 1: Simulate reinstall (wipe local prefs) and restore Other Super User's URL from Firestore
        context.getSharedPreferences("bukukredit_hybrid_media_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val budiSavedUrl = "https://script.google.com/macros/s/AKfycbxBudiOwnDriveBridge123/exec"
        HybridMediaVault.setActiveWorkspaceContext(
            context = context,
            accountEmail = "toko.budi@gmail.com",
            workspaceId = "ws_budi_uid",
            workspaceOwnerEmail = "toko.budi@gmail.com",
            isUnderMasterHierarchy = false,
            cloudModeRaw = HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE.id,
            cloudDriveUrl = budiSavedUrl,
            cloudDriveSecret = "rahasia-budi",
            cloudVectorSignatureEnabled = true
        )
        val budiRestoredCfg = HybridMediaVault.currentConfig()
        assertEquals(HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE, budiRestoredCfg.mode)
        assertEquals(budiSavedUrl, budiRestoredCfg.driveAppsScriptUrl)
        assertEquals("rahasia-budi", budiRestoredCfg.driveSecretToken)
        assertTrue(budiRestoredCfg.isSyncedFromCloud)
        assertTrue(budiRestoredCfg.isDriveSyncReady)
        assertFalse(budiRestoredCfg.isBuiltInMasterDefaultEligible)

        // 5. Collector under Other Super User inherits Budi's cloud-saved URL on a brand-new phone
        context.getSharedPreferences("bukukredit_hybrid_media_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        HybridMediaVault.setActiveWorkspaceContext(
            context = context,
            accountEmail = "kolektor.budi@gmail.com",
            workspaceId = "ws_budi_uid",
            workspaceOwnerEmail = "toko.budi@gmail.com",
            isUnderMasterHierarchy = false,
            cloudModeRaw = HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE.id,
            cloudDriveUrl = budiSavedUrl,
            cloudDriveSecret = "rahasia-budi",
            cloudVectorSignatureEnabled = true
        )
        val budiCollectorCfg = HybridMediaVault.currentConfig()
        assertEquals(HybridMediaStorageMode.HYBRID_GOOGLE_DRIVE, budiCollectorCfg.mode)
        assertEquals(budiSavedUrl, budiCollectorCfg.driveAppsScriptUrl)
        assertTrue(budiCollectorCfg.isSyncedFromCloud)
        assertTrue(budiCollectorCfg.isDriveSyncReady)

        // 6. Another independent Super User with empty cloud config stays completely empty (zero leak)
        HybridMediaVault.setActiveWorkspaceContext(
            context = context,
            accountEmail = "toko.baru@gmail.com",
            workspaceId = "ws_baru_uid",
            workspaceOwnerEmail = "toko.baru@gmail.com",
            isUnderMasterHierarchy = false,
            cloudModeRaw = "",
            cloudDriveUrl = "",
            cloudDriveSecret = ""
        )
        assertEquals("", HybridMediaVault.currentConfig().driveAppsScriptUrl)
        assertEquals(HybridMediaStorageMode.LOCAL_ONLY, HybridMediaVault.currentConfig().mode)
        assertFalse(HybridMediaVault.currentConfig().isDriveSyncReady)
    }

    @Test
    fun driveFolderStructureAndPdfStorage_organizeFilesAndSanitizePaths() {
        val sampleTime = 1_767_139_200_000L // 2025-12-31 UTC
        val pdfFolder = HybridMediaVault.buildDriveFolderPath(
            HybridDriveFolderCategory.PDF_AGREEMENT,
            nowMillis = sampleTime
        )
        assertTrue(
            "PDF folder must start with 01_PDF_Perjanjian_Kredit/YYYY-MM, got $pdfFolder",
            pdfFolder.matches(Regex("^01_PDF_Perjanjian_Kredit/\\d{4}-\\d{2}$"))
        )
        assertEquals(
            "02_Foto_Pelanggan/Wajah",
            HybridMediaVault.buildDriveFolderPath(HybridDriveFolderCategory.CUSTOMER_FACE, sampleTime)
        )
        assertEquals(
            "02_Foto_Pelanggan/KTP",
            HybridMediaVault.buildDriveFolderPath(HybridDriveFolderCategory.CUSTOMER_KTP, sampleTime)
        )
        assertTrue(
            HybridMediaVault.buildDriveFolderPath(HybridDriveFolderCategory.CREDIT_HANDOVER, sampleTime)
                .startsWith("03_Foto_Kredit_Serah_Terima/")
        )
        assertTrue(
            HybridMediaVault.buildDriveFolderPath(HybridDriveFolderCategory.PAYMENT_AND_REMITTANCE, sampleTime)
                .startsWith("04_Foto_Setoran_dan_Bukti_Bayar/")
        )

        // Tag prefix inference maps all app photo pickers to exact structured folders
        assertEquals(
            HybridDriveFolderCategory.CREDIT_HANDOVER,
            HybridDriveFolderCategory.inferFromTagPrefix("credit_handover_photo")
        )
        assertEquals(
            HybridDriveFolderCategory.PRODUCT_CATALOG,
            HybridDriveFolderCategory.inferFromTagPrefix("product_photo")
        )
        assertEquals(
            HybridDriveFolderCategory.STORE_LOGO,
            HybridDriveFolderCategory.inferFromTagPrefix("store_logo")
        )
        assertEquals(
            HybridDriveFolderCategory.PAYMENT_AND_REMITTANCE,
            HybridDriveFolderCategory.inferFromTagPrefix("remittance_proof")
        )
        assertEquals(
            HybridDriveFolderCategory.STAFF_PROFILE,
            HybridDriveFolderCategory.inferFromTagPrefix("staff_ktp")
        )

        // Path traversal must be completely neutralized
        assertEquals(
            "01_PDF_Perjanjian_Kredit/2026-12",
            HybridMediaVault.sanitizeFolderPath("../01_PDF_Perjanjian_Kredit/../../2026-12")
        )
        assertEquals("", HybridMediaVault.sanitizeFolderPath("../../.."))

        // Searchable Drive filename for PDF & handover photo
        val drivePdfName = HybridMediaVault.buildSearchableDriveFileName(
            category = HybridDriveFolderCategory.PDF_AGREEMENT,
            labelHint = "Budi Santoso",
            localFileName = "Perjanjian_Kredit_budi_santoso_abc123.pdf",
            nowMillis = sampleTime
        )
        assertTrue(drivePdfName.endsWith(".pdf"))
        assertTrue(drivePdfName.contains("Perjanjian_Kredit_budi_santoso_abc123"))

        val drivePhotoName = HybridMediaVault.buildSearchableDriveFileName(
            category = HybridDriveFolderCategory.CREDIT_HANDOVER,
            labelHint = "Budi Santoso",
            localFileName = "a1b2c3d4e5f6.webp",
            nowMillis = sampleTime
        )
        assertTrue(drivePhotoName.contains("serah_terima_Budi_Santoso"))
        assertTrue(drivePhotoName.endsWith(".webp"))

        // Local PDF storage works offline and counts under pdfFileCount
        val fakePdf = "%PDF-1.4\nBukuKredit Agreement Sample\n%%EOF".toByteArray()
        val pdfRes = HybridMediaVault.storeAgreementPdf(
            context = context,
            pdfBytes = fakePdf,
            suggestedFileName = "Perjanjian_Kredit_budi_abc123.pdf",
            customerName = "Budi Santoso",
            contractId = "abc123"
        )
        assertEquals("Perjanjian_Kredit_budi_abc123.pdf", pdfRes.localFileName)
        assertTrue(pdfRes.driveFolderPath.startsWith("01_PDF_Perjanjian_Kredit/"))
        assertTrue(HybridMediaVault.isLocalMediaRef(pdfRes.pointerRef))
        assertArrayEquals(fakePdf, HybridMediaVault.loadMediaBytes(context, pdfRes.pointerRef))

        val stats = HybridMediaVault.computeVaultStats(context)
        assertEquals(1, stats.pdfFileCount)
        assertEquals(1, stats.totalFileCount)

        // Apps Script v2 template includes auto-folder creation and PDF routing
        val tpl = HybridMediaVault.GOOGLE_DRIVE_MEDIA_APPS_SCRIPT_TEMPLATE
        assertTrue(tpl.contains("getOrCreateFolderPath_"))
        assertTrue(tpl.contains("ensureAllDefaultFolders_"))
        assertTrue(tpl.contains("01_PDF_Perjanjian_Kredit"))
        assertTrue(tpl.contains("02_Foto_Pelanggan/Wajah"))
        assertTrue(tpl.contains("02_Foto_Pelanggan/KTP"))
        assertTrue(tpl.contains("03_Foto_Kredit_Serah_Terima"))
        assertTrue(tpl.contains("04_Foto_Setoran_dan_Bukti_Bayar"))
        assertTrue(tpl.contains("init_folders"))
        assertTrue(tpl.contains("application/pdf"))
    }

    @Test
    fun safeTakePictureContractAndPendingCameraSlot_preventDoubleTapFailure() {
        val sampleUri = android.net.Uri.parse("content://com.bukukredit.bukukredit.fileprovider/cache/camera_captures/test_ktp.jpg")
        val contract = com.bukukredit.bukukredit.util.CustomerMediaUtils.SafeTakePictureContract()
        val intent = contract.createIntent(context, sampleUri)

        assertEquals(android.provider.MediaStore.ACTION_IMAGE_CAPTURE, intent.action)
        @Suppress("DEPRECATION")
        val extraOutput: android.net.Uri? = intent.getParcelableExtra(android.provider.MediaStore.EXTRA_OUTPUT)
        assertEquals(sampleUri, extraOutput)
        val clip = intent.clipData
        assertTrue(
            "Intent must attach ClipData for OEM camera URI write permission",
            clip != null && clip.itemCount == 1
        )
        assertTrue(
            "Intent must grant read+write URI permissions",
            (intent.flags and android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0 &&
                (intent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
        )

        // Pending camera URI survives process/dialog state loss and is consumed cleanly once
        com.bukukredit.bukukredit.util.CustomerMediaUtils.savePendingCameraUri(context, "kyc_ktp", sampleUri)
        val restored = com.bukukredit.bukukredit.util.CustomerMediaUtils.consumePendingCameraUri(context, "kyc_ktp")
        assertEquals(sampleUri, restored)
        assertEquals(
            null,
            com.bukukredit.bukukredit.util.CustomerMediaUtils.consumePendingCameraUri(context, "kyc_ktp")
        )
    }

    @Test
    fun fastHybridStorageAndCloudPointerResolution_returnInstantlyAndResolveCleanly() {
        val samplePayload = "fast-hybrid-webp-photo-payload".toByteArray()
        val fastPtr = HybridMediaVault.storeMediaBytesFast(
            context = context,
            bytes = samplePayload,
            extension = "webp",
            mimeType = "image/webp",
            folderCategory = HybridDriveFolderCategory.CUSTOMER_KTP,
            labelHint = "Siti Aminah"
        )
        assertTrue("Fast storage must return local_media:// immediately", HybridMediaVault.isLocalMediaRef(fastPtr))
        assertArrayEquals(samplePayload, HybridMediaVault.loadMediaBytes(context, fastPtr))

        val resolved = kotlinx.coroutines.runBlocking {
            HybridMediaVault.resolvePointerForCloudSave(fastPtr, maxWaitMs = 500L)
        }
        assertEquals(fastPtr, resolved)
        assertEquals("", kotlinx.coroutines.runBlocking { HybridMediaVault.resolvePointerForCloudSave("") })
    }
}
