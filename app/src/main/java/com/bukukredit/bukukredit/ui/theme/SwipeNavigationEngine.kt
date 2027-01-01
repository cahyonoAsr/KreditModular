package com.bukukredit.bukukredit.ui.theme

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.pageLeft
import androidx.compose.ui.semantics.pageRight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.data.preferences.AnimationPreset
import com.bukukredit.bukukredit.data.preferences.AppAppearancePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/**
 * Pure circular index math for infinite left/right screen navigation.
 */
object CircularTabRouter {
    fun computeVirtualCenterBase(tabCount: Int): Int {
        if (tabCount <= 1) return 0
        val half = Int.MAX_VALUE / 2
        return half - (half % tabCount)
    }

    fun toRealIndex(virtualPage: Int, tabCount: Int): Int {
        if (tabCount <= 1) return 0
        return ((virtualPage % tabCount) + tabCount) % tabCount
    }

    fun shortestCircularDelta(currentIdx: Int, targetIdx: Int, tabCount: Int): Int {
        if (tabCount <= 1) return 0
        var delta = targetIdx - currentIdx
        if (delta > tabCount / 2) delta -= tabCount
        if (delta < -(tabCount / 2)) delta += tabCount
        return delta
    }
}

/**
 * Physics & gesture calibration profile derived from the user's [AppAppearancePreferences].
 * Tuned for 0ms instant tap switching and silky 60/90/120Hz GPU-only interactive horizontal swiping.
 */
@Stable
data class SwipeEngineConfig(
    val preset: AnimationPreset,
    val snapSpring: SpringSpec<Float>,
    val tapArrivalDurationMs: Int,
    val tapMicroShiftPx: Float,
    val positionalSnapThreshold: Float,
    val midpointLiveCommitRatio: Float,
    val verticalLockSlopFactor: Float,
    val horizontalAllowSlopFactor: Float,
    val postScrollHorizontalSlopFactor: Float,
    val minHorizontalSlopPx: Float,
    val baseDirectionalRatio: Float,
    val postScrollDirectionalRatio: Float,
    val verticalScrollCooldownMs: Long,
    val horizontalSettleShieldMs: Long,
    val seedCatchupFraction: Float,
    val activeCatchOffsetThreshold: Float,
    val catchActiveGlideEnabled: Boolean,
    val instantTapZeroDelay: Boolean,
    val minFlickTriggerPx: Float,
    val minCommitDragPx: Float,
    val minCancelReverseVelocityPx: Float,
    val minSnapVelocityPx: Float,
    val subtleLiftPx: Float,
    val pageGapPx: Float
)

@Composable
fun rememberSwipeEngineConfig(
    appearance: AppAppearancePreferences = LocalAppAppearance.current,
    density: Density = LocalDensity.current
): SwipeEngineConfig {
    val preset = appearance.animationPreset
    return remember(preset, density.density) {
        // Crisp critically-damped flagship pager spring (zero overshoot, silky ~185ms settle without sluggish sub-pixel tail)
        val snapSpring = spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 680f,
            visibilityThreshold = 1.5f
        )
        with(density) {
            SwipeEngineConfig(
                preset = preset,
                snapSpring = snapSpring,
                tapArrivalDurationMs = 0,
                tapMicroShiftPx = 0f,
                positionalSnapThreshold = 0.20f,
                midpointLiveCommitRatio = 0.995f,
                verticalLockSlopFactor = 0.72f,
                horizontalAllowSlopFactor = 0.85f,
                postScrollHorizontalSlopFactor = 1.25f,
                minHorizontalSlopPx = 6.dp.toPx(),
                baseDirectionalRatio = 1.25f,
                postScrollDirectionalRatio = 1.65f,
                verticalScrollCooldownMs = 150L,
                horizontalSettleShieldMs = 30L,
                seedCatchupFraction = 1.0f,
                activeCatchOffsetThreshold = 0.14f,
                catchActiveGlideEnabled = true,
                instantTapZeroDelay = true,
                minFlickTriggerPx = 220f.dp.toPx(),
                minCommitDragPx = 18.dp.toPx(),
                minCancelReverseVelocityPx = 160.dp.toPx(),
                minSnapVelocityPx = 0f,
                subtleLiftPx = 0f,
                pageGapPx = 16.dp.toPx()
            )
        }
    }
}

internal enum class SwipeAxisLock {
    UNDECIDED,
    HORIZONTAL_ENGINE,
    VERTICAL_OR_CHILD
}

/**
 * Single-instance Keep-Alive 1:1 GPU-Only Interactive Swipe & 0ms Instant Tap Controller.
 *
 * Key stutter-elimination guarantees:
 * 1. **Zero Per-Frame Layout / Placement / `onPlaced` Storms:** During active finger drag and
 *    spring settle, `offsetPx` is read EXCLUSIVELY inside each tab's `Modifier.graphicsLayer {}`
 *    block (RenderThread GPU matrix translation only). The parent `Layout` places active + neighbor
 *    tabs at `(0, 0)` ONCE at drag start and ONCE at settle end — triggering ZERO child `onPlaced`
 *    callbacks and ZERO `CrystalGlassBlurNode` DisplayList re-recordings per frame.
 * 2. **Deferred Parent Tab Commit:** Parent workspace recomposition (and `FLAG_SECURE` window sync)
 *    never interrupts an active finger drag or spring glide; `onCommitTabIndex` flushes the moment
 *    the settle spring lands smoothly at `offsetPx = 0f`.
 * 3. **Generation-Tokenized Settle Lifecycle:** Catching an active glide mid-flight cleanly cancels
 *    the previous settle coroutine without a stale `finally` block ever clearing `TabTransitionGate`.
 */
@Stable
internal class SwipeNavigationEngineController(
    initialIndex: Int,
    private val tabCount: Int,
    private val scope: CoroutineScope,
    private val onRequestNeighborMount: (Int) -> Unit,
    private val onCommitTabIndex: (Int) -> Unit
) {
    var activeIndex by mutableIntStateOf(initialIndex.coerceIn(0, (tabCount - 1).coerceAtLeast(0)))
        private set

    /**
     * Logical horizontal pixel offset of [activeIndex] within `[-pageStridePx, +pageStridePx]`.
     * Read exclusively in `graphicsLayer {}` so 60/90/120Hz drags trigger 0 recompositions & 0 layouts.
     */
    var offsetPx by mutableFloatStateOf(0f)
        private set

    var containerWidthPx by mutableFloatStateOf(1f)
        private set

    var pageGapPx by mutableFloatStateOf(0f)
        private set

    val pageStridePx: Float
        get() = containerWidthPx.coerceAtLeast(1f) + pageGapPx.coerceAtLeast(0f)

    var isHorizontalLocked by mutableStateOf(false)
        private set

    var isSettling by mutableStateOf(false)
        private set

    /**
     * Placement-phase anchor index for the 3-slot Layout ring (`anchor - 1`, `anchor`, `anchor + 1`).
     * Frozen during single-page drags & spring settles so finger-lift `activeIndex` commits trigger
     * ZERO mid-animation re-measures or re-placements, yet updated synchronously on instant taps
     * and continuous multi-page wraps.
     */
    var placementAnchorIndex by mutableIntStateOf(initialIndex.coerceIn(0, (tabCount - 1).coerceAtLeast(0)))
        private set

    /**
     * Tracks whether [activeIndex] wrapped by a full page stride during a single continuous drag.
     */
    private var dragWrapSteps: Int = 0

    /**
     * Tracks the last tab index already reported to parent [onCommitTabIndex] so we flush exactly once
     * when the settle glide lands (never mid-drag or mid-glide).
     */
    private var lastCommittedIndex: Int = initialIndex.coerceIn(0, (tabCount - 1).coerceAtLeast(0))

    @Volatile
    var axisLock: SwipeAxisLock = SwipeAxisLock.UNDECIDED
        set(value) {
            field = value
            val lockedHorizontal = (value == SwipeAxisLock.HORIZONTAL_ENGINE)
            if (isHorizontalLocked != lockedHorizontal) {
                isHorizontalLocked = lockedHorizontal
            }
        }

    @Volatile
    var lastVerticalScrollMs: Long = 0L

    @Volatile
    var lastHorizontalSwipeEndMs: Long = 0L

    var activePointerId: Long = -1L
    var downPosition: Offset = Offset.Zero
    var currentPosition: Offset = Offset.Zero
    val velocityTracker: VelocityTracker = VelocityTracker()

    private val settleAnim: Animatable<Float, AnimationVector1D> =
        Animatable(initialValue = 0f, visibilityThreshold = 1.5f)
    private var settleJob: Job? = null
    private var settleGeneration: Long = 0L
    private var reportedScrollGate: Boolean = false

    /**
     * Placement-phase flag ONLY: flips once on drag/settle start and once on settle end.
     * Deliberately does NOT read [offsetPx] so `Layout` never re-places on 120Hz drag frames!
     */
    val isLayoutTransitionActive: Boolean
        get() = isHorizontalLocked || isSettling

    private fun acquireScrollGate() {
        if (!reportedScrollGate) {
            reportedScrollGate = true
            ScrollPerformanceGate.onScrollStarted()
        }
    }

    private fun releaseScrollGate() {
        if (reportedScrollGate) {
            reportedScrollGate = false
            ScrollPerformanceGate.onScrollStopped()
        }
    }

    private fun flushCommittedTabIfNeeded() {
        val current = activeIndex
        if (current != lastCommittedIndex) {
            lastCommittedIndex = current
            onCommitTabIndex(current)
        }
    }

    fun updateContainerMetrics(widthPx: Int, gapPx: Float) {
        if (widthPx > 0) {
            val f = widthPx.toFloat()
            if (containerWidthPx != f) {
                containerWidthPx = f
            }
        }
        val safeGap = gapPx.coerceAtLeast(0f)
        if (pageGapPx != safeGap) {
            pageGapPx = safeGap
        }
    }

    /**
     * Synchronously snaps to [targetIndex] in 0ms when the parent changes `currentTab` via a bottom-bar,
     * top navigation drawer, or rail tap.
     */
    fun syncToExternalTab(targetIndex: Int, config: SwipeEngineConfig) {
        if (targetIndex < 0 || targetIndex >= tabCount) return
        lastCommittedIndex = targetIndex
        if (targetIndex == activeIndex) return
        settleGeneration++
        settleJob?.cancel()
        settleJob = null
        dragWrapSteps = 0
        placementAnchorIndex = targetIndex
        onRequestNeighborMount(targetIndex)

        if (config.instantTapZeroDelay || config.preset == AnimationPreset.NONE) {
            isSettling = false
            activeIndex = targetIndex
            offsetPx = 0f
            TabTransitionGate.isTransitioning = false
            releaseScrollGate()
        } else {
            val delta = CircularTabRouter.shortestCircularDelta(activeIndex, targetIndex, tabCount)
            val stride = pageStridePx
            val startShift = if (delta >= 0) stride * 0.22f else -stride * 0.22f
            activeIndex = targetIndex
            offsetPx = startShift
            isSettling = true
            TabTransitionGate.isTransitioning = true
            acquireScrollGate()
            val myGen = ++settleGeneration
            settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    settleAnim.snapTo(startShift)
                    settleAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = config.snapSpring
                    ) {
                        offsetPx = value
                    }
                    if (settleGeneration == myGen) {
                        offsetPx = 0f
                    }
                } finally {
                    if (settleGeneration == myGen) {
                        offsetPx = 0f
                        isSettling = false
                        TabTransitionGate.isTransitioning = false
                        releaseScrollGate()
                    }
                }
            }
        }
    }

    fun startHorizontalSession(initialLogicalDeltaPx: Float) {
        settleGeneration++
        settleJob?.cancel()
        settleJob = null
        isSettling = false
        dragWrapSteps = 0
        DisplayRefreshCoordinator.pulseInteractionBoost()
        TabTransitionGate.isTransitioning = true
        acquireScrollGate()

        // Ensure both immediate neighbors are mounted before the first drag frame
        val nextIdx = CircularTabRouter.toRealIndex(activeIndex + 1, tabCount)
        val prevIdx = CircularTabRouter.toRealIndex(activeIndex - 1, tabCount)
        onRequestNeighborMount(nextIdx)
        onRequestNeighborMount(prevIdx)

        if (initialLogicalDeltaPx != 0f) {
            dispatchLogicalDragDelta(initialLogicalDeltaPx)
        }
    }

    /**
     * Applies a logical horizontal drag delta in pixels synchronously on the touch event thread.
     * Positive delta moves page toward right/previous (`offsetPx` increases);
     * negative delta moves page toward left/next (`offsetPx` decreases).
     * Wraps cleanly only when dragging past a full screen stride — zero mid-drag parent recompositions!
     */
    fun dispatchLogicalDragDelta(logicalDeltaPx: Float) {
        if (logicalDeltaPx == 0f || tabCount <= 1) return
        val stride = pageStridePx
        var nextOffset = offsetPx + logicalDeltaPx

        if (nextOffset <= -stride) {
            val newIndex = CircularTabRouter.toRealIndex(activeIndex + 1, tabCount)
            activeIndex = newIndex
            placementAnchorIndex = newIndex
            nextOffset += stride
            dragWrapSteps += 1
            onRequestNeighborMount(CircularTabRouter.toRealIndex(newIndex + 1, tabCount))
        } else if (nextOffset >= stride) {
            val newIndex = CircularTabRouter.toRealIndex(activeIndex - 1, tabCount)
            activeIndex = newIndex
            placementAnchorIndex = newIndex
            nextOffset -= stride
            dragWrapSteps -= 1
            onRequestNeighborMount(CircularTabRouter.toRealIndex(newIndex - 1, tabCount))
        }

        offsetPx = nextOffset.coerceIn(-stride, stride)
    }

    fun finishHorizontalSession(
        logicalVelocityPxPerSec: Float,
        totalLogicalDisplacementPx: Float,
        config: SwipeEngineConfig
    ) {
        lastHorizontalSwipeEndMs = SystemClock.uptimeMillis()
        val stride = pageStridePx
        val currentOffset = offsetPx

        if (tabCount <= 1 || (currentOffset.absoluteValue < 0.5f && dragWrapSteps == 0)) {
            offsetPx = 0f
            dragWrapSteps = 0
            isSettling = false
            placementAnchorIndex = activeIndex
            TabTransitionGate.isTransitioning = false
            releaseScrollGate()
            flushCommittedTabIfNeeded()
            return
        }

        val commitDistPx = (stride * config.positionalSnapThreshold).coerceAtLeast(config.minCommitDragPx)
        val movingToNext = currentOffset < -0.5f || (currentOffset == 0f && totalLogicalDisplacementPx < 0f)
        val movingToPrev = currentOffset > 0.5f || (currentOffset == 0f && totalLogicalDisplacementPx > 0f)

        val commitNext = movingToNext && (
            logicalVelocityPxPerSec <= -config.minFlickTriggerPx ||
                (currentOffset <= -commitDistPx && logicalVelocityPxPerSec <= config.minCancelReverseVelocityPx)
            )
        val commitPrev = movingToPrev && (
            logicalVelocityPxPerSec >= config.minFlickTriggerPx ||
                (currentOffset >= commitDistPx && logicalVelocityPxPerSec >= -config.minCancelReverseVelocityPx)
            )

        if (commitNext) {
            val newIndex = CircularTabRouter.toRealIndex(activeIndex + 1, tabCount)
            activeIndex = newIndex
            offsetPx = (currentOffset + stride).coerceIn(-stride, stride)
            onRequestNeighborMount(newIndex)
        } else if (commitPrev) {
            val newIndex = CircularTabRouter.toRealIndex(activeIndex - 1, tabCount)
            activeIndex = newIndex
            offsetPx = (currentOffset - stride).coerceIn(-stride, stride)
            onRequestNeighborMount(newIndex)
        }

        dragWrapSteps = 0
        val startSettleOffset = offsetPx
        if (startSettleOffset.absoluteValue < 0.5f || config.preset == AnimationPreset.NONE) {
            offsetPx = 0f
            isSettling = false
            placementAnchorIndex = activeIndex
            TabTransitionGate.isTransitioning = false
            releaseScrollGate()
            flushCommittedTabIfNeeded()
            return
        }

        // Keep layout transition active continuously across finger-lift -> spring-settle handoff
        val myGen = ++settleGeneration
        settleJob?.cancel()
        isSettling = true

        // Preserve natural flick momentum ONLY toward 0f (never push away from target & never inject harsh jumps)
        val maxSettleVel = (stride * 4.5f).coerceAtLeast(2400f)
        val initialVel = when {
            startSettleOffset > 0f && logicalVelocityPxPerSec < 0f ->
                logicalVelocityPxPerSec.coerceIn(-maxSettleVel, 0f)
            startSettleOffset < 0f && logicalVelocityPxPerSec > 0f ->
                logicalVelocityPxPerSec.coerceIn(0f, maxSettleVel)
            else -> 0f
        }

        settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                settleAnim.snapTo(startSettleOffset)
                settleAnim.animateTo(
                    targetValue = 0f,
                    initialVelocity = initialVel,
                    animationSpec = config.snapSpring
                ) {
                    offsetPx = value
                }
                if (settleGeneration == myGen) {
                    offsetPx = 0f
                }
            } finally {
                if (settleGeneration == myGen) {
                    offsetPx = 0f
                    isSettling = false
                    placementAnchorIndex = activeIndex
                    TabTransitionGate.isTransitioning = false
                    releaseScrollGate()
                    flushCommittedTabIfNeeded()
                }
            }
        }
    }

    fun animateByStep(stepDelta: Int, config: SwipeEngineConfig) {
        if (tabCount <= 1 || stepDelta == 0) return
        val stride = pageStridePx
        val step = if (stepDelta > 0) 1 else -1
        val newIndex = CircularTabRouter.toRealIndex(activeIndex + step, tabCount)
        onRequestNeighborMount(newIndex)
        activeIndex = newIndex
        offsetPx = if (step > 0) stride else -stride

        val myGen = ++settleGeneration
        settleJob?.cancel()
        isSettling = true
        TabTransitionGate.isTransitioning = true
        acquireScrollGate()
        settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                settleAnim.snapTo(offsetPx)
                settleAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = config.snapSpring
                ) {
                    offsetPx = value
                }
                if (settleGeneration == myGen) {
                    offsetPx = 0f
                }
            } finally {
                if (settleGeneration == myGen) {
                    offsetPx = 0f
                    isSettling = false
                    placementAnchorIndex = activeIndex
                    TabTransitionGate.isTransitioning = false
                    releaseScrollGate()
                    flushCommittedTabIfNeeded()
                }
            }
        }
    }

    fun dispose() {
        settleGeneration++
        settleJob?.cancel()
        settleJob = null
        isSettling = false
        axisLock = SwipeAxisLock.UNDECIDED
        TabTransitionGate.isTransitioning = false
        releaseScrollGate()
    }

    /**
     * Returns true ONLY when the pager is genuinely mid-flight (> [SwipeEngineConfig.activeCatchOffsetThreshold]
     * of a page width away from rest). Once the spring enters its final landing tail (<=16%),
     * vertical scrolling and taps on the destination screen are immediately unblocked.
     */
    fun isMidFlightGlide(config: SwipeEngineConfig): Boolean =
        isSettling && (offsetPx.absoluteValue / pageStridePx) > config.activeCatchOffsetThreshold

    fun createNestedScrollShield(config: SwipeEngineConfig): NestedScrollConnection =
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y == 0f) return Offset.Zero
                val horizontalActive = axisLock == SwipeAxisLock.HORIZONTAL_ENGINE ||
                    isMidFlightGlide(config)
                return if (horizontalActive) {
                    Offset(0f, available.y)
                } else {
                    Offset.Zero
                }
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (consumed.y.absoluteValue > 1f) {
                    lastVerticalScrollMs = SystemClock.uptimeMillis()
                    if (axisLock == SwipeAxisLock.UNDECIDED) {
                        axisLock = SwipeAxisLock.VERTICAL_OR_CHILD
                    }
                }
                if (consumed.x.absoluteValue > 1f && axisLock == SwipeAxisLock.UNDECIDED) {
                    // A child horizontal scroller (e.g. filter chips LazyRow / horizontalScroll)
                    // actively scrolled: yield ownership for the rest of this gesture.
                    axisLock = SwipeAxisLock.VERTICAL_OR_CHILD
                }
                return if (consumed.x.absoluteValue > 0.5f && available.x != 0f) {
                    Offset(available.x, 0f)
                } else {
                    Offset.Zero
                }
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (available.y == 0f) return Velocity.Zero
                val horizontalActive = axisLock == SwipeAxisLock.HORIZONTAL_ENGINE ||
                    isMidFlightGlide(config)
                return if (horizontalActive) {
                    Velocity(0f, available.y)
                } else {
                    Velocity.Zero
                }
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (consumed.y.absoluteValue > 50f) {
                    lastVerticalScrollMs = SystemClock.uptimeMillis()
                }
                return if (consumed.x.absoluteValue > 50f && available.x != 0f) {
                    Velocity(available.x, 0f)
                } else {
                    Velocity.Zero
                }
            }
        }
}

/**
 * Dual-pass pointer arbiter modifier:
 * 1. [PointerEventPass.Initial] (top-down): captures velocity samples, catches active mid-glide
 *    swipes instantly, and dispatches synchronous 0-latency drag deltas once horizontally locked.
 *    Exits immediately (`break`) once [SwipeAxisLock.VERTICAL_OR_CHILD] locks so vertical scrolling
 *    has zero parent coroutine wakeups.
 * 2. [PointerEventPass.Main] (bottom-up): honors child scrollables (`LazyColumn`, `verticalScroll`,
 *    `horizontalScroll`, `Slider`), resolves directional intent cleanly, and exits immediately
 *    once an axis lock is chosen.
 */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.swipeEngineInputArbiter(
    controller: SwipeNavigationEngineController,
    configProvider: () -> SwipeEngineConfig,
    tabCount: Int,
    isRtl: Boolean
): Modifier = this
    .pointerInput(controller, tabCount, isRtl) {
        val maxFling = viewConfiguration.maximumFlingVelocity.coerceAtLeast(1000f)
        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial
            )
            val cfgAtDown = configProvider()
            controller.activePointerId = down.id.value
            controller.downPosition = down.position
            controller.currentPosition = down.position
            controller.velocityTracker.resetTracking()
            controller.velocityTracker.addPosition(down.uptimeMillis, down.position)

            val catchingActiveGlide = tabCount > 1 &&
                cfgAtDown.catchActiveGlideEnabled &&
                controller.isMidFlightGlide(cfgAtDown)
            if (catchingActiveGlide) {
                controller.axisLock = SwipeAxisLock.HORIZONTAL_ENGINE
                down.consume()
                controller.startHorizontalSession(initialLogicalDeltaPx = 0f)
            } else {
                // If a child vertical list is currently mid-fling, engage vertical scroll cooldown
                // immediately so touching to continue scrolling never accidentally triggers a tab swipe.
                if (ScrollPerformanceGate.isActivelyScrolling && !controller.isSettling) {
                    controller.lastVerticalScrollMs = SystemClock.uptimeMillis()
                }
                controller.axisLock = SwipeAxisLock.UNDECIDED
            }

            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (controller.axisLock == SwipeAxisLock.VERTICAL_OR_CHILD) {
                        // Vertical scroll or child control took ownership: exit immediately!
                        break
                    }
                    val anyPressed = event.changes.any { it.pressed }
                    if (!anyPressed) {
                        event.changes.firstOrNull { it.id.value == controller.activePointerId }?.let {
                            controller.currentPosition = it.position
                            controller.velocityTracker.addPosition(it.uptimeMillis, it.position)
                        }
                        if (controller.axisLock == SwipeAxisLock.HORIZONTAL_ENGINE) {
                            event.changes.forEach { it.consume() }
                        }
                        break
                    }

                    val activeChange = event.changes.firstOrNull {
                        it.id.value == controller.activePointerId && it.pressed
                    }
                    if (activeChange == null) {
                        val handoff = event.changes.first { it.pressed }
                        controller.activePointerId = handoff.id.value
                        controller.downPosition = handoff.position
                        controller.currentPosition = handoff.position
                        controller.velocityTracker.resetTracking()
                        controller.velocityTracker.addPosition(handoff.uptimeMillis, handoff.position)
                        if (controller.axisLock == SwipeAxisLock.HORIZONTAL_ENGINE) {
                            event.changes.forEach { it.consume() }
                        }
                        continue
                    }

                    controller.currentPosition = activeChange.position
                    val historicalPoints = activeChange.historical
                    if (historicalPoints.isNotEmpty()) {
                        for (hIdx in historicalPoints.indices) {
                            val hp = historicalPoints[hIdx]
                            controller.velocityTracker.addPosition(hp.uptimeMillis, hp.position)
                        }
                    }
                    controller.velocityTracker.addPosition(
                        activeChange.uptimeMillis,
                        activeChange.position
                    )

                    if (controller.axisLock == SwipeAxisLock.HORIZONTAL_ENGINE) {
                        val dx = activeChange.position.x - activeChange.previousPosition.x
                        event.changes.forEach { it.consume() }
                        controller.dispatchLogicalDragDelta(
                            logicalDeltaPx = if (isRtl) -dx else dx
                        )
                    }
                }
            } finally {
                if (controller.axisLock == SwipeAxisLock.HORIZONTAL_ENGINE) {
                    val vx = controller.velocityTracker
                        .calculateVelocity(Velocity(maxFling, maxFling))
                        .x
                    val totalDx = controller.currentPosition.x - controller.downPosition.x
                    // Call finishHorizontalSession BEFORE releasing axisLock so isSettling turns true
                    // before isHorizontalLocked turns false -> zero layout flicker across handoff!
                    controller.finishHorizontalSession(
                        logicalVelocityPxPerSec = if (isRtl) -vx else vx,
                        totalLogicalDisplacementPx = if (isRtl) -totalDx else totalDx,
                        config = configProvider()
                    )
                    controller.axisLock = SwipeAxisLock.UNDECIDED
                }
            }
        }
    }
    .pointerInput(controller, tabCount, isRtl) {
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Main
            )
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val anyPressed = event.changes.any { it.pressed }
                if (!anyPressed) break

                if (controller.axisLock != SwipeAxisLock.UNDECIDED) {
                    break
                }

                if (event.changes.any { it.isConsumed }) {
                    controller.axisLock = SwipeAxisLock.VERTICAL_OR_CHILD
                    break
                }

                val activeChange = event.changes.firstOrNull {
                    it.id.value == controller.activePointerId && it.pressed
                } ?: continue

                val cfg = configProvider()
                val verticalLockSlop = touchSlop * cfg.verticalLockSlopFactor
                val dxFromDown = activeChange.position.x - controller.downPosition.x
                val dyFromDown = activeChange.position.y - controller.downPosition.y
                val absDx = dxFromDown.absoluteValue
                val absDy = dyFromDown.absoluteValue

                val recentlyScrolledVertically =
                    controller.lastVerticalScrollMs > 0L &&
                        (SystemClock.uptimeMillis() - controller.lastVerticalScrollMs) < cfg.verticalScrollCooldownMs
                val horizontalAllowSlop = (touchSlop * if (recentlyScrolledVertically) {
                    cfg.postScrollHorizontalSlopFactor
                } else {
                    cfg.horizontalAllowSlopFactor
                }).coerceAtLeast(cfg.minHorizontalSlopPx)
                val horizontalRatio = if (recentlyScrolledVertically) {
                    cfg.postScrollDirectionalRatio
                } else {
                    cfg.baseDirectionalRatio
                }

                val isVerticalIntent =
                    (absDy >= verticalLockSlop && absDy >= absDx * 1.05f) ||
                        (absDy >= touchSlop * 0.85f && absDx < horizontalAllowSlop)

                if (isVerticalIntent) {
                    controller.axisLock = SwipeAxisLock.VERTICAL_OR_CHILD
                    break
                } else if (
                    tabCount > 1 &&
                    absDx >= horizontalAllowSlop &&
                    absDx > absDy * horizontalRatio
                ) {
                    controller.axisLock = SwipeAxisLock.HORIZONTAL_ENGINE
                    event.changes.forEach { it.consume() }
                    // Smooth zero-jump entry: apply only the displacement past touchSlop so page
                    // glides smoothly from 0px without lurching or lagging behind the finger.
                    val excessDx = if (dxFromDown > 0f) {
                        (dxFromDown - horizontalAllowSlop).coerceAtLeast(0f)
                    } else {
                        (dxFromDown + horizontalAllowSlop).coerceAtMost(0f)
                    }
                    controller.startHorizontalSession(
                        initialLogicalDeltaPx = if (isRtl) -excessDx else excessDx
                    )
                    break
                }
            }
        }
    }

/**
 * Single-Instance Keep-Alive GPU-Only Horizontal Swipe & 0ms Tap Navigation Engine.
 *
 * - **0ms Tap Navigation:** Tapping any tab switches screens on the same VSYNC frame.
 * - **60/90/120Hz GPU-Only Horizontal Swipe:** Dragging & spring-settling mutate ONLY each page's
 *   `graphicsLayer { translationX = ... }` on RenderThread — ZERO recompositions, ZERO re-measures,
 *   ZERO per-frame `Layout` placements, ZERO child `onPlaced` / `CrystalGlassBlurNode` redraws!
 * - **100% Keep-Alive State Retention:** Each tab in [allTabs] is composed once and kept warm in memory.
 */
@Composable
fun <T : Enum<T>> HorizontalSwipeNavigationEngine(
    currentTab: T,
    allTabs: List<T>,
    modifier: Modifier = Modifier,
    prewarmIdleTabs: Boolean = true,
    onTabSelected: (T) -> Unit,
    tabContent: @Composable (T) -> Unit
) {
    val tabCount = allTabs.size
    if (tabCount <= 1) {
        Box(modifier = modifier.fillMaxSize()) {
            tabContent(currentTab)
        }
        return
    }

    val appearance = LocalAppAppearance.current
    val effectivePrewarm = prewarmIdleTabs
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val engineScope = rememberCoroutineScope()
    val config = rememberSwipeEngineConfig(
        appearance = appearance,
        density = density
    )

    val latestCurrentTab by rememberUpdatedState(currentTab)
    val latestOnTabSelected by rememberUpdatedState(onTabSelected)

    val initialIdx = remember(allTabs) { allTabs.indexOf(currentTab).coerceAtLeast(0) }

    // Mount ONLY currentTab on frame #1 so initial window sync finishes in <16ms without
    // measuring multiple heavy tabs simultaneously; neighbors are stagger-mounted right after.
    val mountedTabs = remember(allTabs) {
        mutableStateListOf<T>().apply {
            add(currentTab)
        }
    }

    // Persist newly selected tab cleanly via SideEffect (never mutate SnapshotStateList mid-composition)
    val tabsToRender = if (currentTab in mountedTabs) {
        mountedTabs.toList()
    } else {
        mountedTabs + currentTab
    }
    androidx.compose.runtime.SideEffect {
        if (currentTab !in mountedTabs) {
            mountedTabs.add(currentTab)
        }
    }

    val controller = remember(allTabs, engineScope) {
        SwipeNavigationEngineController(
            initialIndex = allTabs.indexOf(currentTab).coerceAtLeast(0),
            tabCount = tabCount,
            scope = engineScope,
            onRequestNeighborMount = { idx ->
                val tab = allTabs.getOrNull(idx)
                if (tab != null && tab !in mountedTabs) {
                    mountedTabs.add(tab)
                }
            },
            onCommitTabIndex = { committedIdx ->
                val newTab = allTabs.getOrNull(committedIdx)
                if (newTab != null && newTab != latestCurrentTab) {
                    latestOnTabSelected(newTab)
                }
            }
        )
    }

    // Dynamic idle neighbor pre-warming: after cold-start OR after landing on any new tab,
    // stagger-mount its immediate left & right neighbors while completely idle so the NEXT
    // horizontal swipe starts with 0ms composition / measure / placement hitch!
    var hasCompletedColdStartDelay by remember(allTabs) { mutableStateOf(false) }
    val settledActiveIndex = controller.activeIndex
    LaunchedEffect(settledActiveIndex, allTabs, effectivePrewarm) {
        if (!effectivePrewarm) return@LaunchedEffect
        if (!hasCompletedColdStartDelay) {
            withFrameNanos { }
            kotlinx.coroutines.delay(900L)
            hasCompletedColdStartDelay = true
        } else {
            kotlinx.coroutines.delay(180L)
        }
        val neighbors = listOf(
            CircularTabRouter.toRealIndex(settledActiveIndex + 1, tabCount),
            CircularTabRouter.toRealIndex(settledActiveIndex - 1, tabCount)
        ).distinct()
        for (idx in neighbors) {
            val neighborTab = allTabs[idx]
            if (neighborTab !in mountedTabs) {
                if (TabTransitionGate.isTransitioning || ScrollPerformanceGate.isActivelyScrolling) {
                    snapshotFlow { TabTransitionGate.isTransitioning || ScrollPerformanceGate.isActivelyScrolling }
                        .first { !it }
                }
                withFrameNanos { }
                if (neighborTab !in mountedTabs) {
                    mountedTabs.add(neighborTab)
                }
                withFrameNanos { }
                kotlinx.coroutines.delay(160L)
            }
        }
    }

    val latestConfig by rememberUpdatedState(config)

    // Synchronous 0ms tap switch when parent explicitly changes currentTab (e.g. bottom nav / top menu / rail).
    var lastObservedExternalTabIndex by remember(allTabs) { mutableIntStateOf(initialIdx) }
    val targetIdx = allTabs.indexOf(currentTab)
    if (targetIdx >= 0 && targetIdx != lastObservedExternalTabIndex) {
        lastObservedExternalTabIndex = targetIdx
        if (!controller.isHorizontalLocked && targetIdx != controller.activeIndex) {
            controller.syncToExternalTab(targetIdx, config)
        }
    }

    val nestedScrollShield = remember(controller, config) {
        controller.createNestedScrollShield(config)
    }

    DisposableEffect(controller) {
        onDispose {
            controller.dispose()
        }
    }

    fun computeLogicalTranslationX(realIdx: Int): Float {
        val activeIdx = controller.activeIndex.coerceIn(0, tabCount - 1)
        val rawOffset = controller.offsetPx
        val stride = controller.pageStridePx
        val tx = when {
            realIdx == activeIdx -> rawOffset
            rawOffset < -0.5f &&
                realIdx == CircularTabRouter.toRealIndex(activeIdx + 1, tabCount) -> stride + rawOffset
            rawOffset > 0.5f &&
                realIdx == CircularTabRouter.toRealIndex(activeIdx - 1, tabCount) -> -stride + rawOffset
            else -> stride * 2f
        }
        return if (isRtl) -tx else tx
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                pageLeft {
                    controller.animateByStep(stepDelta = -1, config = latestConfig)
                    true
                }
                pageRight {
                    controller.animateByStep(stepDelta = 1, config = latestConfig)
                    true
                }
            }
            .swipeEngineInputArbiter(
                controller = controller,
                configProvider = { latestConfig },
                tabCount = tabCount,
                isRtl = isRtl
            )
    ) {
        Layout(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
            content = {
                for (tab in tabsToRender) {
                    key(tab) {
                        val realIdx = allTabs.indexOf(tab)
                        val pageTxProvider = remember(controller, realIdx, tabCount, isRtl) {
                            { computeLogicalTranslationX(realIdx) }
                        }
                        CompositionLocalProvider(LocalSwipePageTranslationX provides pageTxProvider) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        clip = true
                                        val activeIdx = controller.activeIndex.coerceIn(0, tabCount - 1)
                                        val rawOffset = controller.offsetPx
                                        val stride = controller.pageStridePx
                                        val tx: Float
                                        val visible: Boolean
                                        when {
                                            realIdx == activeIdx -> {
                                                tx = rawOffset
                                                visible = true
                                            }
                                            rawOffset < -0.5f &&
                                                realIdx == CircularTabRouter.toRealIndex(activeIdx + 1, tabCount) -> {
                                                tx = stride + rawOffset
                                                visible = true
                                            }
                                            rawOffset > 0.5f &&
                                                realIdx == CircularTabRouter.toRealIndex(activeIdx - 1, tabCount) -> {
                                                tx = -stride + rawOffset
                                                visible = true
                                            }
                                            else -> {
                                                tx = stride * 2f
                                                visible = false
                                            }
                                        }
                                        translationX = if (isRtl) -tx else tx
                                        alpha = if (visible) 1f else 0f
                                    }
                                    .nestedScroll(nestedScrollShield)
                            ) {
                                tabContent(tab)
                            }
                        }
                    }
                }
            }
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val gapPx = config.pageGapPx.coerceAtLeast(0f)
            controller.updateContainerMetrics(widthPx = width, gapPx = gapPx)

            // Keep ONLY the active 3-slot ring (center, prev, next) measured & stably placed at (0, 0).
            // Neighbors stay pre-placed offscreen (graphicsLayer translationX = 2*stride, alpha = 0f),
            // so starting a drag, moving at 120Hz, and lifting the finger trigger ZERO re-measure & ZERO re-placement!
            val anchorIdx = controller.placementAnchorIndex.coerceIn(0, tabCount - 1)
            val prevAnchorIdx = CircularTabRouter.toRealIndex(anchorIdx - 1, tabCount)
            val nextAnchorIdx = CircularTabRouter.toRealIndex(anchorIdx + 1, tabCount)

            val placeablesByTabIndex = arrayOfNulls<Placeable>(tabCount)
            for (i in measurables.indices) {
                val tab = tabsToRender.getOrNull(i) ?: continue
                val realIdx = allTabs.indexOf(tab)
                if (realIdx == anchorIdx || realIdx == prevAnchorIdx || realIdx == nextAnchorIdx) {
                    placeablesByTabIndex[realIdx] = measurables[i].measure(constraints)
                }
            }

            layout(width, height) {
                if (prevAnchorIdx != anchorIdx) {
                    placeablesByTabIndex[prevAnchorIdx]?.placeRelative(0, 0, zIndex = 0f)
                }
                if (nextAnchorIdx != anchorIdx && nextAnchorIdx != prevAnchorIdx) {
                    placeablesByTabIndex[nextAnchorIdx]?.placeRelative(0, 0, zIndex = 0f)
                }
                placeablesByTabIndex[anchorIdx]?.placeRelative(0, 0, zIndex = 1f)
            }
        }
    }
}
