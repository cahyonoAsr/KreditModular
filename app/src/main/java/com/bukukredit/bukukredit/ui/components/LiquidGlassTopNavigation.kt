package com.bukukredit.bukukredit.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bukukredit.bukukredit.ui.theme.FLOATING_TOP_BAR_HORIZONTAL_MARGIN
import com.bukukredit.bukukredit.ui.theme.LocalCrystalBackdropState
import com.bukukredit.bukukredit.ui.theme.topCurvedBoundaryClearanceFor
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
data class LiquidGlassNavTabItem(
    val id: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

object LiquidGlassTabMath {
    fun clampedIndexForPosition(xPx: Float, totalWidthPx: Float, tabCount: Int): Int {
        if (tabCount <= 1 || totalWidthPx <= 0f) return 0
        val slotW = totalWidthPx / tabCount.toFloat()
        return (xPx / slotW).toInt().coerceIn(0, tabCount - 1)
    }

    fun clampedFractionForPosition(xPx: Float, totalWidthPx: Float, tabCount: Int): Float {
        if (tabCount <= 1 || totalWidthPx <= 0f) return 0f
        val slotW = totalWidthPx / tabCount.toFloat()
        return ((xPx - slotW * 0.5f) / slotW).coerceIn(0f, (tabCount - 1).toFloat())
    }

    fun elasticStretchScaleX(deltaFraction: Float): Float {
        val magnitude = abs(deltaFraction).coerceIn(0f, 1.4f)
        return (1f + magnitude * 0.13f).coerceIn(1f, 1.16f)
    }

    fun elasticStretchScaleY(deltaFraction: Float): Float {
        val magnitude = abs(deltaFraction).coerceIn(0f, 1.4f)
        return (1f - magnitude * 0.05f).coerceIn(0.93f, 1f)
    }
}

/**
 * 100% Video-Faithful Apple Liquid Glass Floating Top Navigation Bar.
 * Renders a crystal-clear optical stadium capsule floating directly over scrollable app content,
 * featuring curved 3D meniscus edge refraction, luminous Fresnel specular rim, chromatic highlight,
 * crisp outlined->filled icons, and an elastic sliding liquid-droplet indicator supporting both
 * tap selection and continuous horizontal finger dragging, paired with a detached circular Liquid
 * Glass utility orb to open the quick workspace menu.
 */
@Composable
fun LiquidGlassTopNavigationBar(
    tabs: List<LiquidGlassNavTabItem>,
    selectedTabId: String,
    onSelectTab: (String) -> Unit,
    isDarkMode: Boolean,
    badDebtCount: Int,
    onOpenMenu: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    if (tabs.isEmpty()) return
    val backdropState = LocalCrystalBackdropState.current
    val useDarkGlass = isDarkMode || backdropState.isDark
    val isCustomPhoto = backdropState.isCustomPhoto
    val useLightIconOnGlass = useDarkGlass || isCustomPhoto
    val statusTopPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = topCurvedBoundaryClearanceFor(statusTopPad)

    val selectedIndex = remember(tabs, selectedTabId) {
        tabs.indexOfFirst { it.id == selectedTabId }.coerceAtLeast(0)
    }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }

    val targetFraction = if (isScrubbing) scrubFraction else selectedIndex.toFloat()
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (isScrubbing) {
            spring(dampingRatio = 0.85f, stiffness = 900f)
        } else {
            spring(dampingRatio = 0.72f, stiffness = 360f)
        },
        label = "liquid_glass_droplet_fraction"
    )

    val dropletVelocityDelta = animatedFraction - targetFraction
    val stretchX by animateFloatAsState(
        targetValue = if (isScrubbing) 1.09f else LiquidGlassTabMath.elasticStretchScaleX(dropletVelocityDelta),
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "liquid_droplet_stretch_x"
    )
    val stretchY by animateFloatAsState(
        targetValue = if (isScrubbing) 1.04f else LiquidGlassTabMath.elasticStretchScaleY(dropletVelocityDelta),
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "liquid_droplet_stretch_y"
    )

    val activeIconColor = if (useLightIconOnGlass) Color.White else Color(0xFF0E1726)
    val inactiveIconColor = if (useLightIconOnGlass) {
        Color.White.copy(alpha = 0.86f)
    } else {
        Color(0xFF1F2D42).copy(alpha = 0.78f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = FLOATING_TOP_BAR_HORIZONTAL_MARGIN,
                end = FLOATING_TOP_BAR_HORIZONTAL_MARGIN,
                top = safeTop
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 468.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1) Primary Floating Apple Liquid Glass Stadium Capsule (5 crisp icons + sliding liquid droplet)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
                    .shadow(
                        elevation = if (useDarkGlass) 16.dp else 10.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = if (useDarkGlass) 0.44f else 0.16f),
                        spotColor = Color.Black.copy(alpha = if (useDarkGlass) 0.50f else 0.20f),
                        clip = false
                    )
                    .clip(CircleShape)
                    .testTag("liquid_glass_top_capsule")
            ) {
                val density = LocalDensity.current
                val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val tabCount = tabs.size
                val horizontalInsetDp = 4.dp
                val horizontalInsetPx = with(density) { horizontalInsetDp.toPx() }
                val usableWidthPx = (totalWidthPx - horizontalInsetPx * 2f).coerceAtLeast(1f)
                val slotWidthPx = usableWidthPx / tabCount.toFloat()
                val slotWidthDp = with(density) { slotWidthPx.toDp() }

                // Layer A: Crystal-Clear Optical Liquid Glass Shell with 3D Meniscus Refraction & Fresnel Rim
                LiquidGlassOpticalShellCanvas(
                    useDarkGlass = useDarkGlass,
                    isCustomPhoto = isCustomPhoto,
                    modifier = Modifier.fillMaxSize()
                )

                // Layer B: Elastic Sliding Glossy Liquid Droplet Indicator Pill
                val dropletXOffsetPx = (horizontalInsetPx + animatedFraction * slotWidthPx).roundToInt()
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(dropletXOffsetPx, 0) }
                        .width(slotWidthDp)
                        .fillMaxHeight()
                        .padding(vertical = 4.5.dp, horizontal = 1.5.dp)
                        .graphicsLayer {
                            scaleX = stretchX
                            scaleY = stretchY
                        }
                        .shadow(
                            elevation = if (isScrubbing) 10.dp else 5.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = if (useDarkGlass) 0.34f else 0.14f),
                            spotColor = Color.White.copy(alpha = if (useDarkGlass) 0.18f else 0.45f),
                            clip = false
                        )
                        .clip(CircleShape)
                ) {
                    LiquidGlassDropletCanvas(
                        useDarkGlass = useDarkGlass,
                        isCustomPhoto = isCustomPhoto,
                        isElevated = isScrubbing,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Layer C: Interactive Touch & Continuous Horizontal Drag/Scrub Overlay + Outlined->Filled Icons
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalInsetDp)
                        .pointerInput(tabs, totalWidthPx) {
                            detectTapGestures { offset ->
                                val idx = LiquidGlassTabMath.clampedIndexForPosition(
                                    xPx = offset.x,
                                    totalWidthPx = usableWidthPx,
                                    tabCount = tabCount
                                )
                                tabs.getOrNull(idx)?.let { onSelectTab(it.id) }
                            }
                        }
                        .pointerInput(tabs, totalWidthPx) {
                            detectHorizontalDragGestures(
                                onDragStart = { startOffset ->
                                    isScrubbing = true
                                    scrubFraction = LiquidGlassTabMath.clampedFractionForPosition(
                                        xPx = startOffset.x,
                                        totalWidthPx = usableWidthPx,
                                        tabCount = tabCount
                                    )
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val nextFrac = LiquidGlassTabMath.clampedFractionForPosition(
                                        xPx = change.position.x,
                                        totalWidthPx = usableWidthPx,
                                        tabCount = tabCount
                                    )
                                    scrubFraction = nextFrac
                                    val hoveredIdx = nextFrac.roundToInt().coerceIn(0, tabCount - 1)
                                    val hoveredTab = tabs.getOrNull(hoveredIdx)
                                    if (hoveredTab != null && hoveredTab.id != selectedTabId) {
                                        onSelectTab(hoveredTab.id)
                                    }
                                },
                                onDragEnd = {
                                    val finalIdx = scrubFraction.roundToInt().coerceIn(0, tabCount - 1)
                                    isScrubbing = false
                                    tabs.getOrNull(finalIdx)?.let { onSelectTab(it.id) }
                                },
                                onDragCancel = {
                                    isScrubbing = false
                                }
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val highlightedIndex = if (isScrubbing) {
                        scrubFraction.roundToInt().coerceIn(0, tabCount - 1)
                    } else {
                        selectedIndex
                    }
                    tabs.forEachIndexed { idx, tab ->
                        val isSelected = idx == highlightedIndex
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.10f else 1.0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = 420f
                            ),
                            label = "liquid_icon_scale_${tab.id}"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .semantics {
                                    contentDescription = tab.label
                                    selected = isSelected
                                }
                                .testTag("liquid_top_nav_${tab.id.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = if (isSelected) activeIconColor else inactiveIconColor,
                                modifier = Modifier
                                    .size(24.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                            )
                        }
                    }
                }
            }

            // 2) Detached Circular Liquid Glass Menu Orb (opens Liquid Glass Top Menu Overlay)
            if (onOpenMenu != null) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .shadow(
                            elevation = if (useDarkGlass) 14.dp else 10.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = if (useDarkGlass) 0.42f else 0.16f),
                            spotColor = Color.Black.copy(alpha = if (useDarkGlass) 0.48f else 0.20f),
                            clip = false
                        )
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onOpenMenu
                        )
                        .testTag("liquid_glass_top_menu_orb"),
                    contentAlignment = Alignment.Center
                ) {
                    LiquidGlassOpticalShellCanvas(
                        useDarkGlass = useDarkGlass,
                        isCustomPhoto = isCustomPhoto,
                        modifier = Modifier.fillMaxSize()
                    )
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = "Buka Menu Liquid Glass",
                        tint = activeIconColor,
                        modifier = Modifier.size(21.dp)
                    )
                    if (badDebtCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(9.dp)
                                .shadow(4.dp, CircleShape, ambientColor = Color(0xFFFF3B5C), spotColor = Color(0xFFFF3B5C), clip = false)
                                .clip(CircleShape)
                                .background(Color(0xFFFF3B5C))
                                .border(1.2.dp, Color.White, CircleShape)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Multi-layer optical water-glass stadium shell matching the video's transparent liquid capsule:
 * - Ultra-clear translucent water body so live scrolling content shows directly behind the glass
 * - 3D thick-glass curved inner meniscus shadow + bright upper internal caustic bounce
 * - Subtle iridescent chromatic edge dispersion (icy cyan & soft pearl)
 * - Crisp luminous white Fresnel specular rim
 */
@Composable
private fun LiquidGlassOpticalShellCanvas(
    useDarkGlass: Boolean,
    isCustomPhoto: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val r = h * 0.5f
        val clipPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(0f, 0f, w, h),
                    cornerRadius = CornerRadius(r, r)
                )
            )
        }

        clipPath(clipPath) {
            // 1) Ultra-clear translucent liquid glass body (keeps scrolling content clearly visible!)
            val bodyBrush = when {
                useDarkGlass -> Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.22f),
                    0.20f to Color(0xFF141C2A).copy(alpha = 0.30f),
                    0.78f to Color(0xFF0E1522).copy(alpha = 0.36f),
                    1.0f to Color.White.copy(alpha = 0.14f)
                )
                isCustomPhoto -> Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.34f),
                    0.24f to Color(0xFF202630).copy(alpha = 0.16f),
                    0.78f to Color(0xFF1C222C).copy(alpha = 0.20f),
                    1.0f to Color.White.copy(alpha = 0.22f)
                )
                else -> Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = 0.62f),
                    0.22f to Color(0xFFD6E0EC).copy(alpha = 0.44f),
                    0.78f to Color(0xFFC9D5E4).copy(alpha = 0.50f),
                    1.0f to Color.White.copy(alpha = 0.52f)
                )
            }
            drawRect(brush = bodyBrush)

            // 2) Top curved gloss specular arc (convex water-lens surface reflection)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = if (useDarkGlass) 0.28f else 0.52f),
                    0.55f to Color.White.copy(alpha = if (useDarkGlass) 0.06f else 0.12f),
                    1.0f to Color.Transparent
                ),
                topLeft = Offset(w * 0.03f, 1.dp.toPx()),
                size = Size(w * 0.94f, h * 0.42f),
                cornerRadius = CornerRadius(r * 0.85f, r * 0.85f)
            )

            // 3) 3D Curved Meniscus Inner Refraction Ring (gives authentic thick-glass optical edge)
            val meniscusStrokePx = 3.2.dp.toPx()
            val meniscusInset = 2.0.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = if (useDarkGlass) 0.34f else 0.72f),
                    0.35f to Color(0xFF7DD3FC).copy(alpha = if (useDarkGlass) 0.16f else 0.20f),
                    0.70f to Color.Black.copy(alpha = if (useDarkGlass) 0.32f else 0.10f),
                    1.0f to Color.White.copy(alpha = if (useDarkGlass) 0.26f else 0.58f)
                ),
                topLeft = Offset(meniscusInset, meniscusInset),
                size = Size(
                    (w - meniscusInset * 2f).coerceAtLeast(0f),
                    (h - meniscusInset * 2f).coerceAtLeast(0f)
                ),
                cornerRadius = CornerRadius((r - meniscusInset).coerceAtLeast(0f), (r - meniscusInset).coerceAtLeast(0f)),
                style = Stroke(width = meniscusStrokePx)
            )

            // 4) Subtle Prismatic Chromatic Edge Dispersion (left cyan & right violet-white sheen)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    0.0f to Color(0xFF7DD3FC).copy(alpha = if (useDarkGlass) 0.24f else 0.26f),
                    0.18f to Color.Transparent,
                    0.82f to Color.Transparent,
                    1.0f to Color(0xFFC4B5FD).copy(alpha = if (useDarkGlass) 0.22f else 0.24f)
                ),
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(r, r)
            )
        }

        // 5) Razor-Sharp Luminous White Fresnel Outer Specular Rim
        val rimStrokePx = 1.45.dp.toPx()
        val rimInset = rimStrokePx * 0.5f
        drawRoundRect(
            brush = Brush.linearGradient(
                0.0f to Color.White.copy(alpha = if (useDarkGlass) 0.86f else 0.98f),
                0.22f to Color.White.copy(alpha = if (useDarkGlass) 0.42f else 0.64f),
                0.50f to Color(0xFFE0F2FE).copy(alpha = if (useDarkGlass) 0.24f else 0.44f),
                0.78f to Color.White.copy(alpha = if (useDarkGlass) 0.46f else 0.68f),
                1.0f to Color.White.copy(alpha = if (useDarkGlass) 0.80f else 0.94f)
            ),
            topLeft = Offset(rimInset, rimInset),
            size = Size((w - rimStrokePx).coerceAtLeast(0f), (h - rimStrokePx).coerceAtLeast(0f)),
            cornerRadius = CornerRadius((r - rimInset).coerceAtLeast(0f), (r - rimInset).coerceAtLeast(0f)),
            style = Stroke(width = rimStrokePx)
        )
    }
}

/**
 * Glossy translucent Liquid Droplet Indicator pill that glides smoothly under the active tab.
 */
@Composable
private fun LiquidGlassDropletCanvas(
    useDarkGlass: Boolean,
    isCustomPhoto: Boolean,
    isElevated: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val r = h * 0.5f
        val boost = if (isElevated) 0.10f else 0f

        val fillBrush = when {
            useDarkGlass || isCustomPhoto -> Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = (0.40f + boost).coerceAtMost(0.60f)),
                0.45f to Color.White.copy(alpha = (0.24f + boost).coerceAtMost(0.42f)),
                1.0f to Color.White.copy(alpha = (0.30f + boost).coerceAtMost(0.48f))
            )
            else -> Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = 0.96f),
                0.55f to Color.White.copy(alpha = 0.80f),
                1.0f to Color(0xFFEAF3FF).copy(alpha = 0.90f)
            )
        }
        drawRoundRect(
            brush = fillBrush,
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(r, r)
        )

        // Inner top convex highlight crescent
        drawRoundRect(
            brush = Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = if (useDarkGlass || isCustomPhoto) 0.42f else 0.72f),
                1.0f to Color.Transparent
            ),
            topLeft = Offset(w * 0.08f, 1.dp.toPx()),
            size = Size(w * 0.84f, h * 0.42f),
            cornerRadius = CornerRadius(r * 0.8f, r * 0.8f)
        )

        // Bright specular droplet rim
        val strokePx = 1.2.dp.toPx()
        val inset = strokePx * 0.5f
        drawRoundRect(
            brush = Brush.linearGradient(
                0.0f to Color.White.copy(alpha = if (useDarkGlass || isCustomPhoto) 0.90f else 1.0f),
                0.45f to Color.White.copy(alpha = if (useDarkGlass || isCustomPhoto) 0.34f else 0.55f),
                1.0f to Color.White.copy(alpha = if (useDarkGlass || isCustomPhoto) 0.72f else 0.92f)
            ),
            topLeft = Offset(inset, inset),
            size = Size((w - strokePx).coerceAtLeast(0f), (h - strokePx).coerceAtLeast(0f)),
            cornerRadius = CornerRadius((r - inset).coerceAtLeast(0f), (r - inset).coerceAtLeast(0f)),
            style = Stroke(width = strokePx)
        )
    }
}
