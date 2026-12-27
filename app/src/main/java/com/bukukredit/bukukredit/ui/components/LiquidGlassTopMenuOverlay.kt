package com.bukukredit.bukukredit.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bukukredit.bukukredit.data.model.AppOperatingMode
import com.bukukredit.bukukredit.data.preferences.AppNuanceStyle
import com.bukukredit.bukukredit.ui.theme.FLOATING_TOP_BAR_HORIZONTAL_MARGIN
import com.bukukredit.bukukredit.ui.theme.LocalCrystalBackdropState
import com.bukukredit.bukukredit.ui.theme.crystalGlassBackdrop
import com.bukukredit.bukukredit.ui.theme.rememberSmoothVerticalFlingBehavior
import com.bukukredit.bukukredit.ui.theme.topCurvedBoundaryClearanceFor

private val LiquidMenuEasing = CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f)

private data class LiquidQuickAction(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0,
    val isAlert: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Matching Apple Liquid Glass floating dropdown menu opened from the circular Liquid Glass
 * utility orb beside the primary top navigation capsule.
 */
@Composable
fun LiquidGlassTopMenuOverlay(
    visible: Boolean,
    storeName: String,
    roleLabel: String,
    appMode: AppOperatingMode,
    overdueCustomersCount: Int,
    isDarkMode: Boolean,
    hideBottomNavBar: Boolean,
    canOpenRegionDivision: Boolean,
    canOpenSuperAdmin: Boolean,
    canOpenSoundSettings: Boolean,
    canToggleBottomNavBar: Boolean,
    canOpenOverdueCustomers: Boolean,
    canOpenCalculator: Boolean,
    canOpenDailyRemittance: Boolean,
    canCustomizeAppearance: Boolean,
    onDismiss: () -> Unit,
    onOpenOverdueCustomers: () -> Unit,
    onOpenCalculator: () -> Unit,
    onOpenDailyRemittance: () -> Unit,
    onOpenRegionDivision: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    onPickGalleryBackground: () -> Unit,
    onSelectNuance: (AppNuanceStyle) -> Unit,
    onOpenSuperAdmin: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleHideBottomNavBar: (Boolean) -> Unit
) {
    val backdropState = LocalCrystalBackdropState.current
    val useDarkGlass = isDarkMode || backdropState.isDark
    val statusTopPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBotPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var searchQuery by remember(visible) { mutableStateOf("") }

    BackHandler(enabled = visible) {
        onDismiss()
    }

    val glassTint = if (useDarkGlass) Color(0xFF0A1424) else Color(0xFFF3F9FF)
    val glassAlpha = if (useDarkGlass) 0.52f else 0.56f
    val primaryText = if (useDarkGlass) Color(0xFFF8FBFF) else Color(0xFF0E1726)
    val secondaryText = if (useDarkGlass) Color(0xFFBCD2E8) else Color(0xFF42546A)
    val dividerColor = if (useDarkGlass) Color.White.copy(alpha = 0.14f) else Color(0xFF0E1726).copy(alpha = 0.10f)
    val accentBlue = if (useDarkGlass) Color(0xFF38BDF8) else Color(0xFF0A84FF)

    val actions = remember(
        overdueCustomersCount,
        canOpenOverdueCustomers,
        canOpenCalculator,
        canOpenDailyRemittance,
        canOpenRegionDivision,
        canOpenSoundSettings,
        canCustomizeAppearance,
        canOpenSuperAdmin
    ) {
        buildList {
            if (canOpenOverdueCustomers) {
                add(
                    LiquidQuickAction(
                        id = "OVERDUE",
                        label = "Pelanggan Macet",
                        icon = Icons.Outlined.WarningAmber,
                        badgeCount = overdueCustomersCount,
                        isAlert = overdueCustomersCount > 0,
                        onClick = {
                            onOpenOverdueCustomers()
                            onDismiss()
                        }
                    )
                )
            }
            if (canOpenCalculator) {
                add(
                    LiquidQuickAction(
                        id = "CALCULATOR",
                        label = "Kalkulator Cicilan",
                        icon = Icons.Outlined.Calculate,
                        onClick = {
                            onOpenCalculator()
                            onDismiss()
                        }
                    )
                )
            }
            if (canOpenDailyRemittance) {
                add(
                    LiquidQuickAction(
                        id = "REMITTANCE",
                        label = "Setoran Harian",
                        icon = Icons.Outlined.Payments,
                        onClick = {
                            onOpenDailyRemittance()
                            onDismiss()
                        }
                    )
                )
            }
            if (canOpenRegionDivision) {
                add(
                    LiquidQuickAction(
                        id = "REGIONS",
                        label = "Pembagian Wilayah",
                        icon = Icons.Outlined.Map,
                        onClick = {
                            onOpenRegionDivision()
                            onDismiss()
                        }
                    )
                )
            }
            if (canOpenSoundSettings) {
                add(
                    LiquidQuickAction(
                        id = "SOUND",
                        label = "Pengaturan Suara",
                        icon = Icons.AutoMirrored.Outlined.VolumeUp,
                        onClick = {
                            onOpenSoundSettings()
                            onDismiss()
                        }
                    )
                )
            }
            if (canCustomizeAppearance) {
                add(
                    LiquidQuickAction(
                        id = "WALLPAPER",
                        label = "Ganti Latar Galeri",
                        icon = Icons.Outlined.Image,
                        onClick = {
                            onPickGalleryBackground()
                            onDismiss()
                        }
                    )
                )
            }
            if (canOpenSuperAdmin) {
                add(
                    LiquidQuickAction(
                        id = "SUPER_ADMIN",
                        label = "Mode Super Admin",
                        icon = Icons.Outlined.AdminPanelSettings,
                        onClick = {
                            onOpenSuperAdmin()
                            onDismiss()
                        }
                    )
                )
            }
        }
    }

    val query = searchQuery.trim()
    val filteredActions = remember(actions, query) {
        if (query.isEmpty()) actions else actions.filter { it.label.contains(query, ignoreCase = true) }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(170, easing = LiquidMenuEasing)),
        exit = fadeOut(tween(140, easing = LiquidMenuEasing))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (useDarkGlass) 0.34f else 0.16f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .testTag("liquid_menu_overlay_scrim")
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(tween(230, easing = LiquidMenuEasing)) { -it / 7 } +
                    scaleIn(initialScale = 0.95f, animationSpec = tween(210, easing = LiquidMenuEasing)),
                exit = slideOutVertically(tween(160, easing = LiquidMenuEasing)) { -it / 8 } +
                    scaleOut(targetScale = 0.96f, animationSpec = tween(150, easing = LiquidMenuEasing)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        start = FLOATING_TOP_BAR_HORIZONTAL_MARGIN,
                        end = FLOATING_TOP_BAR_HORIZONTAL_MARGIN,
                        top = topCurvedBoundaryClearanceFor(statusTopPad) + 66.dp,
                        bottom = navBotPad + 14.dp
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .shadow(
                            elevation = if (useDarkGlass) 20.dp else 14.dp,
                            shape = RoundedCornerShape(30.dp),
                            ambientColor = Color.Black.copy(alpha = if (useDarkGlass) 0.54f else 0.18f),
                            spotColor = accentBlue.copy(alpha = if (useDarkGlass) 0.24f else 0.16f),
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
                        .verticalScroll(
                            state = rememberScrollState(),
                            flingBehavior = rememberSmoothVerticalFlingBehavior()
                        )
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                        .testTag("liquid_menu_card"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Header row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF0A84FF), Color(0xFF38BDF8))
                                    )
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WaterDrop,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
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
                                text = "$roleLabel • ${appMode.shortLabel}",
                                color = secondaryText,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable(onClick = onDismiss)
                                .testTag("liquid_menu_close_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (useDarkGlass) Color.White.copy(alpha = 0.14f)
                                        else Color.White.copy(alpha = 0.78f)
                                    )
                                    .border(
                                        1.dp,
                                        Color.White.copy(alpha = if (useDarkGlass) 0.28f else 0.90f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Tutup menu Liquid Glass",
                                    tint = primaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Search Pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .background(
                                if (useDarkGlass) Color.White.copy(alpha = 0.10f)
                                else Color.White.copy(alpha = 0.62f)
                            )
                            .border(
                                1.dp,
                                Color.White.copy(alpha = if (useDarkGlass) 0.22f else 0.88f),
                                CircleShape
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                    text = "Cari alat & menu...",
                                    color = secondaryText.copy(alpha = 0.78f),
                                    fontSize = 13.5.sp,
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(color = primaryText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                                cursorBrush = SolidColor(accentBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("liquid_menu_search_input")
                            )
                        }
                    }

                    // Quick Nuance Switch Pills (Nova / Regent / Liquid)
                    if (canCustomizeAppearance) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                AppNuanceStyle.NOVA_STUDIO to "Nova",
                                AppNuanceStyle.REGENT_GLASS_SIDEBAR to "Regent",
                                AppNuanceStyle.LIQUID_GLASS to "Liquid"
                            ).forEach { (style, shortName) ->
                                val isActive = style == AppNuanceStyle.LIQUID_GLASS
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isActive) {
                                                accentBlue.copy(alpha = if (useDarkGlass) 0.28f else 0.16f)
                                            } else if (useDarkGlass) {
                                                Color.White.copy(alpha = 0.08f)
                                            } else {
                                                Color.White.copy(alpha = 0.56f)
                                            }
                                        )
                                        .border(
                                            width = if (isActive) 1.2.dp else 0.9.dp,
                                            color = if (isActive) accentBlue else Color.White.copy(alpha = if (useDarkGlass) 0.22f else 0.85f),
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            if (!isActive) {
                                                onSelectNuance(style)
                                                onDismiss()
                                            }
                                        }
                                        .testTag("liquid_menu_nuance_${style.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = shortName,
                                        color = if (isActive) accentBlue else primaryText,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = dividerColor)

                    // Workspace Action Items
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        filteredActions.forEach { action ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(onClick = action.onClick)
                                    .padding(horizontal = 10.dp, vertical = 10.dp)
                                    .testTag("liquid_menu_item_${action.id.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = null,
                                    tint = if (action.isAlert) Color(0xFFFF3B5C) else accentBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = action.label,
                                    color = primaryText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (action.badgeCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color(0xFFFF3B5C))
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (action.badgeCount > 99) "99+" else action.badgeCount.toString(),
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = dividerColor)

                    // Night Mode & Hide Bottom Nav toggles
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggleDarkMode(!useDarkGlass) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DarkMode,
                            contentDescription = null,
                            tint = accentBlue,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Mode Malam",
                            color = primaryText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = useDarkGlass,
                            onCheckedChange = onToggleDarkMode,
                            modifier = Modifier.testTag("liquid_menu_dark_switch")
                        )
                    }

                    if (canToggleBottomNavBar) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onToggleHideBottomNavBar(!hideBottomNavBar) }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VisibilityOff,
                                contentDescription = null,
                                tint = secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Sembunyikan Navigasi Bawah",
                                color = primaryText,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = hideBottomNavBar,
                                onCheckedChange = onToggleHideBottomNavBar,
                                modifier = Modifier.testTag("liquid_menu_hide_bottom_switch")
                            )
                        }
                    }
                }
            }
        }
    }
}
