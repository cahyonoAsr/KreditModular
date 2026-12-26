package com.bukukredit.bukukredit.data.preferences

/**
 * 8 distinct full-screen animated cover themes:
 * - 7 completely unique animation engines (Aurora Silk, Cyber Matrix, Cosmic Orbit, Liquid Ripple,
 *   Prism Geometry, Windows Bubbles, Skateboard Rider)
 * - 1 pure `#000000` AMOLED Digital Clock theme with subtle anti-burn-in pixel shifting.
 */
enum class ScreenCoverTheme(
    val labelId: String,
    val subtitleId: String,
    val accentHex: Long,
    val secondaryHex: Long,
    val isPureBlackClock: Boolean = false
) {
    AURORA_SILK(
        labelId = "Aurora Gelombang Sutra",
        subtitleId = "Pita cahaya utara berlapis meliuk lembut di langit malam",
        accentHex = 0xFF10B981,
        secondaryHex = 0xFF38BDF8
    ),
    CYBER_MATRIX(
        labelId = "Hujan Matrix Digital",
        subtitleId = "Aliran kolom karakter digital neon jatuh bergelombang",
        accentHex = 0xFF00E676,
        secondaryHex = 0xFF00BFA5
    ),
    COSMIC_ORBIT(
        labelId = "Galaksi Orbit Kosmik",
        subtitleId = "Pusaran bintang spiral, cincin planet & meteor melintas",
        accentHex = 0xFF8B5CF6,
        secondaryHex = 0xFFEC4899
    ),
    LIQUID_RIPPLE(
        labelId = "Riak Air & Kunang-Kunang",
        subtitleId = "Cincin air konsentris interaktif & cahaya kunang-kunang",
        accentHex = 0xFF06B6D4,
        secondaryHex = 0xFFFBBF24
    ),
    PRISM_GEOMETRY(
        labelId = "Geometri Kristal Prisma",
        subtitleId = "Poligon kristal berotasi dengan pancaran sinar spektral",
        accentHex = 0xFFF43F5E,
        secondaryHex = 0xFF6366F1
    ),
    WINDOWS_BUBBLES(
        labelId = "Balon Windows",
        subtitleId = "Gelembung kaca mengilap warna pelangi melayang & memantul ala Windows",
        accentHex = 0xFF38BDF8,
        secondaryHex = 0xFFF472B6
    ),
    SKATEBOARD_RIDER(
        labelId = "Pemain Skateboard",
        subtitleId = "Skater neon meluncur cepat, ollie & kickflip di lintasan malam kota",
        accentHex = 0xFFF97316,
        secondaryHex = 0xFF22D3EE
    ),
    DIGITAL_CLOCK_BLACK(
        labelId = "Jam Digital Hitam",
        subtitleId = "Latar hitam pekat AMOLED dengan jam digital tajam & anti burn-in",
        accentHex = 0xFFFFFFFF,
        secondaryHex = 0xFF38BDF8,
        isPureBlackClock = true
    );

    companion object {
        fun fromRaw(raw: String?): ScreenCoverTheme {
            val clean = raw?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(clean, ignoreCase = true) } ?: AURORA_SILK
        }
    }
}

/**
 * Play-compliant procedural Canvas animation engines configurable purely via JSON without APK updates.
 */
enum class CoverAnimationRenderer(val labelId: String) {
    WINDOWS_BUBBLES("Balon Kaca Windows"),
    SKATEBOARD_RIDER("Pemain Skateboard"),
    AURORA_SILK("Aurora Gelombang"),
    CYBER_MATRIX("Hujan Matrix"),
    COSMIC_ORBIT("Galaksi Orbit"),
    LIQUID_RIPPLE("Riak Air & Kunang-Kunang"),
    PRISM_GEOMETRY("Kristal Prisma"),
    FIREWORKS("Kembang Api Malam"),
    SNOWFALL("Hujan Salju"),
    STARFIELD_WARP("Bintang Warp 3D"),
    BOUNCING_ORBS("Bola Neon Memantul"),
    FLOATING_SYMBOLS("Simbol / Emoji / Teks Melayang"),
    SOLID_CLOCK("Jam Digital Polos / AMOLED");

    companion object {
        fun fromRaw(raw: String?): CoverAnimationRenderer {
            val clean = raw?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(clean, ignoreCase = true) } ?: WINDOWS_BUBBLES
        }
    }
}

data class CustomCoverThemeSpec(
    val id: String,
    val label: String,
    val subtitle: String = "Tema animasi kustom dari paket JSON",
    val renderer: CoverAnimationRenderer = CoverAnimationRenderer.WINDOWS_BUBBLES,
    val backgroundStartHex: Long = 0xFF020617,
    val backgroundEndHex: Long = 0xFF0F172A,
    val primaryHex: Long = 0xFF38BDF8,
    val secondaryHex: Long = 0xFFF472B6,
    val accentHex: Long = 0xFFFBBF24,
    val density: Float = 1.0f,
    val speedMultiplier: Float = 1.0f,
    val symbols: List<String> = emptyList(),
    val marqueeText: String = "",
    val badge: String = "JSON",
    val isPureBlackClock: Boolean = false
) {
    fun sanitized(): CustomCoverThemeSpec = copy(
        id = id.trim().lowercase().replace(Regex("[^a-z0-9_\\-]"), "_").take(48).ifBlank { "custom_theme" },
        label = label.trim().take(60).ifBlank { "Tema Kustom JSON" },
        subtitle = subtitle.trim().take(140).ifBlank { "Tema animasi kustom dari paket JSON" },
        density = density.coerceIn(0.4f, 2.0f),
        speedMultiplier = speedMultiplier.coerceIn(0.4f, 2.5f),
        symbols = symbols.map { it.trim().take(12) }.filter { it.isNotEmpty() }.take(12),
        marqueeText = marqueeText.trim().take(80),
        badge = badge.trim().take(16).ifBlank { "JSON" }
    )

    companion object {
        fun parseHexColor(raw: String?, fallback: Long): Long {
            val clean = raw?.trim().orEmpty()
                .removePrefix("#")
                .removePrefix("0x")
                .removePrefix("0X")
            if (clean.isEmpty()) return fallback
            val parsed = clean.toLongOrNull(16) ?: return fallback
            return when (clean.length) {
                6 -> 0xFF000000L or parsed
                8 -> parsed
                else -> fallback
            }
        }

        fun formatHexColor(argb: Long): String {
            val rgb = argb and 0xFFFFFFL
            return String.format("#%06X", rgb)
        }
    }
}

data class ResolvedCoverThemeOption(
    val id: String,
    val label: String,
    val subtitle: String,
    val builtInTheme: ScreenCoverTheme? = null,
    val customSpec: CustomCoverThemeSpec? = null,
    val badge: String = "",
    val isPureBlackClock: Boolean = false,
    val isFromJson: Boolean = false
) {
    val isCustomJson: Boolean
        get() = isFromJson || customSpec != null

    fun matchesSelection(prefs: ScreenCoverPreferences): Boolean {
        val activeCustomId = prefs.customThemeId.trim()
        return if (activeCustomId.isNotEmpty()) {
            id.equals(activeCustomId, ignoreCase = true)
        } else {
            builtInTheme != null && customSpec == null && prefs.theme == builtInTheme
        }
    }

    companion object {
        fun fromBuiltIn(theme: ScreenCoverTheme): ResolvedCoverThemeOption = ResolvedCoverThemeOption(
            id = theme.name,
            label = theme.labelId,
            subtitle = theme.subtitleId,
            builtInTheme = theme,
            customSpec = null,
            badge = if (theme.isPureBlackClock) "AMOLED" else "",
            isPureBlackClock = theme.isPureBlackClock,
            isFromJson = false
        )

        fun fromCustom(spec: CustomCoverThemeSpec): ResolvedCoverThemeOption {
            val clean = spec.sanitized()
            return ResolvedCoverThemeOption(
                id = clean.id,
                label = clean.label,
                subtitle = clean.subtitle,
                builtInTheme = null,
                customSpec = clean,
                badge = clean.badge,
                isPureBlackClock = clean.isPureBlackClock || clean.renderer == CoverAnimationRenderer.SOLID_CLOCK,
                isFromJson = true
            )
        }
    }
}

enum class ScreenCoverUnlockMode(val labelId: String, val hintId: String) {
    DOUBLE_TAP("Ketuk 2x", "Ketuk layar 2 kali untuk membuka"),
    SWIPE_UP("Geser ke Atas", "Geser layar ke atas untuk membuka"),
    SINGLE_TAP("Ketuk 1x", "Ketuk layar sekali untuk membuka");

    companion object {
        fun fromRaw(raw: String?): ScreenCoverUnlockMode {
            val clean = raw?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(clean, ignoreCase = true) } ?: DOUBLE_TAP
        }
    }
}

enum class ScreenCoverSpeed(val labelId: String, val multiplier: Float) {
    ECO_CALM("Tenang (Hemat)", 0.60f),
    NORMAL("Normal", 1.00f),
    DYNAMIC("Dinamis", 1.45f);

    companion object {
        fun fromRaw(raw: String?): ScreenCoverSpeed {
            val clean = raw?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(clean, ignoreCase = true) } ?: NORMAL
        }
    }
}

data class ScreenCoverPreferences(
    val enabled: Boolean = false,
    val theme: ScreenCoverTheme = ScreenCoverTheme.AURORA_SILK,
    /** Non-empty when a JSON-defined [CustomCoverThemeSpec] is selected; empty uses built-in [theme]. */
    val customThemeId: String = "",
    /** Idle seconds before auto-activating screen cover; `0` means manual trigger only. */
    val idleTimeoutSeconds: Int = 60,
    val unlockMode: ScreenCoverUnlockMode = ScreenCoverUnlockMode.DOUBLE_TAP,
    val animationSpeed: ScreenCoverSpeed = ScreenCoverSpeed.NORMAL,
    /** Extra black dimming veil `0.0f` (100% terang) .. `0.75f` (25% redup malam). */
    val brightnessDimLevel: Float = 0.0f,
    val showClockOverlay: Boolean = true,
    val use24HourFormat: Boolean = true,
    val showSeconds: Boolean = true,
    val showDateInfo: Boolean = true,
    val showBatteryInfo: Boolean = true,
    val showStoreName: Boolean = true,
    val requirePinToUnlock: Boolean = false,
    val keepScreenAwakeWhileCovered: Boolean = false,
    val hideSystemBars: Boolean = true,
    val hiddenThemeIds: Set<String> = emptySet()
) {
    fun sanitized(): ScreenCoverPreferences = copy(
        customThemeId = customThemeId.trim().take(64),
        idleTimeoutSeconds = idleTimeoutSeconds.coerceIn(0, 3600),
        brightnessDimLevel = brightnessDimLevel.coerceIn(0f, 0.75f),
        hiddenThemeIds = hiddenThemeIds
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
    )

    fun isThemeHidden(optionId: String): Boolean {
        val norm = optionId.trim().lowercase()
        if (norm.isEmpty()) return false
        return hiddenThemeIds.any { it.trim().lowercase() == norm }
    }

    fun filterVisibleCoverThemes(options: List<ResolvedCoverThemeOption>): List<ResolvedCoverThemeOption> {
        if (hiddenThemeIds.isEmpty()) return options
        val hidden = hiddenThemeIds.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        return options.filterNot { it.id.trim().lowercase() in hidden }
    }

    fun deleteCoverTheme(
        option: ResolvedCoverThemeOption,
        allOptions: List<ResolvedCoverThemeOption>
    ): ScreenCoverPreferences {
        val targetId = option.id.trim().lowercase()
        val nextHidden = hiddenThemeIds
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet() + targetId
        val remaining = allOptions.filterNot { it.id.trim().lowercase() in nextHidden }
        if (!option.matchesSelection(this)) {
            return copy(hiddenThemeIds = nextHidden).sanitized()
        }
        val fallback = remaining.firstOrNull()
        return when {
            fallback?.customSpec != null -> copy(
                customThemeId = fallback.customSpec.id,
                hiddenThemeIds = nextHidden
            ).sanitized()
            fallback?.builtInTheme != null -> copy(
                theme = fallback.builtInTheme,
                customThemeId = "",
                hiddenThemeIds = nextHidden
            ).sanitized()
            else -> copy(
                enabled = false,
                theme = ScreenCoverTheme.AURORA_SILK,
                customThemeId = "",
                hiddenThemeIds = nextHidden
            ).sanitized()
        }
    }

    fun restoreHiddenCoverThemes(): ScreenCoverPreferences = copy(hiddenThemeIds = emptySet())

    fun unhideCoverThemeIds(ids: Collection<String>): ScreenCoverPreferences {
        if (hiddenThemeIds.isEmpty() || ids.isEmpty()) return this
        val toRestore = ids.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        return copy(hiddenThemeIds = hiddenThemeIds.filterNot { it.trim().lowercase() in toRestore }.toSet())
    }

    companion object {
        val IDLE_TIMEOUT_OPTIONS: List<Int> = listOf(15, 30, 60, 120, 300, 600, 0)

        fun formatTimeoutLabel(seconds: Int): String = when {
            seconds <= 0 -> "Manual Saja"
            seconds < 60 -> "$seconds detik"
            seconds % 60 == 0 -> "${seconds / 60} menit"
            else -> "${seconds / 60}m ${seconds % 60}d"
        }
    }
}
