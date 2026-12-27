package com.bukukredit.bukukredit.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.ui.theme.FLOATING_TOP_BAR_HORIZONTAL_MARGIN
import com.bukukredit.bukukredit.ui.theme.LocalCrystalBackdropState
import com.bukukredit.bukukredit.ui.theme.crystalGlassBackdrop
import com.bukukredit.bukukredit.ui.theme.rememberSmoothVerticalFlingBehavior
import com.bukukredit.bukukredit.ui.theme.topCurvedBoundaryClearanceFor

private val RegentTopNavEasing = CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f)

private enum class RegentTopNavPage {
    MAIN,
    ALERTS
}

private data class RegentNavItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val selected: Boolean = false,
    val badgeCount: Int = 0,
    val onClick: () -> Unit
)

private data class RegentSubShortcutItem(
    val id: String,
    val label: String,
    val dotColor: Color,
    val onClick: () -> Unit
)

/**
 * 100% Video-Faithful Regent Studio Frosted Crystal Glass Top Navigation Overlay.
 * Opens cleanly from the top navigation button (no persistent left sidebar rail), revealing
 * the signature Regent Studio translucent frosted glass card (Day Frost & Night Obsidian Frost)
 * with prism monogram badge, recessed search (`⌘K`), frosted active glass pill, numeric count badge,
 * glowing coral-pink unread alert badge + smooth in-panel drilldown with violet-to-magenta CTA,
 * colored-dot `Alat & Pintasan` accordion, glowing violet-magenta `Mode Malam` toggle switch,
 * and obsidian profile footer.
 */
@Composable
fun RegentGlassTopNavigationOverlay(
    visible: Boolean,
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
    onDismiss: () -> Unit,
    onSelectTab: (String) -> Unit,
    onOpenOverdueCustomers: () -> Unit,
    onOpenCalculator: () -> Unit,
    onOpenDailyRemittance: () -> Unit,
    onOpenRegionDivision: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    onPickGalleryBackground: () -> Unit,
    onSwitchToNovaStudio: () -> Unit,
    onSwitchToLiquidGlass: (() -> Unit)? = null,
    onOpenSuperAdmin: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleHideBottomNavBar: (Boolean) -> Unit
) {
    val isHutang = appMode == AppOperatingMode.HUTANG_PIUTANG
    val backdropState = LocalCrystalBackdropState.current
    val useDarkGlass = isDarkMode || backdropState.isDark
    val statusTopPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBotPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var currentPage by remember { mutableStateOf(RegentTopNavPage.MAIN) }
    var searchQuery by remember { mutableStateOf("") }
    var toolsAccordionExpanded by remember { mutableStateOf(true) }

    LaunchedEffect(visible) {
        if (!visible) {
            currentPage = RegentTopNavPage.MAIN
            searchQuery = ""
        }
    }

    BackHandler(enabled = visible) {
        if (currentPage == RegentTopNavPage.ALERTS) {
            currentPage = RegentTopNavPage.MAIN
        } else {
            onDismiss()
        }
    }

    // 100% Video-Matched Regent Glass Material (Day Frost vs Night Obsidian Frost)
    val glassTint = if (useDarkGlass) Color(0xFF0A0B14) else Color(0xFF423D4A)
    val glassAlpha = if (useDarkGlass) 0.56f else 0.24f
    val primaryText = Color.White
    val secondaryText = Color.White.copy(alpha = if (useDarkGlass) 0.72f else 0.80f)
    val sectionLabelColor = Color.White.copy(alpha = 0.56f)
    val dividerColor = Color.White.copy(alpha = 0.16f)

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
                    icon = Icons.Outlined.GridView,
                    selected = activeTabId == "DASHBOARD",
                    onClick = {
                        onSelectTab("DASHBOARD")
                        onDismiss()
                    }
                )
            )
            if (showCreditsTab) {
                add(
                    RegentNavItem(
                        id = "CREDITS",
                        label = if (isHutang) "Hutang Piutang" else "Kredit",
                        icon = if (isHutang) Icons.Outlined.AccountBalanceWallet else Icons.Outlined.CalendarToday,
                        selected = activeTabId == "CREDITS",
                        badgeCount = activeCreditsCount,
                        onClick = {
                            onSelectTab("CREDITS")
                            onDismiss()
                        }
                    )
                )
            }
            if (showCatalogTab) {
                add(
                    RegentNavItem(
                        id = "CATALOG",
                        label = if (isHutang) "Debitur & Paket" else "Data & Pelanggan",
                        icon = Icons.Outlined.Layers,
                        selected = activeTabId == "CATALOG",
                        onClick = {
                            onSelectTab("CATALOG")
                            onDismiss()
                        }
                    )
                )
            }
            if (showReportsTab) {
                add(
                    RegentNavItem(
                        id = "REPORTS",
                        label = "Laporan",
                        icon = Icons.Outlined.BarChart,
                        selected = activeTabId == "REPORTS",
                        onClick = {
                            onSelectTab("REPORTS")
                            onDismiss()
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
                        dotColor = Color(0xFF38BDF8),
                        onClick = {
                            onOpenCalculator()
                            onDismiss()
                        }
                    )
                )
            }
            if (canOpenDailyRemittance) {
                add(
                    RegentSubShortcutItem(
                        id = "REMITTANCE",
                        label = "Setoran Harian",
                        dotColor = Color(0xFF34D399),
                        onClick = {
                            onOpenDailyRemittance()
                            onDismiss()
                        }
                    )
                )
            }
            if (canOpenRegionDivision) {
                add(
                    RegentSubShortcutItem(
                        id = "REGIONS",
                        label = "Pembagian Wilayah",
                        dotColor = Color(0xFFFB923C),
                        onClick = {
                            onOpenRegionDivision()
                            onDismiss()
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
                            onDismiss()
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
                            onDismiss()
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
                            onDismiss()
                        }
                    )
                )
                if (onSwitchToLiquidGlass != null) {
                    add(
                        RegentSubShortcutItem(
                            id = "SWITCH_LIQUID",
                            label = "Nuansa Liquid Glass",
                            dotColor = Color(0xFF0A84FF),
                            onClick = {
                                onSwitchToLiquidGlass()
                                onDismiss()
                            }
                        )
                    )
                }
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

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180, easing = RegentTopNavEasing)),
        exit = fadeOut(tween(150, easing = RegentTopNavEasing))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (useDarkGlass) 0.30f else 0.14f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .testTag("regent_top_nav_scrim")
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(tween(240, easing = RegentTopNavEasing)) { -it / 7 } +
                    scaleIn(initialScale = 0.95f, animationSpec = tween(220, easing = RegentTopNavEasing)),
                exit = slideOutVertically(tween(170, easing = RegentTopNavEasing)) { -it / 8 } +
                    scaleOut(targetScale = 0.96f, animationSpec = tween(160, easing = RegentTopNavEasing)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        start = FLOATING_TOP_BAR_HORIZONTAL_MARGIN,
                        end = FLOATING_TOP_BAR_HORIZONTAL_MARGIN,
                        top = topCurvedBoundaryClearanceFor(statusTopPad),
                        bottom = navBotPad + 14.dp
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 342.dp)
                ) {
                    // Main Regent Studio Frosted Crystal Glass Container
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(
                                elevation = 24.dp,
                                shape = RoundedCornerShape(30.dp),
                                ambientColor = Color.Black.copy(alpha = if (useDarkGlass) 0.62f else 0.32f),
                                spotColor = Color(0xFF7C3AED).copy(alpha = if (useDarkGlass) 0.30f else 0.18f),
                                clip = false
                            )
                            .crystalGlassBackdrop(
                                cornerRadiusDp = 30.dp,
                                tintColor = glassTint,
                                tintAlpha = glassAlpha,
                                drawCrystalRim = true
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                            .testTag("regent_top_nav_container")
                    ) {
                        AnimatedContent(
                            targetState = currentPage,
                            transitionSpec = {
                                when {
                                    targetState == RegentTopNavPage.ALERTS -> {
                                        (slideInHorizontally(tween(250, easing = RegentTopNavEasing)) { it / 3 } +
                                            fadeIn(tween(210))) togetherWith
                                            (slideOutHorizontally(tween(200, easing = RegentTopNavEasing)) { -it / 4 } +
                                                fadeOut(tween(150)))
                                    }
                                    else -> {
                                        (slideInHorizontally(tween(250, easing = RegentTopNavEasing)) { -it / 3 } +
                                            fadeIn(tween(210))) togetherWith
                                            (slideOutHorizontally(tween(200, easing = RegentTopNavEasing)) { it / 4 } +
                                                fadeOut(tween(150)))
                                    }
                                }.using(SizeTransform(clip = false))
                            },
                            label = "regent_top_nav_page_morph"
                        ) { page ->
                            when (page) {
                                RegentTopNavPage.MAIN -> {
                                    RegentTopNavMainContent(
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
                                        onOpenAlerts = { currentPage = RegentTopNavPage.ALERTS },
                                        activeTabId = activeTabId,
                                        canOpenSuperAdmin = canOpenSuperAdmin,
                                        canToggleBottomNavBar = canToggleBottomNavBar,
                                        hideBottomNavBar = hideBottomNavBar,
                                        useDarkGlass = useDarkGlass,
                                        primaryText = primaryText,
                                        secondaryText = secondaryText,
                                        sectionLabelColor = sectionLabelColor,
                                        dividerColor = dividerColor,
                                        onOpenSettings = {
                                            onSelectTab("SETTINGS")
                                            onDismiss()
                                        },
                                        onOpenSuperAdmin = {
                                            onOpenSuperAdmin()
                                            onDismiss()
                                        },
                                        onToggleDarkMode = onToggleDarkMode,
                                        onToggleHideBottomNavBar = onToggleHideBottomNavBar
                                    )
                                }

                                RegentTopNavPage.ALERTS -> {
                                    RegentTopNavAlertsContent(
                                        alertItems = alertItems,
                                        urgentCount = effectiveAlertBadgeCount,
                                        primaryText = primaryText,
                                        secondaryText = secondaryText,
                                        dividerColor = dividerColor,
                                        onBack = { currentPage = RegentTopNavPage.MAIN },
                                        onClickAlert = { alert ->
                                            if (alert.opensOverdueRegistry && canOpenOverdueCustomers) {
                                                onOpenOverdueCustomers()
                                            } else {
                                                onSelectTab("CREDITS")
                                            }
                                            onDismiss()
                                        },
                                        onPrimaryCta = {
                                            if (canOpenOverdueCustomers) {
                                                onOpenOverdueCustomers()
                                            } else {
                                                onSelectTab("CREDITS")
                                            }
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Iconic Circular White Rim Close Button (`<`) perched on the upper-right glass rim
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 12.dp, y = 16.dp)
                            .minimumInteractiveComponentSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismiss
                            )
                            .testTag("regent_top_nav_close_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .shadow(8.dp, CircleShape, clip = false)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.94f))
                                .border(1.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Tutup navigasi atas Regent Glass",
                                tint = Color(0xFF1A1829),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RegentTopNavMainContent(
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
    useDarkGlass: Boolean,
    primaryText: Color,
    secondaryText: Color,
    sectionLabelColor: Color,
    dividerColor: Color,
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
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1) Store Brand Header (`Regent Studio / Client workspace`)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RegentBrandMonogramBadge(letter = storeName, sizeDp = 40.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = storeName.ifBlank { "BukuKredit" },
                    color = primaryText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = workspaceSubtitle,
                    color = secondaryText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2) Recessed Dark-Frosted Search Pill (`Cari menu...` + `⌘K` keycap)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = if (useDarkGlass) 0.28f else 0.16f))
                .border(0.9.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
                .padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = secondaryText,
                modifier = Modifier.size(18.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "Cari menu...",
                        color = secondaryText.copy(alpha = 0.78f),
                        fontSize = 13.5.sp,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = primaryText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(Color(0xFFEC4899)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("regent_top_nav_search_input")
                )
            }
            if (searchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onSearchQueryChange("") }
                        .testTag("regent_top_nav_search_clear"),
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
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(7.dp))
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

        // 3) UTAMA (`MAIN`) Section
        if (mainItems.isNotEmpty()) {
            Text(
                text = "UTAMA",
                color = sectionLabelColor,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp,
                modifier = Modifier.padding(top = 6.dp, start = 4.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                mainItems.forEach { item ->
                    RegentTopNavRow(
                        label = item.label,
                        icon = item.icon,
                        selected = item.selected,
                        badgeCount = item.badgeCount,
                        isPinkAlertBadge = false,
                        useDarkGlass = useDarkGlass,
                        primaryText = primaryText,
                        secondaryText = secondaryText,
                        testTag = "regent_nav_${item.id.lowercase()}",
                        onClick = item.onClick
                    )
                }
            }
        }

        // 4) WORKSPACE Section
        Text(
            text = "WORKSPACE",
            color = sectionLabelColor,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp,
            modifier = Modifier.padding(top = 6.dp, start = 4.dp)
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (canOpenAlerts) {
                RegentTopNavRow(
                    label = "Notifikasi & Macet",
                    icon = Icons.Outlined.ChatBubbleOutline,
                    selected = false,
                    badgeCount = alertCount,
                    isPinkAlertBadge = alertCount > 0,
                    useDarkGlass = useDarkGlass,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    testTag = "regent_nav_alerts",
                    onClick = onOpenAlerts
                )
            }

            // Expandable Accordion (`Alat & Pintasan` matching `Projects` with colored status dots)
            if (toolShortcuts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onToggleToolsExpanded)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("regent_nav_tools_accordion"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = secondaryText,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = "Alat & Pintasan",
                        color = primaryText.copy(alpha = 0.94f),
                        fontSize = 14.sp,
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
                    enter = expandVertically(tween(220, easing = RegentTopNavEasing)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180, easing = RegentTopNavEasing)) + fadeOut(tween(140))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 26.dp, bottom = 2.dp),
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
                                horizontalArrangement = Arrangement.spacedBy(11.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .shadow(
                                            elevation = 4.dp,
                                            shape = CircleShape,
                                            ambientColor = shortcut.dotColor,
                                            spotColor = shortcut.dotColor,
                                            clip = false
                                        )
                                        .clip(CircleShape)
                                        .background(shortcut.dotColor)
                                )
                                Text(
                                    text = shortcut.label,
                                    color = secondaryText,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            RegentTopNavRow(
                label = "Akun & Pengaturan",
                icon = Icons.Outlined.Tune,
                selected = activeTabId == "SETTINGS",
                badgeCount = 0,
                isPinkAlertBadge = false,
                useDarkGlass = useDarkGlass,
                primaryText = primaryText,
                secondaryText = secondaryText,
                testTag = "regent_nav_settings",
                onClick = onOpenSettings
            )

            if (canOpenSuperAdmin) {
                RegentTopNavRow(
                    label = "Mode Super Admin",
                    icon = Icons.Outlined.AdminPanelSettings,
                    selected = false,
                    badgeCount = 0,
                    isPinkAlertBadge = false,
                    useDarkGlass = useDarkGlass,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    testTag = "regent_nav_super_admin",
                    onClick = onOpenSuperAdmin
                )
            }
        }

        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(vertical = 2.dp))

        // 5) Inline `Mode Malam` (`Night mode`) Row with Signature Glowing Violet-to-Magenta Switch
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onToggleDarkMode(!useDarkGlass) }
                .padding(start = 12.dp, end = 2.dp)
                .testTag("regent_night_mode_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.DarkMode,
                contentDescription = null,
                tint = if (useDarkGlass) Color(0xFFF472B6) else secondaryText,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = "Mode Malam",
                color = primaryText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            RegentNightModeSwitch(
                checked = useDarkGlass,
                useDarkGlass = useDarkGlass,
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
                    .padding(start = 12.dp, end = 2.dp)
                    .testTag("regent_toggle_bottom_nav_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.VisibilityOff,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(19.dp)
                )
                Text(
                    text = "Sembunyikan Navigasi Bawah",
                    color = primaryText.copy(alpha = 0.90f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                RegentNightModeSwitch(
                    checked = hideBottomNavBar,
                    useDarkGlass = useDarkGlass,
                    onCheckedChange = onToggleHideBottomNavBar,
                    modifier = Modifier.testTag("regent_hide_bottom_nav_switch")
                )
            }
        }

        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(vertical = 2.dp))

        // 6) Profile Footer (`Ava Patel / Founder` style)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0E101C).copy(alpha = 0.88f))
                    .border(1.dp, Color.White.copy(alpha = 0.38f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = RegentGlassSidebarLogic.extractInitial(actorName.ifBlank { storeName }, "A"),
                    color = Color.White,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = actorName.ifBlank { storeName.ifBlank { "Pemilik Toko" } },
                    color = primaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = roleLabel.ifBlank { "Super User" },
                    color = secondaryText,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun RegentTopNavRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    isPinkAlertBadge: Boolean,
    useDarkGlass: Boolean,
    primaryText: Color,
    secondaryText: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val activePillBgBrush = remember(useDarkGlass) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (useDarkGlass) 0.19f else 0.28f),
                Color.White.copy(alpha = if (useDarkGlass) 0.10f else 0.15f)
            )
        )
    }
    val activePillRimBrush = remember(useDarkGlass) {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = if (useDarkGlass) 0.48f else 0.68f),
                Color.White.copy(alpha = if (useDarkGlass) 0.18f else 0.26f),
                Color.White.copy(alpha = if (useDarkGlass) 0.34f else 0.48f)
            )
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (selected) {
                    Modifier
                        .background(activePillBgBrush)
                        .border(1.dp, activePillRimBrush, RoundedCornerShape(14.dp))
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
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
            color = if (selected) primaryText else primaryText.copy(alpha = 0.92f),
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 24.dp, minHeight = 22.dp)
                    .then(
                        if (isPinkAlertBadge) {
                            Modifier
                                .shadow(
                                    elevation = 8.dp,
                                    shape = CircleShape,
                                    ambientColor = Color(0xFFFF3B8B),
                                    spotColor = Color(0xFFFF3B8B),
                                    clip = false
                                )
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFFFF3B8B), Color(0xFFFF5C77))
                                    )
                                )
                        } else {
                            Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.18f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                        }
                    )
                    .padding(horizontal = 7.dp, vertical = 2.dp),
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
 * 100% Video-Faithful In-Panel Drilldown View (`Messages` -> `Notifikasi & Macet`, frames 00:06–00:07).
 */
@Composable
private fun RegentTopNavAlertsContent(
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
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header with frosted circular `<` back button + Title + Status subtitle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 20.dp),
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
                        .size(34.dp)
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
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = if (urgentCount > 0) "$urgentCount belum ditangani" else "Semua aman terkendali",
                    color = secondaryText,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }

        HorizontalDivider(color = dividerColor)

        if (alertItems.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = "Tidak ada tagihan mendesak",
                    color = primaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Semua cicilan dan jatuh tempo terpantau aman saat ini.",
                    color = secondaryText,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                alertItems.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onClickAlert(item) }
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                            .testTag("regent_alert_item_${item.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(item.avatarColorHex))
                                .border(1.dp, Color.White.copy(alpha = 0.36f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = RegentGlassSidebarLogic.extractInitial(item.title, "P"),
                                color = Color.White,
                                fontSize = 14.sp,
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
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = item.timeTag,
                                    color = secondaryText.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = item.subtitle,
                                color = secondaryText,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.isUrgent) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .shadow(4.dp, CircleShape, ambientColor = Color(0xFFFF3B8B), spotColor = Color(0xFFFF3B8B), clip = false)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFF3B8B))
                            )
                        }
                    }
                }
            }
        }

        // Signature Glowing Violet-to-Magenta Gradient CTA Button (`+ New message` style)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(16.dp),
                    ambientColor = Color(0xFF7C3AED),
                    spotColor = Color(0xFFEC4899),
                    clip = false
                )
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF6D5DF6), Color(0xFFA855F7), Color(0xFFEC4899))
                    )
                )
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.42f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onPrimaryCta)
                .testTag("regent_alerts_primary_cta"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "+ Kelola Tagihan Macet",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Text(
            text = "Semua tagihan, satu ketukan",
            color = secondaryText.copy(alpha = 0.72f),
            fontSize = 11.5.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
