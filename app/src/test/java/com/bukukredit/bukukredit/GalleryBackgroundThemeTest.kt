package com.bukukredit.bukukredit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.test.core.app.ApplicationProvider
import com.bukukredit.bukukredit.data.preferences.AnimationPreset
import com.bukukredit.bukukredit.data.preferences.AppAppearancePreferences
import com.bukukredit.bukukredit.data.preferences.AppColorPalette
import com.bukukredit.bukukredit.data.preferences.AppThemeMode
import com.bukukredit.bukukredit.data.preferences.FrameColorPreset
import com.bukukredit.bukukredit.data.preferences.PopupGlassThemePreset
import com.bukukredit.bukukredit.service.AppIntelligenceGuardian
import com.bukukredit.bukukredit.service.GlobalCrashRecoveryManager
import com.bukukredit.bukukredit.ui.theme.CircularTabRouter
import com.bukukredit.bukukredit.ui.theme.StudioWallpaperManager
import com.bukukredit.bukukredit.ui.theme.SwipeAxisLock
import com.bukukredit.bukukredit.ui.theme.SwipeEngineConfig
import com.bukukredit.bukukredit.ui.theme.SwipeNavigationEngineController
import com.bukukredit.bukukredit.ui.theme.TabTransitionGate
import com.bukukredit.bukukredit.util.MasterSecurityPreferences
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GalleryBackgroundThemeTest {

    private fun createSolidPngBytes(width: Int, height: Int, argb: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(argb)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    @Test
    fun `gallery file URI saves crisp wallpaper, extracts bright light theme, and populates backdrop colors`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val srcFile = File(context.cacheDir, "bright_sky_wallpaper.png")
        FileOutputStream(srcFile).use {
            it.write(createSolidPngBytes(320, 480, AndroidColor.rgb(120, 195, 255)))
        }

        val result = StudioWallpaperManager.saveGalleryBackgroundAndBuildTheme(
            context = context,
            uri = Uri.fromFile(srcFile),
            currentAppearance = AppAppearancePreferences()
        )
        assertTrue("Expected gallery background save to succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val updated = result.getOrThrow()

        assertTrue(updated.customBackgroundImagePath.isNotBlank())
        assertTrue(File(updated.customBackgroundImagePath).exists())
        assertTrue(File(updated.customBackgroundImagePath).length() > 0L)
        assertEquals(AppColorPalette.CUSTOM, updated.colorPalette)
        assertEquals(AppThemeMode.GLASS_LIGHT, updated.themeMode)
        assertEquals(PopupGlassThemePreset.AUTO_MONET, updated.popupGlassTheme)
        assertEquals(FrameColorPreset.AUTO_THEME, updated.frameColorPreset)

        val backdrop = StudioWallpaperManager.loadBackdropState(
            customImagePath = updated.customBackgroundImagePath,
            isDark = false
        )
        assertTrue(backdrop.isCustomPhoto)
        assertNotNull(backdrop.sharpWallpaper)
        assertNotNull(backdrop.blurredWallpaper)
        assertNotEquals(Color.Unspecified, backdrop.glassTintColor)
        assertNotEquals(Color.Unspecified, backdrop.accentColor)
        assertNotEquals(Color.Unspecified, backdrop.secondaryAccentColor)
    }

    @Test
    fun `content picker URI with dark crimson image switches to GLASS_DARK and replaces old wallpaper cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // First save a bright blue wallpaper
        val firstBytes = createSolidPngBytes(240, 360, AndroidColor.rgb(90, 185, 255))
        val firstUri = Uri.parse("content://media/picker/0/com.android.providers.media.photopicker/media/101")
        Shadows.shadowOf(context.contentResolver).registerInputStream(firstUri, ByteArrayInputStream(firstBytes))

        val firstAppearance = StudioWallpaperManager.saveGalleryBackgroundAndBuildTheme(
            context = context,
            uri = firstUri,
            currentAppearance = AppAppearancePreferences()
        ).getOrThrow()
        val firstPath = firstAppearance.customBackgroundImagePath
        assertTrue(File(firstPath).exists())

        // Now replace with a dark crimson oversized image (>1440px) via picker content:// URI
        val secondBytes = createSolidPngBytes(1800, 900, AndroidColor.rgb(95, 18, 28))
        val secondUri = Uri.parse("content://media/picker/0/com.android.providers.media.photopicker/media/202")
        Shadows.shadowOf(context.contentResolver).registerInputStream(secondUri, ByteArrayInputStream(secondBytes))

        val secondResult = StudioWallpaperManager.saveGalleryBackgroundAndBuildTheme(
            context = context,
            uri = secondUri,
            currentAppearance = firstAppearance
        )
        assertTrue("Expected second content:// picker save to succeed: ${secondResult.exceptionOrNull()}", secondResult.isSuccess)
        val secondAppearance = secondResult.getOrThrow()

        assertNotEquals(firstPath, secondAppearance.customBackgroundImagePath)
        assertTrue(File(secondAppearance.customBackgroundImagePath).exists())
        assertFalse("Old wallpaper file should be cleaned after new wallpaper is committed", File(firstPath).exists())
        assertEquals(AppThemeMode.GLASS_DARK, secondAppearance.themeMode)
        assertNotEquals(firstAppearance.customHue, secondAppearance.customHue)

        val backdrop = StudioWallpaperManager.loadBackdropState(
            customImagePath = secondAppearance.customBackgroundImagePath,
            isDark = true
        )
        assertTrue(backdrop.isCustomPhoto)
        assertTrue((backdrop.sharpWallpaper?.width ?: 0) <= 1440)
        assertTrue((backdrop.sharpWallpaper?.height ?: 0) <= 1440)
        assertNotEquals(Color.Unspecified, backdrop.glassTintColor)
    }

    @Test
    fun `unreadable URI fails gracefully without deleting existing saved wallpaper`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val validFile = File(context.cacheDir, "existing_wallpaper.png")
        FileOutputStream(validFile).use {
            it.write(createSolidPngBytes(200, 200, AndroidColor.rgb(30, 140, 90)))
        }
        val saved = StudioWallpaperManager.saveGalleryBackgroundAndBuildTheme(
            context = context,
            uri = Uri.fromFile(validFile),
            currentAppearance = AppAppearancePreferences()
        ).getOrThrow()
        assertTrue(File(saved.customBackgroundImagePath).exists())

        val badUri = Uri.parse("content://com.example.missing/nonexistent_image_999")
        val failed = StudioWallpaperManager.saveGalleryBackgroundAndBuildTheme(
            context = context,
            uri = badUri,
            currentAppearance = saved
        )
        assertTrue(failed.isFailure)
        assertTrue(
            "Existing saved wallpaper must remain intact if a new pick fails",
            File(saved.customBackgroundImagePath).exists()
        )
    }

    @Test
    fun `swipe controller does not commit parent tab mid-drag and commits cleanly once settled`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val committedTabs = mutableListOf<Int>()
            val mounted = mutableSetOf(0)
            val controller = SwipeNavigationEngineController(
                initialIndex = 0,
                tabCount = 5,
                scope = scope,
                onRequestNeighborMount = { mounted.add(it) },
                onCommitTabIndex = { committedTabs.add(it) }
            )
            controller.updateContainerMetrics(widthPx = 1080, gapPx = 48f)

            val instantConfig = SwipeEngineConfig(
                preset = AnimationPreset.NONE,
                snapSpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 520f),
                tapArrivalDurationMs = 0,
                tapMicroShiftPx = 0f,
                positionalSnapThreshold = 0.22f,
                midpointLiveCommitRatio = 0.995f,
                verticalLockSlopFactor = 0.65f,
                horizontalAllowSlopFactor = 0.42f,
                postScrollHorizontalSlopFactor = 0.68f,
                minHorizontalSlopPx = 6f,
                baseDirectionalRatio = 1.15f,
                postScrollDirectionalRatio = 1.55f,
                verticalScrollCooldownMs = 80L,
                horizontalSettleShieldMs = 55L,
                seedCatchupFraction = 1.0f,
                activeCatchOffsetThreshold = 0.015f,
                catchActiveGlideEnabled = true,
                instantTapZeroDelay = true,
                minFlickTriggerPx = 720f,
                minCommitDragPx = 60f,
                minCancelReverseVelocityPx = 450f,
                minSnapVelocityPx = 0f,
                subtleLiftPx = 0f,
                pageGapPx = 48f
            )

            // Drag 75% across screen -> must NOT trigger mid-drag parent commit recomposition!
            controller.startHorizontalSession(initialLogicalDeltaPx = -100f)
            controller.dispatchLogicalDragDelta(logicalDeltaPx = -700f)
            assertTrue(TabTransitionGate.isTransitioning)
            assertTrue("Neighbors should be mounted at drag start", mounted.contains(1) && mounted.contains(4))
            assertTrue("No premature parent tab commit mid-drag", committedTabs.isEmpty())

            // Release -> commits to tab 1 cleanly and clears transition gate
            controller.finishHorizontalSession(
                logicalVelocityPxPerSec = -900f,
                totalLogicalDisplacementPx = -800f,
                config = instantConfig
            )
            assertEquals(1, controller.activeIndex)
            assertEquals(listOf(1), committedTabs)
            assertFalse(TabTransitionGate.isTransitioning)
            assertEquals(4, CircularTabRouter.toRealIndex(-1, 5))
            assertEquals(0, CircularTabRouter.toRealIndex(5, 5))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `nested vertical or horizontal child scroll immediately locks swipe engine out of conflict`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = SwipeNavigationEngineController(
                initialIndex = 0,
                tabCount = 5,
                scope = scope,
                onRequestNeighborMount = {},
                onCommitTabIndex = {}
            )
            controller.updateContainerMetrics(widthPx = 1080, gapPx = 48f)

            val config = SwipeEngineConfig(
                preset = AnimationPreset.NONE,
                snapSpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 520f),
                tapArrivalDurationMs = 0,
                tapMicroShiftPx = 0f,
                positionalSnapThreshold = 0.22f,
                midpointLiveCommitRatio = 0.995f,
                verticalLockSlopFactor = 0.50f,
                horizontalAllowSlopFactor = 1.15f,
                postScrollHorizontalSlopFactor = 1.70f,
                minHorizontalSlopPx = 24f,
                baseDirectionalRatio = 1.50f,
                postScrollDirectionalRatio = 2.0f,
                verticalScrollCooldownMs = 240L,
                horizontalSettleShieldMs = 35L,
                seedCatchupFraction = 1.0f,
                activeCatchOffsetThreshold = 0.16f,
                catchActiveGlideEnabled = true,
                instantTapZeroDelay = true,
                minFlickTriggerPx = 720f,
                minCommitDragPx = 60f,
                minCancelReverseVelocityPx = 450f,
                minSnapVelocityPx = 0f,
                subtleLiftPx = 0f,
                pageGapPx = 48f
            )
            val shield = controller.createNestedScrollShield(config)

            // When idle, vertical pre-scroll must NEVER be blocked
            val preScrollIdle = shield.onPreScroll(Offset(0f, -40f), NestedScrollSource.UserInput)
            assertEquals(Offset.Zero, preScrollIdle)

            // The very first vertical child scroll (>1px) must lock VERTICAL_OR_CHILD immediately
            controller.axisLock = SwipeAxisLock.UNDECIDED
            shield.onPostScroll(
                consumed = Offset(0f, -6f),
                available = Offset.Zero,
                source = NestedScrollSource.UserInput
            )
            assertEquals(SwipeAxisLock.VERTICAL_OR_CHILD, controller.axisLock)
            assertTrue(controller.lastVerticalScrollMs > 0L)

            // Child horizontal scroll (e.g. filter chips) must also lock VERTICAL_OR_CHILD immediately
            controller.axisLock = SwipeAxisLock.UNDECIDED
            shield.onPostScroll(
                consumed = Offset(-8f, 0f),
                available = Offset.Zero,
                source = NestedScrollSource.UserInput
            )
            assertEquals(SwipeAxisLock.VERTICAL_OR_CHILD, controller.axisLock)
            assertFalse(controller.isMidFlightGlide(config))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `app version 2_45_0_hybrid and upgraded security, stability, anti-flicker, and health engines work cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(61, BuildConfig.VERSION_CODE)
        assertEquals("2.45.0-hybrid", BuildConfig.VERSION_NAME)

        AppIntelligenceGuardian.init(context)
        val sanitized = AppIntelligenceGuardian.sanitizeUserInput(
            "  <script>alert(1)</script><iframe src='x'></iframe>javascript:bad()Pelanggan\u202EAman  "
        )
        assertFalse(sanitized.contains("<script", ignoreCase = true))
        assertFalse(sanitized.contains("<iframe", ignoreCase = true))
        assertFalse(sanitized.contains("javascript:", ignoreCase = true))
        assertTrue(sanitized.contains("PelangganAman"))

        val beforeNonFatal = GlobalCrashRecoveryManager.getStatus(context).nonFatalErrorCount
        AppIntelligenceGuardian.recordBugIntercepted("UnitTestGuard", IllegalStateException("simulasi galat"))
        val afterStatus = GlobalCrashRecoveryManager.getStatus(context)
        assertEquals(beforeNonFatal + 1, afterStatus.nonFatalErrorCount)
        assertTrue(afterStatus.lastNonFatalSummary.orEmpty().contains("UnitTestGuard"))

        val securityReport = AppIntelligenceGuardian.runSecuritySelfAuditAndUpdate(
            masterSecurity = MasterSecurityPreferences(),
            forcePolicyRefresh = false
        )
        assertTrue(
            "Expected v2026.2.45 policy version, got ${securityReport.policyVersion}",
            securityReport.policyVersion.startsWith("v2026.2.45.")
        )

        // Verify synchronous wallpaper LRU cache peek and memory trim safety
        StudioWallpaperManager.clearMemoryCache()
        assertEquals(null, StudioWallpaperManager.peekCachedBackdropState("", false))
        StudioWallpaperManager.trimMemoryCache()
    }

    @Test
    fun `swipe engine placement anchor stays frozen during single swipe and syncs immediately on tap and wrap`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = SwipeNavigationEngineController(
                initialIndex = 0,
                tabCount = 5,
                scope = scope,
                onRequestNeighborMount = {},
                onCommitTabIndex = {}
            )
            controller.updateContainerMetrics(widthPx = 1080, gapPx = 48f)

            val config = SwipeEngineConfig(
                preset = AnimationPreset.NONE,
                snapSpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 680f, visibilityThreshold = 1.5f),
                tapArrivalDurationMs = 0,
                tapMicroShiftPx = 0f,
                positionalSnapThreshold = 0.22f,
                midpointLiveCommitRatio = 0.995f,
                verticalLockSlopFactor = 0.72f,
                horizontalAllowSlopFactor = 0.85f,
                postScrollHorizontalSlopFactor = 1.25f,
                minHorizontalSlopPx = 18f,
                baseDirectionalRatio = 1.25f,
                postScrollDirectionalRatio = 1.65f,
                verticalScrollCooldownMs = 150L,
                horizontalSettleShieldMs = 30L,
                seedCatchupFraction = 1.0f,
                activeCatchOffsetThreshold = 0.16f,
                catchActiveGlideEnabled = true,
                instantTapZeroDelay = true,
                minFlickTriggerPx = 720f,
                minCommitDragPx = 60f,
                minCancelReverseVelocityPx = 450f,
                minSnapVelocityPx = 0f,
                subtleLiftPx = 0f,
                pageGapPx = 48f
            )

            // Instant tap to non-adjacent tab 3 updates placementAnchorIndex immediately in 0ms
            controller.syncToExternalTab(targetIndex = 3, config = config)
            assertEquals(3, controller.activeIndex)
            assertEquals(3, controller.placementAnchorIndex)

            // Partial single-page drag keeps placementAnchorIndex frozen on 3 (zero mid-drag re-layout)
            controller.startHorizontalSession(initialLogicalDeltaPx = -200f)
            assertEquals(3, controller.placementAnchorIndex)

            // Continuous multi-page wrap past full stride shifts anchor to new center (4)
            controller.dispatchLogicalDragDelta(-1000f)
            assertEquals(4, controller.activeIndex)
            assertEquals(4, controller.placementAnchorIndex)

            // Finishing settles cleanly and locks anchor on activeIndex
            controller.finishHorizontalSession(
                logicalVelocityPxPerSec = 0f,
                totalLogicalDisplacementPx = -1200f,
                config = config
            )
            assertEquals(controller.activeIndex, controller.placementAnchorIndex)
            assertEquals(0f, controller.offsetPx)
        } finally {
            scope.cancel()
        }
    }
}
