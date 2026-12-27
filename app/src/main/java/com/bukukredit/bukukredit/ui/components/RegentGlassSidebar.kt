package com.bukukredit.bukukredit.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.ui.theme.LocalCrystalBackdropState
import com.bukukredit.bukukredit.ui.theme.crystalGlassBackdrop
import com.bukukredit.bukukredit.ui.theme.rememberSmoothVerticalFlingBehavior
import com.bukukredit.bukukredit.ui.theme.topCurvedBoundaryClearanceFor
import kotlinx.coroutines.delay

private val RegentMotionEasing = CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f)

private data class RegentNavItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val selected: Boolean = false,
    val badgeCount: Int = 0,
    val isAlertBadge: Boolean = false,
    val onClick: () -> Unit
)

private data class RegentSubShortcutItem(
    val id: String,
    val label: String,
    val dotColor: Color,
    val onClick: () -> Unit
)

/**
 * 100% Faithful Regent Studio Collapsible Floating Glass Sidebar:
 * - Tucked translucent edge handle (optional zero-obstruction mode)
 * - Collapsed slim floating frosted glass pill rail with floating glass tooltips & circular `>` expand badge
 * - Spring-morphed expanded frosted glass panel with Search (`⌘K`), `UTAMA` / `WORKSPACE`, active glass pill,
 *   frosted numeric badge, glowing pink unread badge, `Alat & Pintasan` colored-dot accordion, live glowing
 *   violet-magenta `Mode Malam` toggle switch, and profile footer
 * - In-panel horizontal slide drilldown (`Notifikasi & Macet`) with colored circular avatars and violet-magenta CTA
 */
@Composable
fun RegentGlassSidebarOverlay(
    panelMode: RegentSidebarPanelMode,
    onPanelModeChange: (RegentSidebarPanelMode) -> Unit,
    storeName: String,
    actorName: String,
    roleLabel: String,
    appMode: AppOperatingMode,
    activeTabId: String,
    activeCreditsCount: Int,
    overdueCustomersCount: Int,
    alertItems: List<RegentSidebarAlertItem>,
    isDarkMode: Boolean,
    hideBottomNavBar: Boolean,
    canOpenRegionDivision: Boolean,
    canOpenSuperAdmin: Boolean,
    canOpenSoundSettings: Boolean,
    canToggleBottomNavBar: Boolean,
    showCreditsTab: Boolean,
    showCatalogTab: Boolean,
    showReportsTab: Boolean,
    canOpenOverdueCustomers: Boolean,
    canOpenCalculator: Boolean,
    canOpenDailyRemittance: Boolean,
    canCustomizeAppearance: Boolean,
    onSelectTab: (String) -> Unit,
    onOpenOverdueCustomers: () -> Unit,
    onOpenCalculator: () -> Unit,
    onOpenDailyRemittance: () -> Unit,
    onOpenRegionDivision: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    onPickGalleryBackground: () -> Unit,
    onSwitchToNovaStudio: () -> Unit,
    onOpenSuperAdmin: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleHideBottomNavBar: (Boolean) -> Unit
) {
    val isHutang = appMode == AppOperatingMode.HUTANG_PIUTANG
    val backdropState = LocalCrystalBackdropState.current
    val useDarkGlass = isDarkMode || backdropState.isDark
    val statusTopPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBotPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val safeTopStart = topCurvedBoundaryClearanceFor(statusTopPad) + 64.dp

    var searchQuery by remember { mutableStateOf("") }
    var toolsAccordionExpanded by remember { mutableStateOf(true) }
    var railTooltipLabel by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(railTooltipLabel) {
        if (railTooltipLabel != null) {
            delay(1500L)
            railTooltipLabel = null
        }
    }

    val isExpanded = panelMode == RegentSidebarPanelMode.EXPANDED_MAIN ||
        panelMode == RegentSidebarPanelMode.EXPANDED_ALERTS

    BackHandler(enabled = isExpanded) {
        onPanelModeChange(RegentGlassSidebarLogic.stepBack(panelMode))
    }

    // Faithful Regent Studio glass palette (Day Frost vs Night Obsidian Frost)
    val glassTint = if (useDarkGlass) Color(0xFF10111D) else Color(0xFF2C2A3B)
    val glassAlpha = if (useDarkGlass) 0.68f else 0.36f
    val primaryText = Color.White
    val secondaryText = Color.White.copy(alpha = if (useDarkGlass) 0.72f else 0.84f)
    val sectionLabelColor = Color.White.copy(alpha = 0.62f)
    val dividerColor = Color.White.copy(alpha = 0.14f)
    val activePillBg = Color.White.copy(alpha = if (useDarkGlass) 0.15f else 0.24f)
    val activePillBorder = Color.White.copy(alpha = if (useDarkGlass) 0.34f else 0.56f)

    val effectiveAlertBadgeCount = remember(overdueCustomersCount, alertItems) {
        maxOf(overdueCustomersCount, alertItems.count { it.isUrgent })
    }

    val mainItems = remember(
        activeTabId,
        isHutang,
        activeCreditsCount,
        showCreditsTab,
        showCatalogTab,
        showReportsTab
    ) {
        buildList {
            add(
                RegentNavItem(
                    id = "DASHBOARD",
                    label = "Beranda",
                    icon = Icons.Rounded.GridView,
                    selected = activeTabId == "DASHBOARD",
                    onClick = {
                        onSelectTab("DASHBOARD")
                        onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                    }
                )
            )
            if (showCreditsTab) {
                add(
                    RegentNavItem(
                        id = "CREDITS",
                        label = if (isHutang) "Hutang Piutang" else "Kredit",
                        icon = if (isHutang) Icons.Rounded.AccountBalanceWallet else Icons.Rounded.CalendarToday,
                        selected = activeTabId == "CREDITS",
                        badgeCount = activeCreditsCount,
                        onClick = {
                            onSelectTab("CREDITS")
                            onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                        }
                    )
                )
            }
            if (showCatalogTab) {
                add(
                    RegentNavItem(
                        id = "CATALOG",
                        label = if (isHutang) "Debitur & Paket" else "Data & Pelanggan",
                        icon = Icons.Rounded.Layers,
                        selected = activeTabId == "CATALOG",
                        onClick = {
                            onSelectTab("CATALOG")
                            onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                        }
                    )
                )
            }
            if (showReportsTab) {
                add(
                    RegentNavItem(
                        id = "REPORTS",
                        label = "Laporan",
                        icon = Icons.Rounded.BarChart,
                        selected = activeTabId == "REPORTS",
                        onClick = {
                            onSelectTab("REPORTS")
                            onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                        }
                    )
                )
            }
        }
    }

    val toolShortcuts = remember(
        canOpenCalculator,
        canOpenDailyRemittance,
        canOpenRegionDivision,
        canOpenSoundSettings,
        canCustomizeAppearance
    ) {
        buildList {
            if (canOpenCalculator) {
                add(
                    RegentSubShortcutItem(
                        id = "CALCULATOR",
                        label = "Kalkulator Cicilan",
                        dotColor = Color(0xFF38BDF8), // Cyan dot (matches Websites)
                        onClick = {
                            onOpenCalculator()
                            onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                        }
                    )
                )
            }
            if (canOpenDailyRemittance) {
                add(
                    RegentSubShortcutItem(
                        id = "REMITTANCE",
                        label = "Setoran Harian",
                        dotColor = Color(0xFF34D399), // Emerald dot (matches Apps)
                        onClick = {
                            onOpenDailyRemittance()
                            onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                        }
                    )
                )
            }
            if (canOpenRegionDivision) {
                add(
                    RegentSubShortcutItem(
                        id = "REGIONS",
                        label = "Pembagian Wilayah",
                        dotColor = Color(0xFFFB923C), // Amber-Orange dot (matches Automations)
                        onClick = {
                            onOpenRegionDivision()
                            onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                        }
                    )
                )
            } else if (canOpenSoundSettings) {
                add(
                    RegentSubShortcutItem(
                        id = "SOUND",
                        label = "Efek Suara",
                        dotColor = Color(0xFFFB923C),
                        onClick = {
                            onOpenSoundSettings()
                            onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                        }
                    )
                )
            }
            if (canCustomizeAppearance) {
                add(
                    RegentSubShortcutItem(
                        id = "WALLPAPER",
                        label = "Ganti Latar Galeri",
                        dotColor = Color(0xFFA855F7),
                        onClick = {
                            onPickGalleryBackground()
                            onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                        }
                    )
                )
                add(
                    RegentSubShortcutItem(
                        id = "SWITCH_NOVA",
                        label = "Nuansa Nova Studio",
                        dotColor = Color(0xFFF472B6),
                        onClick = {
                            onSwitchToNovaStudio()
                            onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                        }
                    )
                )
            }
        }
    }

    val normalizedQuery = searchQuery.trim()
    val filteredMain = remember(mainItems, normalizedQuery) {
        if (normalizedQuery.isEmpty()) mainItems
        else mainItems.filter { it.label.contains(normalizedQuery, ignoreCase = true) }
    }
    val filteredTools = remember(toolShortcuts, normalizedQuery) {
        if (normalizedQuery.isEmpty()) toolShortcuts
        else toolShortcuts.filter { it.label.contains(normalizedQuery, ignoreCase = true) }
    }

    val targetPanelWidth by animateDpAsState(
        targetValue = when (panelMode) {
            RegentSidebarPanelMode.TUCKED_EDGE -> 22.dp
            RegentSidebarPanelMode.COLLAPSED_RAIL -> 58.dp
            RegentSidebarPanelMode.EXPANDED_MAIN,
            RegentSidebarPanelMode.EXPANDED_ALERTS -> 286.dp
        },
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "regent_sidebar_width"
    )
    val targetCornerRadius by animateDpAsState(
        targetValue = if (isExpanded) 28.dp else 30.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
        label = "regent_sidebar_corner"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim when expanded so tapping outside collapses smoothly back to the slim pill rail
        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(tween(200, easing = RegentMotionEasing)),
            exit = fadeOut(tween(160, easing = RegentMotionEasing))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (useDarkGlass) 0.42f else 0.24f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL) }
                    )
                    .testTag("regent_sidebar_scrim")
            )
        }

        // Tucked minimal edge handle for full-width unobstructed reading when user swipes rail left
        if (panelMode == RegentSidebarPanelMode.TUCKED_EDGE) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 2.dp)
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onPanelModeChange(RegentGlassSidebarLogic.restoreFromEdge()) }
                    )
                    .testTag("regent_sidebar_edge_restore"),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .height(74.dp)
                        .shadow(8.dp, RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp), clip = false)
                        .clip(RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFF7C3AED).copy(alpha = 0.85f),
                                    Color(0xFFEC4899).copy(alpha = 0.85f)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.60f),
                            shape = RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Tampilkan Regent Glass Sidebar",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            return@Box
        }

        // Main Floating Glass Capsule / Expanded Sidebar Container
        Box(
            modifier = Modifier
                .align(if (isExpanded) Alignment.CenterStart else Alignment.CenterStart)
                .padding(
                    start = if (isExpanded) 14.dp else 10.dp,
                    top = safeTopStart.coerceAtLeast(statusTopPad + 68.dp),
                    bottom = navBotPad + 86.dp
                )
        ) {
            // Outer glass panel with real blurred backdrop slice + specular white rim
            Box(
                modifier = Modifier
                    .width(targetPanelWidth)
                    .widthIn(max = 304.dp)
                    .shadow(
                        elevation = if (isExpanded) 20.dp else 14.dp,
                        shape = RoundedCornerShape(targetCornerRadius),
                        ambientColor = Color.Black.copy(alpha = if (useDarkGlass) 0.56f else 0.28f),
                        spotColor = Color(0xFF7C3AED).copy(alpha = if (useDarkGlass) 0.28f else 0.16f),
                        clip = false
                    )
                    .crystalGlassBackdrop(
                        cornerRadiusDp = targetCornerRadius,
                        tintColor = glassTint,
                        tintAlpha = glassAlpha,
                        drawCrystalRim = true
                    )
                    .then(
                        if (!isExpanded) {
                            Modifier.pointerInput(panelMode) {
                                detectHorizontalDragGestures { _, dragAmount ->
                                    if (dragAmount < -22f) {
                                        onPanelModeChange(RegentGlassSidebarLogic.tuckToEdge())
                                    } else if (dragAmount > 22f) {
                                        onPanelModeChange(RegentSidebarPanelMode.EXPANDED_MAIN)
                                    }
                                }
                            }
                        } else {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                        }
                    )
                    .testTag("regent_sidebar_container")
            ) {
                AnimatedContent(
                    targetState = panelMode,
                    transitionSpec = {
                        when {
                            targetState == RegentSidebarPanelMode.EXPANDED_ALERTS &&
                                initialState == RegentSidebarPanelMode.EXPANDED_MAIN -> {
                                (slideInHorizontally(tween(240, easing = RegentMotionEasing)) { it / 3 } +
                                    fadeIn(tween(220))) togetherWith
                                    (slideOutHorizontally(tween(200, easing = RegentMotionEasing)) { -it / 4 } +
                                        fadeOut(tween(160)))
                            }
                            targetState == RegentSidebarPanelMode.EXPANDED_MAIN &&
                                initialState == RegentSidebarPanelMode.EXPANDED_ALERTS -> {
                                (slideInHorizontally(tween(240, easing = RegentMotionEasing)) { -it / 3 } +
                                    fadeIn(tween(220))) togetherWith
                                    (slideOutHorizontally(tween(200, easing = RegentMotionEasing)) { it / 4 } +
                                        fadeOut(tween(160)))
                            }
                            else -> {
                                fadeIn(tween(220, easing = RegentMotionEasing)) togetherWith
                                    fadeOut(tween(150, easing = RegentMotionEasing))
                            }
                        }.using(SizeTransform(clip = false))
                    },
                    label = "regent_sidebar_panel_morph"
                ) { mode ->
                    when (mode) {
                        RegentSidebarPanelMode.COLLAPSED_RAIL -> {
                            RegentCollapsedGlassRailContent(
                                storeName = storeName,
                                actorName = actorName,
                                mainItems = mainItems,
                                alertCount = effectiveAlertBadgeCount,
                                activeTabId = activeTabId,
                                isDarkMode = useDarkGlass,
                                onExpandSearch = { onPanelModeChange(RegentSidebarPanelMode.EXPANDED_MAIN) },
                                onSelectRailItem = { item ->
                                    railTooltipLabel = item.label
                                    item.onClick()
                                },
                                onOpenAlerts = {
                                    railTooltipLabel = "Notifikasi"
                                    onPanelModeChange(RegentSidebarPanelMode.EXPANDED_ALERTS)
                                },
                                onOpenTools = {
                                    toolsAccordionExpanded = true
                                    onPanelModeChange(RegentSidebarPanelMode.EXPANDED_MAIN)
                                },
                                onOpenSettings = {
                                    railTooltipLabel = "Pengaturan"
                                    onSelectTab("SETTINGS")
                                },
                                onToggleDarkMode = { onToggleDarkMode(!useDarkGlass) },
                                onTuckRail = { onPanelModeChange(RegentGlassSidebarLogic.tuckToEdge()) }
                            )
                        }

                        RegentSidebarPanelMode.EXPANDED_MAIN -> {
                            RegentExpandedMainContent(
                                storeName = storeName,
                                actorName = actorName,
                                roleLabel = roleLabel,
                                workspaceSubtitle = if (isHutang) "Hutang Piutang" else "Kredit Workspace",
                                searchQuery = searchQuery,
                                onSearchQueryChange = { searchQuery = it },
                                mainItems = filteredMain,
                                toolShortcuts = filteredTools,
                                toolsExpanded = toolsAccordionExpanded || normalizedQuery.isNotEmpty(),
                                onToggleToolsExpanded = { toolsAccordionExpanded = !toolsAccordionExpanded },
                                alertCount = effectiveAlertBadgeCount,
                                canOpenAlerts = canOpenOverdueCustomers || alertItems.isNotEmpty(),
                                onOpenAlerts = { onPanelModeChange(RegentSidebarPanelMode.EXPANDED_ALERTS) },
                                activeTabId = activeTabId,
                                canOpenSuperAdmin = canOpenSuperAdmin,
                                canToggleBottomNavBar = canToggleBottomNavBar,
                                hideBottomNavBar = hideBottomNavBar,
                                isDarkMode = useDarkGlass,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                sectionLabelColor = sectionLabelColor,
                                dividerColor = dividerColor,
                                activePillBg = activePillBg,
                                activePillBorder = activePillBorder,
                                onOpenSettings = {
                                    onSelectTab("SETTINGS")
                                    onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                                },
                                onOpenSuperAdmin = {
                                    onOpenSuperAdmin()
                                    onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                                },
                                onToggleDarkMode = onToggleDarkMode,
                                onToggleHideBottomNavBar = onToggleHideBottomNavBar
                            )
                        }

                        RegentSidebarPanelMode.EXPANDED_ALERTS -> {
                            RegentAlertsDrilldownContent(
                                alertItems = alertItems,
                                urgentCount = effectiveAlertBadgeCount,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                dividerColor = dividerColor,
                                onBack = { onPanelModeChange(RegentSidebarPanelMode.EXPANDED_MAIN) },
                                onClickAlert = { alert ->
                                    if (alert.opensOverdueRegistry && canOpenOverdueCustomers) {
                                        onOpenOverdueCustomers()
                                    } else {
                                        onSelectTab("CREDITS")
                                    }
                                    onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                                },
                                onPrimaryCta = {
                                    if (canOpenOverdueCustomers) {
                                        onOpenOverdueCustomers()
                                    } else {
                                        onSelectTab("CREDITS")
                                    }
                                    onPanelModeChange(RegentSidebarPanelMode.COLLAPSED_RAIL)
                                }
                            )
                        }

                        RegentSidebarPanelMode.TUCKED_EDGE -> Unit
                    }
                }
            }

            // Iconic circular docked rim chevron button (`>` when collapsed, `<` when expanded)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 22.dp, y = 10.dp)
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onPanelModeChange(RegentGlassSidebarLogic.toggleExpandCollapse(panelMode)) }
                    )
                    .testTag("regent_sidebar_toggle_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .shadow(6.dp, CircleShape, clip = false)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.92f))
                        .border(1.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isExpanded) {
                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft
                        } else {
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight
                        },
                        contentDescription = if (isExpanded) "Ciutkan sidebar" else "Perluas sidebar",
                        tint = Color(0xFF1A1829),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Floating Frosted Glass Tooltip Pill when tapping icons on collapsed rail (frames 00:01, 00:02, 00:14)
            AnimatedVisibility(
                visible = !isExpanded && railTooltipLabel != null,
                enter = fadeIn(tween(140)) + slideInHorizontally(tween(180)) { -it / 3 },
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 128.dp, y = 92.dp)
            ) {
                Box(
                    modifier = Modifier
                        .shadow(8.dp, RoundedCornerShape(12.dp), clip = false)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1A1B2C).copy(alpha = 0.78f))
                        .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = railTooltipLabel.orEmpty(),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun RegentCollapsedGlassRailContent(
    storeName: String,
    actorName: String,
    mainItems: List<RegentNavItem>,
    alertCount: Int,
    activeTabId: String,
    isDarkMode: Boolean,
    onExpandSearch: () -> Unit,
    onSelectRailItem: (RegentNavItem) -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onTuckRail: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Brand circular monogram emblem
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onExpandSearch
                )
                .testTag("regent_rail_brand"),
            contentAlignment = Alignment.Center
        ) {
            RegentBrandMonogramBadge(letter = storeName, sizeDp = 36.dp)
        }

        // Search icon
        RegentRailIconSlot(
            icon = Icons.Rounded.Search,
            contentDescription = "Cari menu",
            selected = false,
            testTag = "regent_rail_search",
            onClick = onExpandSearch
        )

        // Primary navigation tabs
        mainItems.forEach { item ->
            RegentRailIconSlot(
                icon = item.icon,
                contentDescription = item.label,
                selected = item.selected,
                testTag = "regent_rail_${item.id.lowercase()}",
                onClick = { onSelectRailItem(item) }
            )
        }

        // Notifications / Messages drilldown icon with glowing magenta dot
        RegentRailIconSlot(
            icon = Icons.Rounded.ChatBubbleOutline,
            contentDescription = "Notifikasi & Macet",
            selected = false,
            showPinkDot = alertCount > 0,
            testTag = "regent_rail_alerts",
            onClick = onOpenAlerts
        )

        // Tools / Projects icon
        RegentRailIconSlot(
            icon = Icons.Rounded.FolderOpen,
            contentDescription = "Alat & Pintasan",
            selected = false,
            testTag = "regent_rail_tools",
            onClick = onOpenTools
        )

        // Settings icon
        RegentRailIconSlot(
            icon = Icons.Rounded.Tune,
            contentDescription = "Pengaturan",
            selected = activeTabId == "SETTINGS",
            testTag = "regent_rail_settings",
            onClick = onOpenSettings
        )

        // Quick Night Mode icon
        RegentRailIconSlot(
            icon = if (isDarkMode) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
            contentDescription = "Mode Malam",
            selected = false,
            tintOverride = if (isDarkMode) Color(0xFFF472B6) else Color.White.copy(alpha = 0.90f),
            testTag = "regent_rail_night_mode",
            onClick = onToggleDarkMode
        )

        // Subtle tuck-to-edge button so user can hide rail with one tap whenever desired
        RegentRailIconSlot(
            icon = Icons.Rounded.VisibilityOff,
            contentDescription = "Sembunyikan ke tepi",
            selected = false,
            tintOverride = Color.White.copy(alpha = 0.62f),
            testTag = "regent_rail_tuck",
            onClick = onTuckRail
        )

        Spacer(modifier = Modifier.height(2.dp))

        // Bottom circular user avatar pill (matches dark circle `A` with white rim in frames 00:01 & 00:13)
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onExpandSearch
                )
                .testTag("regent_rail_avatar"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF141524).copy(alpha = 0.85f))
                    .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = RegentGlassSidebarLogic.extractInitial(actorName.ifBlank { storeName }, "A"),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun RegentRailIconSlot(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    showPinkDot: Boolean = false,
    tintOverride: Color? = null,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .then(
                    if (selected) {
                        Modifier
                            .background(Color.White.copy(alpha = 0.24f))
                            .border(1.dp, Color.White.copy(alpha = 0.56f), RoundedCornerShape(12.dp))
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tintOverride ?: if (selected) Color.White else Color.White.copy(alpha = 0.86f),
                modifier = Modifier.size(20.dp)
            )
            if (showPinkDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(Color(0xFFEC4899), Color(0xFFF43F5E)))
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun RegentExpandedMainContent(
    storeName: String,
    actorName: String,
    roleLabel: String,
    workspaceSubtitle: String,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    mainItems: List<RegentNavItem>,
    toolShortcuts: List<RegentSubShortcutItem>,
    toolsExpanded: Boolean,
    onToggleToolsExpanded: () -> Unit,
    alertCount: Int,
    canOpenAlerts: Boolean,
    onOpenAlerts: () -> Unit,
    activeTabId: String,
    canOpenSuperAdmin: Boolean,
    canToggleBottomNavBar: Boolean,
    hideBottomNavBar: Boolean,
    isDarkMode: Boolean,
    primaryText: Color,
    secondaryText: Color,
    sectionLabelColor: Color,
    dividerColor: Color,
    activePillBg: Color,
    activePillBorder: Color,
    onOpenSettings: () -> Unit,
    onOpenSuperAdmin: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleHideBottomNavBar: (Boolean) -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (toolsExpanded) 90f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f),
        label = "regent_tools_chevron"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(
                state = rememberScrollState(),
                flingBehavior = rememberSmoothVerticalFlingBehavior()
            )
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1) Store Brand Header (Regent Studio style)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RegentBrandMonogramBadge(letter = storeName, sizeDp = 38.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = storeName.ifBlank { "BukuKredit" },
                    color = primaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = workspaceSubtitle,
                    color = secondaryText,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2) Frosted Search Pill (`Search workspace` + `⌘K` badge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = secondaryText,
                modifier = Modifier.size(18.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "Cari menu...",
                        color = secondaryText.copy(alpha = 0.80f),
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = primaryText, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(Color(0xFFEC4899)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("regent_sidebar_search_input")
                )
            }
            if (searchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onSearchQueryChange("") }
                        .testTag("regent_sidebar_search_clear"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Hapus pencarian",
                        tint = primaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(0.7.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(7.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "⌘K",
                        color = secondaryText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 3) UTAMA section
        if (mainItems.isNotEmpty()) {
            Text(
                text = "UTAMA",
                color = sectionLabelColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                mainItems.forEach { item ->
                    RegentExpandedNavRow(
                        label = item.label,
                        icon = item.icon,
                        selected = item.selected,
                        badgeCount = item.badgeCount,
                        isPinkAlertBadge = false,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        activePillBg = activePillBg,
                        activePillBorder = activePillBorder,
                        testTag = "regent_nav_${item.id.lowercase()}",
                        onClick = item.onClick
                    )
                }
            }
        }

        // 4) WORKSPACE section
        Text(
            text = "WORKSPACE",
            color = sectionLabelColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            modifier = Modifier.padding(top = 6.dp, start = 4.dp)
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (canOpenAlerts) {
                RegentExpandedNavRow(
                    label = "Notifikasi & Macet",
                    icon = Icons.Rounded.ChatBubbleOutline,
                    selected = false,
                    badgeCount = alertCount,
                    isPinkAlertBadge = alertCount > 0,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    activePillBg = activePillBg,
                    activePillBorder = activePillBorder,
                    testTag = "regent_nav_alerts",
                    onClick = onOpenAlerts
                )
            }

            // Expandable Accordion (`Alat & Pintasan` matching `Projects` with colored dots)
            if (toolShortcuts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onToggleToolsExpanded)
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .testTag("regent_nav_tools_accordion"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = secondaryText,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = "Alat & Pintasan",
                        color = primaryText.copy(alpha = 0.92f),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = if (toolsExpanded) "Tutup pintasan" else "Buka pintasan",
                        tint = secondaryText,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronRotation)
                    )
                }

                AnimatedVisibility(
                    visible = toolsExpanded,
                    enter = expandVertically(tween(220, easing = RegentMotionEasing)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180, easing = RegentMotionEasing)) + fadeOut(tween(140))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 22.dp, bottom = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        toolShortcuts.forEach { shortcut ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = shortcut.onClick)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("regent_shortcut_${shortcut.id.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(shortcut.dotColor)
                                )
                                Text(
                                    text = shortcut.label,
                                    color = secondaryText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            RegentExpandedNavRow(
                label = "Akun & Pengaturan",
                icon = Icons.Rounded.Tune,
                selected = activeTabId == "SETTINGS",
                badgeCount = 0,
                isPinkAlertBadge = false,
                primaryText = primaryText,
                secondaryText = secondaryText,
                activePillBg = activePillBg,
                activePillBorder = activePillBorder,
                testTag = "regent_nav_settings",
                onClick = onOpenSettings
            )

            if (canOpenSuperAdmin) {
                RegentExpandedNavRow(
                    label = "Mode Super Admin",
                    icon = Icons.Rounded.AdminPanelSettings,
                    selected = false,
                    badgeCount = 0,
                    isPinkAlertBadge = false,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    activePillBg = activePillBg,
                    activePillBorder = activePillBorder,
                    testTag = "regent_nav_super_admin",
                    onClick = onOpenSuperAdmin
                )
            }
        }

        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(vertical = 2.dp))

        // 5) Inline Mode Malam Row with glowing Violet-to-Magenta Switch (frames 00:11–00:12)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onToggleDarkMode(!isDarkMode) }
                .padding(start = 10.dp, end = 2.dp)
                .testTag("regent_night_mode_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.DarkMode,
                contentDescription = null,
                tint = if (isDarkMode) Color(0xFFF472B6) else secondaryText,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = "Mode Malam",
                color = primaryText,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            RegentNightModeSwitch(
                checked = isDarkMode,
                useDarkGlass = isDarkMode,
                onCheckedChange = onToggleDarkMode,
                modifier = Modifier.testTag("regent_night_mode_switch")
            )
        }

        if (canToggleBottomNavBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onToggleHideBottomNavBar(!hideBottomNavBar) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("regent_toggle_bottom_nav_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.VisibilityOff,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (hideBottomNavBar) "Tampilkan Dock Bawah" else "Sembunyikan Dock Bawah",
                    color = secondaryText,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(vertical = 2.dp))

        // 6) Profile Footer (matches `Ava Patel / Founder` in frames 00:04–00:12)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF141524).copy(alpha = 0.85f))
                    .border(1.dp, Color.White.copy(alpha = 0.42f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = RegentGlassSidebarLogic.extractInitial(actorName.ifBlank { storeName }, "A"),
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = actorName.ifBlank { storeName.ifBlank { "Pemilik Toko" } },
                    color = primaryText,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = roleLabel.ifBlank { "Super User" },
                    color = secondaryText,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun RegentExpandedNavRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    isPinkAlertBadge: Boolean,
    primaryText: Color,
    secondaryText: Color,
    activePillBg: Color,
    activePillBorder: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (selected) {
                    Modifier
                        .background(activePillBg)
                        .border(1.dp, activePillBorder, RoundedCornerShape(14.dp))
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) primaryText else secondaryText,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            color = if (selected) primaryText else primaryText.copy(alpha = 0.90f),
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .then(
                        if (isPinkAlertBadge) {
                            Modifier.background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFFEC4899), Color(0xFFF43F5E))
                                )
                            )
                        } else {
                            Modifier.background(Color.White.copy(alpha = 0.16f))
                        }
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * 100% Faithful In-Panel Drilldown View (`Messages` -> `Notifikasi & Macet`, frames 00:06–00:07).
 */
@Composable
private fun RegentAlertsDrilldownContent(
    alertItems: List<RegentSidebarAlertItem>,
    urgentCount: Int,
    primaryText: Color,
    secondaryText: Color,
    dividerColor: Color,
    onBack: () -> Unit,
    onClickAlert: (RegentSidebarAlertItem) -> Unit,
    onPrimaryCta: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(
                state = rememberScrollState(),
                flingBehavior = rememberSmoothVerticalFlingBehavior()
            )
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header with `<` circular back button + Title + Status subtitle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onBack)
                    .testTag("regent_alerts_back_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Kembali ke menu utama",
                        tint = primaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Notifikasi",
                    color = primaryText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = if (urgentCount > 0) "$urgentCount perlu perhatian" else "Semua aman terkendali",
                    color = secondaryText,
                    fontSize = 11.5.sp,
                    maxLines = 1
                )
            }
        }

        HorizontalDivider(color = dividerColor)

        if (alertItems.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 22.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircleOutline,
                    contentDescription = null,
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = "Tidak ada tagihan mendesak",
                    color = primaryText,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Semua cicilan dan jatuh tempo terpantau aman saat ini.",
                    color = secondaryText,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                alertItems.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onClickAlert(item) }
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                            .testTag("regent_alert_item_${item.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(item.avatarColorHex))
                                .border(1.dp, Color.White.copy(alpha = 0.42f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = RegentGlassSidebarLogic.extractInitial(item.title, "P"),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.title,
                                    color = primaryText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = item.timeTag,
                                    color = secondaryText.copy(alpha = 0.85f),
                                    fontSize = 10.5.sp,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = item.subtitle,
                                color = secondaryText,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.isUrgent) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEC4899))
                            )
                        }
                    }
                }
            }
        }

        // Signature Glowing Violet-to-Magenta Gradient CTA Button (matches `+ New message` in frames 00:06–00:07)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .shadow(
                    elevation = 12.dp,
                    shape = RoundedCornerShape(14.dp),
                    ambientColor = Color(0xFF7C3AED),
                    spotColor = Color(0xFFEC4899),
                    clip = false
                )
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.horizontalGradient(RegentGlassSidebarLogic.CTA_GRADIENT_COLORS))
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.42f),
                    shape = RoundedCornerShape(14.dp)
                )
                .clickable(onClick = onPrimaryCta)
                .testTag("regent_alerts_primary_cta"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "+ Kelola Tagihan Macet",
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Text(
            text = "Semua tagihan, satu ketukan",
            color = secondaryText.copy(alpha = 0.78f),
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
