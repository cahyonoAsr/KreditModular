package com.bukukredit.bukukredit

import android.content.Context
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.bukukredit.bukukredit.data.local.HybridMediaStorageMode
import com.bukukredit.bukukredit.data.local.HybridMediaVault
import com.bukukredit.bukukredit.util.CustomerMediaUtils
import com.bukukredit.bukukredit.util.VectorSignatureCodec
import kotlinx.coroutines.runBlocking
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
@Config(sdk = [34])
class HybridMediaVaultAndVectorSignatureTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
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
}
