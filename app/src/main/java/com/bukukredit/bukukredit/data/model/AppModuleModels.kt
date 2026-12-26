package com.bukukredit.bukukredit.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AppModuleCategory(
    val labelId: String,
    val shortHint: String
) {
    CALCULATOR_PRESET("Preset Kalkulator", "Skema bunga, tenor & pembulatan"),
    AGREEMENT_TEMPLATE("Template Perjanjian", "Naskah perjanjian PDF & kontrak"),
    RECEIPT_WA_PRESET("Template Kwitansi & WA", "Footer struk & format pengingat WA"),
    CUSTOM_CREDIT_FIELDS("Form Kredit Tambahan", "Field ekstra kontrak (IMEI, Jaminan, dll)"),
    DASHBOARD_WIDGET("Widget Beranda", "Kartu info & pintasan di Beranda"),
    FEATURE_TOGGLE("Sakelar Fitur Bawaan", "Aktif / nonaktifkan modul fitur toko"),
    BEHAVIOR_HOTFIX("Patch & Perbaikan JSON", "Perbaikan teks UI, validasi, pembulatan & saklar darurat via JSON"),
    FEATURE_BUNDLE("Fitur Baru Dinamis JSON", "Tambah layar fitur baru, KPI live, checklist & kalkulator rumus via JSON");

    companion object {
        fun fromRaw(raw: String?): AppModuleCategory {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
                ?: CALCULATOR_PRESET
        }
    }
}

enum class BuiltInModuleLifecycleState(val labelId: String) {
    INSTALLED("Terpasang & Tampil"),
    HIDDEN("Disembunyikan"),
    UNINSTALLED("Dicopot Permanen")
}

data class ArchivedModuleRecord(
    val moduleKey: String,
    val name: String,
    val description: String = "",
    val category: String = AppModuleCategory.CALCULATOR_PRESET.name,
    val version: String = "1.0.0",
    val packageJson: String = "",
    val targetSpec: ModuleTargetSpec = ModuleTargetSpec(),
    val builtInFeatureKey: String = "",
    val wasPublishedInCatalog: Boolean = false,
    val archivedAtMillis: Long = 0L
) {
    fun categoryEnum(): AppModuleCategory = AppModuleCategory.fromRaw(category)
    fun builtInFeatureOrNull(): BuiltInFeatureModule? =
        builtInFeatureKey.takeIf { it.isNotBlank() }?.let { BuiltInFeatureModule.fromKey(it) }
    fun isBuiltInFeature(): Boolean = builtInFeatureOrNull() != null
}

enum class ModuleTargetScope(
    val labelId: String,
    val shortHint: String
) {
    ALL("Semua Akun", "Berlaku untuk semua akun & peran terdaftar"),
    BY_ROLE("Peran Terdaftar", "Ditujukan ke Super User, User, dan/atau Kolektor"),
    BY_ACCOUNT("Akun Spesifik", "Ditujukan ke akun terdaftar tertentu");

    companion object {
        fun fromRaw(raw: String?): ModuleTargetScope {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ALL
        }
    }
}

data class ModuleTargetSpec(
    val scope: ModuleTargetScope = ModuleTargetScope.ALL,
    val roles: List<String> = emptyList(),
    val accountKeys: List<String> = emptyList()
) {
    fun normalized(): ModuleTargetSpec {
        val cleanRoles = roles.mapNotNull { raw ->
            WorkspaceRole.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }?.name
        }.distinct()
        val cleanAccounts = accountKeys
            .map { it.trim().lowercase().take(120) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(100)
        return when (scope) {
            ModuleTargetScope.ALL -> ModuleTargetSpec(ModuleTargetScope.ALL, emptyList(), emptyList())
            ModuleTargetScope.BY_ROLE -> ModuleTargetSpec(ModuleTargetScope.BY_ROLE, cleanRoles, emptyList())
            ModuleTargetScope.BY_ACCOUNT -> ModuleTargetSpec(ModuleTargetScope.BY_ACCOUNT, emptyList(), cleanAccounts)
        }
    }

    fun isValidSelection(): Boolean = when (scope) {
        ModuleTargetScope.ALL -> true
        ModuleTargetScope.BY_ROLE -> normalized().roles.isNotEmpty()
        ModuleTargetScope.BY_ACCOUNT -> normalized().accountKeys.isNotEmpty()
    }

    fun specificityRank(): Int = when (scope) {
        ModuleTargetScope.ALL -> 1
        ModuleTargetScope.BY_ROLE -> 2
        ModuleTargetScope.BY_ACCOUNT -> 3
    }

    fun summaryLabel(): String {
        val norm = normalized()
        return when (norm.scope) {
            ModuleTargetScope.ALL -> "Semua Akun"
            ModuleTargetScope.BY_ROLE -> {
                val labels = norm.roles.mapNotNull { r ->
                    WorkspaceRole.entries.firstOrNull { it.name == r }?.labelId
                }
                if (labels.isEmpty()) "Peran: Belum dipilih" else "Peran: ${labels.joinToString(", ")}"
            }
            ModuleTargetScope.BY_ACCOUNT -> {
                when {
                    norm.accountKeys.isEmpty() -> "Akun: Belum dipilih"
                    norm.accountKeys.size <= 2 -> "Akun: ${norm.accountKeys.joinToString(", ")}"
                    else -> "Akun: ${norm.accountKeys.take(2).joinToString(", ")} +${norm.accountKeys.size - 2}"
                }
            }
        }
    }

    fun matchesActor(
        actorRole: WorkspaceRole,
        actorIdentifiers: Set<String>
    ): Boolean {
        val norm = normalized()
        return when (norm.scope) {
            ModuleTargetScope.ALL -> true
            ModuleTargetScope.BY_ROLE -> norm.roles.any { it.equals(actorRole.name, ignoreCase = true) }
            ModuleTargetScope.BY_ACCOUNT -> {
                if (norm.accountKeys.isEmpty() || actorIdentifiers.isEmpty()) {
                    false
                } else {
                    norm.accountKeys.any { targetKey ->
                        val clean = targetKey.trim().lowercase()
                        val withoutAt = clean.removePrefix("@")
                        clean in actorIdentifiers || withoutAt in actorIdentifiers
                    }
                }
            }
        }
    }
}

data class RegisteredModuleTargetAccount(
    val key: String,
    val displayName: String,
    val subtitle: String,
    val role: WorkspaceRole,
    val active: Boolean = true
)

enum class NetworkModePolicy(
    val labelId: String,
    val shortLabel: String
) {
    ONLINE_AND_OFFLINE("Mode Online & Offline", "Online & Offline"),
    ONLINE_ONLY("Hanya Mode Online", "Hanya Online"),
    OFFLINE_ONLY("Hanya Mode Offline", "Hanya Offline");

    val isLocked: Boolean
        get() = this != ONLINE_AND_OFFLINE
}

enum class BuiltInFeatureGroup(
    val labelId: String
) {
    TRANSAKSI("Transaksi & Buku"),
    NAVIGASI("Navigasi & Halaman"),
    TAMPILAN("Tampilan & Audio"),
    DOKUMEN("Kwitansi, Printer & Data"),
    OPERASIONAL("Tim, Wilayah & Notif"),
    KEAMANAN_JARINGAN("Keamanan & Jaringan")
}

enum class BuiltInFeatureModule(
    val docId: String,
    val title: String,
    val description: String,
    val defaultEnabled: Boolean = true,
    val group: BuiltInFeatureGroup = BuiltInFeatureGroup.TRANSAKSI
) {
    CREDIT_MODE(
        docId = "builtin_credit_mode",
        title = "Mode Kredit",
        description = "Buku kredit barang, stok, uang muka & cicilan.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TRANSAKSI
    ),
    HUTANG_PIUTANG(
        docId = "builtin_hutang_piutang",
        title = "Mode Hutang Piutang",
        description = "Buku pinjaman dana terpisah dari kredit barang.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TRANSAKSI
    ),
    CREDIT_CALCULATOR(
        docId = "builtin_credit_calculator",
        title = "Kalkulator Cicilan",
        description = "Simulasi bunga harian, mingguan, bulanan & pengaturan suku bunga.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TRANSAKSI
    ),
    DAILY_REMITTANCE(
        docId = "builtin_daily_remittance",
        title = "Setoran Harian",
        description = "Rekonsiliasi & verifikasi setoran kasir/kolektor di Laporan & Menu.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TRANSAKSI
    ),
    DASHBOARD_PAYMENT_WIDGET(
        docId = "builtin_dashboard_payment_widget",
        title = "Widget Pembayaran Beranda",
        description = "Widget tagihan Kredit & Piutang (Harian, Mingguan, Bulanan) di Beranda dengan bayar cepat, cetak struk & ingat posisi scroll.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TRANSAKSI
    ),
    BAD_DEBT_REGISTRY(
        docId = "builtin_bad_debt_registry",
        title = "Blacklist Kredit Macet",
        description = "Lencana macet, peringatan NIK & laporan blacklist lintas toko.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TRANSAKSI
    ),
    GENERAL_CASHFLOW(
        docId = "builtin_general_cashflow",
        title = "Catat Kas Masuk & Pengeluaran",
        description = "Tombol pencatatan pemasukan umum & pengeluaran modal di halaman Laporan.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TRANSAKSI
    ),
    ONLINE_PORTAL(
        docId = "builtin_online_portal",
        title = "Portal Pengajuan Online",
        description = "Pendaftaran & pengajuan kredit pelanggan online.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TRANSAKSI
    ),
    REPORTS_TAB(
        docId = "builtin_reports_tab",
        title = "Halaman Laporan & Arus Kas",
        description = "Tab Laporan di navigasi, menu atas & tombol pintasan Arus Kas Beranda.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.NAVIGASI
    ),
    CATALOG_TAB(
        docId = "builtin_catalog_tab",
        title = "Halaman Data Pelanggan & Barang",
        description = "Tab Data & Pelanggan / Debitur & Paket di navigasi dan menu atas.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.NAVIGASI
    ),
    DASHBOARD_FILTERS(
        docId = "builtin_dashboard_filters",
        title = "Filter Wilayah & Akun Beranda",
        description = "Dropdown penyaring data per wilayah, User & Kolektor di Beranda.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.NAVIGASI
    ),
    BOTTOM_NAVIGATION(
        docId = "builtin_bottom_navigation",
        title = "Navigasi Bawah",
        description = "Bilah navigasi dock bawah & opsi tampil/sembunyi.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.NAVIGASI
    ),
    TOP_NAVIGATION(
        docId = "builtin_top_navigation",
        title = "Navigasi Atas",
        description = "Tombol & panel menu kaca kristal di bagian atas.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.NAVIGASI
    ),
    APPEARANCE_THEME(
        docId = "builtin_appearance_theme",
        title = "Tema Kaca Kristal, Mode Malam & Galeri",
        description = "Ganti latar belakang galeri, Mode Malam & reset tampilan kaca kristal.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TAMPILAN
    ),
    FULLSCREEN_COVER(
        docId = "builtin_fullscreen_cover",
        title = "Animasi Penutup Layar Penuh",
        description = "Penutup layar otomatis/manual dengan 8 tema animasi (termasuk Balon Windows & Pemain Skateboard) & jam.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TAMPILAN
    ),
    SOUND_SETTINGS(
        docId = "builtin_sound_settings",
        title = "Pengaturan Suara",
        description = "Efek suara aplikasi (50 efek) & kontrol audio.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TAMPILAN
    ),
    BALANCE_PRIVACY_EYE(
        docId = "builtin_balance_privacy",
        title = "Tombol Sembunyikan Saldo",
        description = "Ikon mata di Beranda untuk menyamarkan total piutang berjalan.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.TAMPILAN
    ),
    THERMAL_PRINTER(
        docId = "builtin_thermal_printer",
        title = "Printer Thermal Bluetooth",
        description = "Cetak struk & kwitansi langsung via Bluetooth serta pengaturan printer.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.DOKUMEN
    ),
    RECEIPT_CUSTOMIZATION(
        docId = "builtin_receipt_style",
        title = "Kustomisasi Tampilan Kwitansi",
        description = "Atur header, stempel, tata letak & gaya kwitansi digital.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.DOKUMEN
    ),
    STORE_IDENTITY(
        docId = "builtin_store_identity",
        title = "Identitas Usaha, Logo, TTD & Akad",
        description = "Nama/logo toko, TTD pihak pertama, saksi & template akad hukum PDF.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.DOKUMEN
    ),
    BACKUP_EXCEL(
        docId = "builtin_backup_excel",
        title = "Backup Data & Ekspor Excel/CSV",
        description = "Cadangkan/pulihkan database JSON, foto SD Card & ekspor laporan CSV/Excel.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.DOKUMEN
    ),
    REGION_DIVISION(
        docId = "builtin_region_division",
        title = "Pembagian Wilayah",
        description = "Kelompokkan pelanggan, kredit & staff per wilayah serta mode bagi wilayah.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.OPERASIONAL
    ),
    STAFF_TEAM_MANAGEMENT(
        docId = "builtin_staff_management",
        title = "Manajemen Akun User & Kolektor",
        description = "Tambah, edit, nonaktifkan & atur hak akses akun User serta Kolektor.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.OPERASIONAL
    ),
    AUTO_REMINDERS(
        docId = "builtin_auto_reminders",
        title = "Notifikasi & Pengingat Otomatis",
        description = "Pengingat tagihan jatuh tempo harian & monitor latar belakang.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.OPERASIONAL
    ),
    SUPER_USER_CHAT(
        docId = "builtin_super_user_chat",
        title = "Chat Super User & Admin",
        description = "Tombol chat, lencana pesan belum dibaca & ruang obrolan di Beranda.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.OPERASIONAL
    ),
    DEVICE_PERMISSIONS_CARD(
        docId = "builtin_device_perms",
        title = "Banner & Pengaturan Izin Perangkat",
        description = "Banner cepat izin perangkat di Beranda & kartu cek izin di Pengaturan.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.OPERASIONAL
    ),
    SENSITIVE_TX_PIN(
        docId = "builtin_sensitive_tx_pin",
        title = "PIN Transaksi Sensitif",
        description = "Wajib PIN 6 digit / biometrik sebelum transaksi sensitif.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.KEAMANAN_JARINGAN
    ),
    SCREEN_PRIVACY_GUARD(
        docId = "builtin_screen_guard",
        title = "Anti-Screenshot & Layar Tetap Menyala",
        description = "Blokir tangkapan layar (FLAG_SECURE) & kontrol layar tetap menyala.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.KEAMANAN_JARINGAN
    ),
    ONLINE_ONLY_MODE(
        docId = "builtin_online_only_mode",
        title = "Hanya Mode Online",
        description = "Kunci perangkat agar selalu online & blokir mode offline manual.",
        defaultEnabled = false,
        group = BuiltInFeatureGroup.KEAMANAN_JARINGAN
    ),
    OFFLINE_ONLY_MODE(
        docId = "builtin_offline_only_mode",
        title = "Hanya Mode Offline",
        description = "Kunci perangkat di mode offline lokal penuh tanpa sinkronisasi cloud.",
        defaultEnabled = false,
        group = BuiltInFeatureGroup.KEAMANAN_JARINGAN
    ),
    ONLINE_AND_OFFLINE_MODE(
        docId = "builtin_online_offline_mode",
        title = "Mode Online dan Offline",
        description = "Izinkan beralih bebas antara mode online cloud dan mode offline lokal.",
        defaultEnabled = true,
        group = BuiltInFeatureGroup.KEAMANAN_JARINGAN
    );

    companion object {
        fun fromKey(raw: String?): BuiltInFeatureModule? {
            val clean = raw?.trim().orEmpty()
            return entries.firstOrNull {
                it.name.equals(clean, ignoreCase = true) ||
                    it.docId.equals(clean, ignoreCase = true)
            }
        }
    }
}

enum class ModuleSourceType {
    CATALOG,
    LOCAL_UPLOAD,
    FEATURE_TOGGLE;

    companion object {
        fun fromRaw(raw: String?): ModuleSourceType {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
                ?: LOCAL_UPLOAD
        }
    }
}

@Keep
@IgnoreExtraProperties
data class AppCatalogModule(
    @DocumentId val id: String = "",
    val moduleKey: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = AppModuleCategory.CALCULATOR_PRESET.name,
    val version: String = "1.0.0",
    val authorName: String = "",
    val authorEmail: String = "",
    val packageJson: String = "",
    val active: Boolean = true,
    val targetScope: String = ModuleTargetScope.ALL.name,
    val targetRoles: List<String> = emptyList(),
    val targetAccountKeys: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): AppModuleCategory = AppModuleCategory.fromRaw(category)

    fun targetSpec(): ModuleTargetSpec = ModuleTargetSpec(
        scope = ModuleTargetScope.fromRaw(targetScope),
        roles = targetRoles,
        accountKeys = targetAccountKeys
    ).normalized()
}

@Keep
@IgnoreExtraProperties
data class InstalledWorkspaceModule(
    @DocumentId val id: String = "",
    val userId: String = "",
    val moduleKey: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = AppModuleCategory.CALCULATOR_PRESET.name,
    val version: String = "1.0.0",
    val packageJson: String = "",
    val enabled: Boolean = true,
    val sourceType: String = ModuleSourceType.LOCAL_UPLOAD.name,
    val targetScope: String = ModuleTargetScope.ALL.name,
    val targetRoles: List<String> = emptyList(),
    val targetAccountKeys: List<String> = emptyList(),
    val installedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): AppModuleCategory = AppModuleCategory.fromRaw(category)
    fun sourceTypeEnum(): ModuleSourceType = ModuleSourceType.fromRaw(sourceType)

    fun targetSpec(): ModuleTargetSpec = ModuleTargetSpec(
        scope = ModuleTargetScope.fromRaw(targetScope),
        roles = targetRoles,
        accountKeys = targetAccountKeys
    ).normalized()
}
