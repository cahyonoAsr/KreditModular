package com.bukukredit.bukukredit.service

import com.bukukredit.bukukredit.data.model.AppCatalogModule
import com.bukukredit.bukukredit.data.model.AppModuleCategory
import com.bukukredit.bukukredit.data.model.BuiltInFeatureModule
import com.bukukredit.bukukredit.data.model.InstalledWorkspaceModule
import com.bukukredit.bukukredit.data.model.ModuleTargetSpec
import com.bukukredit.bukukredit.data.model.WorkspaceRole
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData

data class ModuleImpactReport(
    val subjectTitle: String,
    val actionLabel: String,
    val isDeleteAction: Boolean,
    val targetSummary: String,
    val connectedItems: List<String>,
    val unavailableFeatures: List<String>,
    val summaryNote: String = ""
) {
    val shouldWarn: Boolean
        get() = connectedItems.isNotEmpty() || unavailableFeatures.isNotEmpty()
}

object ModuleDependencyAnalyzer {

    fun analyzeBuiltInFeatureImpact(
        feature: BuiltInFeatureModule,
        isDeleteRule: Boolean,
        targetTurningEnabled: Boolean,
        target: ModuleTargetSpec,
        data: LedgerWorkspaceData
    ): ModuleImpactReport {
        val normTarget = target.normalized()
        val ruleKey = ModulePackageCodec.buildFeatureRuleModuleKey(feature, normTarget)
        val connected = linkedSetOf<String>()
        val unavailable = linkedSetOf<String>()

        val hasCatalogRule = data.catalogModules.any { it.id == ruleKey || it.moduleKey == ruleKey }
        val hasInstalledRule = data.installedModules.any { it.id == ruleKey || it.moduleKey == ruleKey }
        if (isDeleteRule) {
            if (hasCatalogRule && hasInstalledRule) {
                connected.add("Aturan Katalog Cloud & salinan Terpasang Lokal ($ruleKey)")
            }
            val siblingRules = countOtherFeatureRules(feature, ruleKey, data)
            if (siblingRules > 0) {
                connected.add("$siblingRules aturan sasaran lain untuk \"${feature.title}\" di peran/akun berbeda")
            }
        }

        // Only warn about feature loss when disabling a feature, turning ON OFFLINE_ONLY_MODE / ONLINE_ONLY_MODE,
        // or deleting an active rule whose removal changes/impacts connected modules or data.
        val isDisablingFeature = !isDeleteRule && !targetTurningEnabled
        val isEnablingOfflineLock = !isDeleteRule && targetTurningEnabled && feature == BuiltInFeatureModule.OFFLINE_ONLY_MODE
        val isEnablingOnlineLock = !isDeleteRule && targetTurningEnabled && feature == BuiltInFeatureModule.ONLINE_ONLY_MODE

        val fallbackEnabledAfterDelete = if (isDeleteRule) {
            simulateBuiltInEnabledAfterRuleRemoval(feature, ruleKey, normTarget, data)
        } else {
            targetTurningEnabled
        }

        val losesFeature = when {
            isDisablingFeature -> true
            isDeleteRule && !fallbackEnabledAfterDelete -> true
            else -> false
        }

        if (isEnablingOfflineLock) {
            connected.add("Modul ${BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE.title} & ${BuiltInFeatureModule.ONLINE_ONLY_MODE.title} (akan ditimpa)")
            if (data.isFeatureEnabled(BuiltInFeatureModule.ONLINE_PORTAL)) {
                connected.add("Modul ${BuiltInFeatureModule.ONLINE_PORTAL.title}")
            }
            if (data.isFeatureEnabled(BuiltInFeatureModule.BAD_DEBT_REGISTRY)) {
                connected.add("Modul ${BuiltInFeatureModule.BAD_DEBT_REGISTRY.title} (sinkronisasi lintas toko)")
            }
            unavailable.add("Sinkronisasi data cloud real-time antar perangkat (Super User / User / Kolektor)")
            unavailable.add("Distribusi pembaruan Toko Modul Cloud secara langsung")
            unavailable.add("Portal Pengajuan Kredit Online & daftar NIK macet lintas toko live")
        } else if (isEnablingOnlineLock) {
            connected.add("Modul ${BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE.title} & ${BuiltInFeatureModule.OFFLINE_ONLY_MODE.title} (akan ditimpa)")
            unavailable.add("Saklar Mode Offline Manual di Beranda & Pengaturan (operator wajib online)")
        } else if (losesFeature || isDeleteRule) {
            populateBuiltInDependencies(
                feature = feature,
                data = data,
                includeUnavailableEffects = losesFeature || isDeleteRule,
                connected = connected,
                unavailable = unavailable
            )
        }

        val actionText = when {
            isDeleteRule -> "Hapus Aturan Modul"
            targetTurningEnabled -> "Aktifkan Modul"
            else -> "Nonaktifkan Modul"
        }

        val note = when {
            isDeleteRule && fallbackEnabledAfterDelete ->
                "Aturan khusus (${normTarget.summaryLabel()}) akan dihapus dan kembali mengikuti aturan warisan/default aktif (${if (feature.defaultEnabled) "Aktif" else "Nonaktif"})."
            isDeleteRule ->
                "Menghapus aturan ini akan mengembalikan fitur ke status nonaktif sesuai konfigurasi induk."
            isEnablingOfflineLock ->
                "Perangkat pada sasaran terpilih akan dikunci penuh pada mode offline lokal."
            isEnablingOnlineLock ->
                "Perangkat pada sasaran terpilih dilarang beralih ke mode offline manual."
            else ->
                "Menonaktifkan modul ini memengaruhi modul dan fitur yang bergantung pada layanannya."
        }

        return ModuleImpactReport(
            subjectTitle = feature.title,
            actionLabel = actionText,
            isDeleteAction = isDeleteRule,
            targetSummary = normTarget.summaryLabel(),
            connectedItems = connected.toList(),
            unavailableFeatures = unavailable.toList(),
            summaryNote = note
        )
    }

    fun analyzeCatalogModuleImpact(
        module: AppCatalogModule,
        isDelete: Boolean,
        data: LedgerWorkspaceData
    ): ModuleImpactReport {
        val cat = module.categoryEnum()
        if (cat == AppModuleCategory.FEATURE_TOGGLE) {
            val parsed = ModulePackageCodec.parsePackageJson(module.packageJson).getOrNull()?.payload
                as? ModulePackageCodec.ModulePayload.FeatureToggle
            if (parsed != null) {
                val base = analyzeBuiltInFeatureImpact(
                    feature = parsed.feature,
                    isDeleteRule = isDelete,
                    targetTurningEnabled = false,
                    target = module.targetSpec(),
                    data = data
                )
                val key = module.moduleKey.ifBlank { module.id }
                val linkedLocal = data.installedModules.firstOrNull {
                    it.moduleKey == key || it.id == key
                }
                val mergedConnected = linkedSetOf<String>().apply {
                    addAll(base.connectedItems)
                    if (linkedLocal != null) {
                        add("Salinan Terpasang Lokal: \"${linkedLocal.name}\"")
                    }
                }
                return base.copy(
                    subjectTitle = "${module.name} (${parsed.feature.title})",
                    actionLabel = if (isDelete) "Hapus Modul Katalog" else "Nonaktifkan Modul Katalog",
                    isDeleteAction = isDelete,
                    connectedItems = mergedConnected.toList()
                )
            }
        }

        val connected = linkedSetOf<String>()
        val unavailable = linkedSetOf<String>()
        val key = module.moduleKey.ifBlank { module.id }

        val linkedInstalled = data.installedModules.firstOrNull {
            it.moduleKey.equals(key, ignoreCase = true) || it.id.equals(key, ignoreCase = true)
        }
        if (linkedInstalled != null) {
            connected.add("Modul Terpasang Lokal: \"${linkedInstalled.name}\" (${linkedInstalled.targetSpec().summaryLabel()})")
        }

        analyzeCustomPayloadLinks(
            moduleName = module.name,
            category = cat,
            packageJson = module.packageJson,
            data = data,
            connected = connected,
            unavailable = unavailable
        )

        val actionText = if (isDelete) "Hapus Modul Katalog" else "Nonaktifkan Modul Katalog"
        return ModuleImpactReport(
            subjectTitle = module.name,
            actionLabel = actionText,
            isDeleteAction = isDelete,
            targetSummary = module.targetSpec().summaryLabel(),
            connectedItems = connected.toList(),
            unavailableFeatures = unavailable.toList(),
            summaryNote = if (isDelete) {
                "Modul cloud ini akan dihapus dari distribusi ke akun sasaran."
            } else {
                "Menonaktifkan modul katalog akan menghentikan penerapannya di akun sasaran."
            }
        )
    }

    fun analyzeInstalledModuleImpact(
        module: InstalledWorkspaceModule,
        isDelete: Boolean,
        data: LedgerWorkspaceData
    ): ModuleImpactReport {
        val cat = module.categoryEnum()
        if (cat == AppModuleCategory.FEATURE_TOGGLE) {
            val parsed = ModulePackageCodec.parsePackageJson(module.packageJson).getOrNull()?.payload
                as? ModulePackageCodec.ModulePayload.FeatureToggle
            if (parsed != null) {
                val base = analyzeBuiltInFeatureImpact(
                    feature = parsed.feature,
                    isDeleteRule = isDelete,
                    targetTurningEnabled = false,
                    target = module.targetSpec(),
                    data = data
                )
                val key = module.moduleKey.ifBlank { module.id }
                val linkedCatalog = data.catalogModules.firstOrNull {
                    it.moduleKey == key || it.id == key
                }
                val mergedConnected = linkedSetOf<String>().apply {
                    addAll(base.connectedItems)
                    if (linkedCatalog != null) {
                        add("Sumber Katalog Cloud: \"${linkedCatalog.name}\"")
                    }
                }
                return base.copy(
                    subjectTitle = "${module.name} (${parsed.feature.title})",
                    actionLabel = if (isDelete) "Copot Modul" else "Nonaktifkan Modul",
                    isDeleteAction = isDelete,
                    connectedItems = mergedConnected.toList()
                )
            }
        }

        val connected = linkedSetOf<String>()
        val unavailable = linkedSetOf<String>()
        val key = module.moduleKey.ifBlank { module.id }

        val linkedCatalog = data.catalogModules.firstOrNull {
            it.moduleKey.equals(key, ignoreCase = true) || it.id.equals(key, ignoreCase = true)
        }
        if (linkedCatalog != null) {
            connected.add("Terhubung ke Katalog Cloud: \"${linkedCatalog.name}\" (${if (linkedCatalog.active) "masih aktif di cloud" else "nonaktif"})")
        }

        analyzeCustomPayloadLinks(
            moduleName = module.name,
            category = cat,
            packageJson = module.packageJson,
            data = data,
            connected = connected,
            unavailable = unavailable
        )

        return ModuleImpactReport(
            subjectTitle = module.name,
            actionLabel = if (isDelete) "Copot Modul Terpasang" else "Nonaktifkan Modul Terpasang",
            isDeleteAction = isDelete,
            targetSummary = module.targetSpec().summaryLabel(),
            connectedItems = connected.toList(),
            unavailableFeatures = unavailable.toList(),
            summaryNote = if (isDelete) {
                "Modul akan dicopot dari daftar modul terpasang toko ini."
            } else {
                "Modul terpasang ini akan berhenti berjalan di layar terkait."
            }
        )
    }

    private fun analyzeCustomPayloadLinks(
        moduleName: String,
        category: AppModuleCategory,
        packageJson: String,
        data: LedgerWorkspaceData,
        connected: MutableSet<String>,
        unavailable: MutableSet<String>
    ) {
        val parsed = ModulePackageCodec.parsePackageJson(packageJson).getOrNull()?.payload
        when (category) {
            AppModuleCategory.CALCULATOR_PRESET -> {
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_CALCULATOR.title}")
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_MODE.title} & ${BuiltInFeatureModule.HUTANG_PIUTANG.title}")
                val linkedWidgets = data.activeDashboardWidgetModules().filter { (_, widget) ->
                    widget.actionTarget == ModulePackageCodec.DashboardWidgetAction.CALCULATOR
                }
                if (linkedWidgets.isNotEmpty()) {
                    connected.add("Widget Beranda pemanggil Kalkulator: ${linkedWidgets.joinToString { "\"${it.first.name}\"" }}")
                }
                unavailable.add("Tombol cepat preset bunga \"$moduleName\" di layar Kalkulator Cicilan")
                unavailable.add("Penerapan langsung skema bunga preset tersebut saat membuat kontrak")
            }

            AppModuleCategory.AGREEMENT_TEMPLATE -> {
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_MODE.title} & ${BuiltInFeatureModule.HUTANG_PIUTANG.title} (Pembuatan Kontrak)")
                if (data.credits.isNotEmpty()) {
                    connected.add("Data Kontrak & Akad PDF (${data.credits.size} kontrak aktif/riwayat)")
                }
                unavailable.add("Pilihan template naskah perjanjian \"$moduleName\" saat membuat akad kredit/pinjaman baru")
                unavailable.add("Pencetakan PDF akad baru menggunakan format naskah dari modul ini")
            }

            AppModuleCategory.RECEIPT_WA_PRESET -> {
                connected.add("Modul ${BuiltInFeatureModule.THERMAL_PRINTER.title} (Footer Struk)")
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_MODE.title} / Jatuh Tempo (Pengingat WhatsApp)")
                if (data.dueReminders.isNotEmpty()) {
                    connected.add("${data.dueReminders.size} pengingat jatuh tempo pelanggan yang memakai pesan WA")
                }
                unavailable.add("Footer struk kwitansi thermal otomatis dari modul \"$moduleName\"")
                unavailable.add("Template pesan penagihan WhatsApp kustom modul \"$moduleName\"")
            }

            AppModuleCategory.CUSTOM_CREDIT_FIELDS -> {
                val fieldsPayload = parsed as? ModulePackageCodec.ModulePayload.CustomCreditFields
                val fieldLabels = fieldsPayload?.fields?.joinToString(", ") { it.label }.orEmpty()
                connected.add("Form Kontrak Baru (${BuiltInFeatureModule.CREDIT_MODE.title} & ${BuiltInFeatureModule.HUTANG_PIUTANG.title})")
                connected.add("Modul ${BuiltInFeatureModule.BACKUP_EXCEL.title} (catatan ekstra kontrak)")
                if (fieldLabels.isNotBlank()) {
                    connected.add("Kolom input tambahan: $fieldLabels")
                }
                if (data.credits.isNotEmpty()) {
                    connected.add("${data.credits.size} data kontrak tersimpan (riwayat lama tetap aman)")
                }
                unavailable.add("Pengisian kolom tambahan (${fieldLabels.ifBlank { moduleName }}) saat membuat kontrak kredit baru")
            }

            AppModuleCategory.DASHBOARD_WIDGET -> {
                val widgetPayload = parsed as? ModulePackageCodec.ModulePayload.DashboardWidget
                when (widgetPayload?.actionTarget) {
                    ModulePackageCodec.DashboardWidgetAction.CREDITS -> {
                        connected.add("Beranda & Modul ${BuiltInFeatureModule.CREDIT_MODE.title} / ${BuiltInFeatureModule.HUTANG_PIUTANG.title}")
                        unavailable.add("Pintasan cepat ke halaman Kredit/Pinjaman dari kartu widget ini")
                    }
                    ModulePackageCodec.DashboardWidgetAction.CALCULATOR -> {
                        connected.add("Beranda & Modul ${BuiltInFeatureModule.CREDIT_CALCULATOR.title}")
                        unavailable.add("Pintasan cepat ke Kalkulator Cicilan dari kartu widget ini")
                    }
                    ModulePackageCodec.DashboardWidgetAction.REPORTS -> {
                        connected.add("Beranda & Laporan Keuangan (${BuiltInFeatureModule.BACKUP_EXCEL.title})")
                        unavailable.add("Pintasan cepat ke Laporan & Statistik dari kartu widget ini")
                    }
                    ModulePackageCodec.DashboardWidgetAction.SETTINGS -> {
                        connected.add("Beranda & Pengaturan / Toko Modul")
                        unavailable.add("Pintasan cepat ke Pengaturan dari kartu widget ini")
                    }
                    else -> {
                        connected.add("Tampilan Beranda (Dashboard)")
                    }
                }
                unavailable.add("Kartu informasi widget \"$moduleName\" tidak lagi tampil di Beranda")
            }

            AppModuleCategory.BEHAVIOR_HOTFIX -> {
                val hotfix = parsed as? ModulePackageCodec.ModulePayload.BehaviorHotfix
                connected.add("Mesin Patch & Perbaikan JSON Runtime (berlaku tanpa update APK)")
                if (hotfix != null) {
                    if (hotfix.uiTextOverrides.isNotEmpty()) {
                        connected.add("${hotfix.uiTextOverrides.size} perbaikan label/teks UI")
                    }
                    if (hotfix.featureForcedStates.isNotEmpty()) {
                        connected.add("${hotfix.featureForcedStates.size} override saklar fitur darurat")
                    }
                    if (hotfix.calculatorOverrides.roundingUnit != null) {
                        connected.add("Override pembulatan kalkulator: Rp ${hotfix.calculatorOverrides.roundingUnit}")
                    }
                    if (hotfix.announcementBanner != null) {
                        connected.add("Banner pengumuman: \"${hotfix.announcementBanner.title}\"")
                    }
                }
                unavailable.add("Perbaikan perilaku & patch JSON \"$moduleName\" akan kembali ke bawaan aplikasi")
            }

            AppModuleCategory.FEATURE_BUNDLE -> {
                val bundle = parsed as? ModulePackageCodec.ModulePayload.FeatureBundle
                connected.add("Layar Fitur Dinamis JSON (${bundle?.entryPoint?.labelId ?: "Beranda"})")
                if (bundle != null) {
                    connected.add("${bundle.blocks.size} blok fitur interaktif (KPI / Kalkulator / Checklist / Aksi)")
                }
                unavailable.add("Fitur baru \"${bundle?.screenTitle ?: moduleName}\" tidak lagi tampil di aplikasi sampai dipasang ulang")
            }

            AppModuleCategory.FEATURE_TOGGLE -> Unit
        }
    }

    private fun populateBuiltInDependencies(
        feature: BuiltInFeatureModule,
        data: LedgerWorkspaceData,
        includeUnavailableEffects: Boolean,
        connected: MutableSet<String>,
        unavailable: MutableSet<String>
    ) {
        val activeCustomModules = data.effectiveCustomModules()
        val calcPresets = activeCustomModules.filter { it.categoryEnum() == AppModuleCategory.CALCULATOR_PRESET }
        val customFields = activeCustomModules.filter { it.categoryEnum() == AppModuleCategory.CUSTOM_CREDIT_FIELDS }
        val agreementMods = activeCustomModules.filter { it.categoryEnum() == AppModuleCategory.AGREEMENT_TEMPLATE }
        val receiptMods = activeCustomModules.filter { it.categoryEnum() == AppModuleCategory.RECEIPT_WA_PRESET }

        when (feature) {
            BuiltInFeatureModule.CREDIT_MODE -> {
                if (customFields.isNotEmpty()) {
                    connected.add("Modul Form Tambahan: ${customFields.joinToString { "\"${it.name}\"" }}")
                }
                if (agreementMods.isNotEmpty()) {
                    connected.add("Modul Template Akad: ${agreementMods.joinToString { "\"${it.name}\"" }}")
                }
                if (calcPresets.isNotEmpty()) {
                    connected.add("Modul Preset Kalkulator: ${calcPresets.joinToString { "\"${it.name}\"" }}")
                }
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_CALCULATOR.title} & ${BuiltInFeatureModule.ONLINE_PORTAL.title}")
                if (data.isFeatureEnabled(BuiltInFeatureModule.HUTANG_PIUTANG)) {
                    connected.add("Pemindah mode ${BuiltInFeatureModule.HUTANG_PIUTANG.title}")
                } else {
                    connected.add("PERINGATAN KRITIS: ${BuiltInFeatureModule.HUTANG_PIUTANG.title} juga sedang nonaktif!")
                }
                val creditCount = data.credits.count { !it.isHutang() }
                if (creditCount > 0 || data.products.isNotEmpty()) {
                    connected.add("Data terhubung: $creditCount kontrak kredit barang & ${data.products.size} katalog barang")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Pengoperasian Mode Kredit Barang & menu Katalog Barang")
                    unavailable.add("Pembuatan kontrak kredit barang baru & template akad barang")
                    unavailable.add("Pengalih mode antara Kredit Barang dan Hutang Piutang")
                }
            }

            BuiltInFeatureModule.HUTANG_PIUTANG -> {
                if (customFields.isNotEmpty()) {
                    connected.add("Modul Form Tambahan: ${customFields.joinToString { "\"${it.name}\"" }}")
                }
                if (agreementMods.isNotEmpty()) {
                    connected.add("Modul Template Akad: ${agreementMods.joinToString { "\"${it.name}\"" }}")
                }
                connected.add("Pemindah mode ${BuiltInFeatureModule.CREDIT_MODE.title}")
                val hutangCount = data.credits.count { it.isHutang() }
                if (hutangCount > 0) {
                    connected.add("Data terhubung: $hutangCount kontrak Hutang Piutang")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Mode Hutang Piutang, buku Debitur, dan Paket Pinjaman terpisah")
                    unavailable.add("Tombol alih mode aplikasi antara Kredit dan Hutang Piutang")
                }
            }

            BuiltInFeatureModule.CREDIT_CALCULATOR -> {
                if (calcPresets.isNotEmpty()) {
                    connected.add("${calcPresets.size} modul Preset Kalkulator: ${calcPresets.joinToString { "\"${it.name}\"" }}")
                }
                val widgetCalc = data.activeDashboardWidgetModules().filter {
                    it.second.actionTarget == ModulePackageCodec.DashboardWidgetAction.CALCULATOR
                }
                if (widgetCalc.isNotEmpty()) {
                    connected.add("Widget Beranda: ${widgetCalc.joinToString { "\"${it.first.name}\"" }}")
                }
                connected.add("Modul ${BuiltInFeatureModule.TOP_NAVIGATION.title} (pintasan Kalkulator) & ${BuiltInFeatureModule.SENSITIVE_TX_PIN.title} (PIN ubah bunga)")
                if (includeUnavailableEffects) {
                    unavailable.add("Halaman & simulasi Kalkulator Cicilan harian/mingguan/bulanan")
                    unavailable.add("Semua preset bunga kustom yang terpasang untuk kalkulator")
                }
            }

            BuiltInFeatureModule.THERMAL_PRINTER -> {
                if (receiptMods.isNotEmpty()) {
                    connected.add("${receiptMods.size} modul Template Kwitansi & WA: ${receiptMods.joinToString { "\"${it.name}\"" }}")
                }
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_MODE.title} (cetak struk angsuran/akad)")
                if (includeUnavailableEffects) {
                    unavailable.add("Cetak struk & kwitansi lewat Printer Thermal Bluetooth")
                    unavailable.add("Pengaturan ukuran kertas, koneksi & penyesuaian struk Bluetooth")
                }
            }

            BuiltInFeatureModule.BOTTOM_NAVIGATION -> {
                val topNavOn = data.isFeatureEnabled(BuiltInFeatureModule.TOP_NAVIGATION)
                connected.add(
                    if (topNavOn) {
                        "Modul ${BuiltInFeatureModule.TOP_NAVIGATION.title} (akan menjadi satu-satunya navigasi utama)"
                    } else {
                        "PERINGATAN: ${BuiltInFeatureModule.TOP_NAVIGATION.title} juga sedang NONAKTIF — perpindahan halaman bisa terkunci!"
                    }
                )
                if (includeUnavailableEffects) {
                    unavailable.add("Bilah Navigasi Bawah untuk pindah cepat antar tab utama")
                    unavailable.add("Saklar \"Sembunyikan Navigasi Bawah\" di Menu Atas & Pengaturan")
                }
            }

            BuiltInFeatureModule.TOP_NAVIGATION -> {
                val bottomNavOn = data.isFeatureEnabled(BuiltInFeatureModule.BOTTOM_NAVIGATION)
                connected.add(
                    if (bottomNavOn) {
                        "Modul ${BuiltInFeatureModule.BOTTOM_NAVIGATION.title}"
                    } else {
                        "PERINGATAN: ${BuiltInFeatureModule.BOTTOM_NAVIGATION.title} juga sedang NONAKTIF!"
                    }
                )
                connected.add("Pintasan cepat: Kalkulator, Pembagian Wilayah, Setoran Harian, Blacklist Macet & Pengaturan Suara")
                if (includeUnavailableEffects) {
                    unavailable.add("Tombol & panel menu kaca kristal Navigasi Atas")
                    unavailable.add("Akses pintasan cepat dari menu atas ke sub-fitur & Toko Modul")
                }
            }

            BuiltInFeatureModule.SENSITIVE_TX_PIN -> {
                connected.add("Modul ${BuiltInFeatureModule.FULLSCREEN_COVER.title} (opsi kunci PIN saat buka layar penuh)")
                connected.add("Modul ${BuiltInFeatureModule.BACKUP_EXCEL.title} (verifikasi PIN saat Pulihkan Data JSON)")
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_CALCULATOR.title} (verifikasi PIN ubah suku bunga)")
                connected.add("Manajemen Staff & Transaksi Pembatalan/Hapus Kredit & Pelanggan")
                if (includeUnavailableEffects) {
                    unavailable.add("Keamanan PIN 6 digit & Biometrik untuk transaksi sensitif")
                    unavailable.add("Kunci PIN pembuka Animasi Penutup Layar Penuh")
                    unavailable.add("Konfirmasi PIN saat pulihkan backup, ubah bunga kalkulator, atau hapus data")
                }
            }

            BuiltInFeatureModule.FULLSCREEN_COVER -> {
                connected.add("Modul ${BuiltInFeatureModule.SENSITIVE_TX_PIN.title} (kunci pembuka penutup layar)")
                if (includeUnavailableEffects) {
                    unavailable.add("Penutup Layar Penuh otomatis (idle) & tombol kunci layar manual")
                    unavailable.add("Kartu pengaturan 6 tema animasi, jam AMOLED, dan jeda waktu otomatis")
                }
            }

            BuiltInFeatureModule.SOUND_SETTINGS -> {
                connected.add("Modul ${BuiltInFeatureModule.TOP_NAVIGATION.title} (menu Pengaturan Suara)")
                connected.add("Umpan balik audio di Transaksi Pembayaran, Kalkulator & Navigasi")
                if (includeUnavailableEffects) {
                    unavailable.add("50 efek suara interaktif aplikasi & dialog Pengaturan Suara")
                    unavailable.add("Kartu pengaturan suara & latar galeri di halaman Pengaturan")
                }
            }

            BuiltInFeatureModule.BACKUP_EXCEL -> {
                connected.add("Modul ${BuiltInFeatureModule.SENSITIVE_TX_PIN.title} (PIN keamanan saat restore)")
                connected.add("Data terhubung: ${data.customers.size} pelanggan, ${data.credits.size} kontrak, ${data.payments.size} mutasi")
                if (customFields.isNotEmpty()) {
                    connected.add("Modul Form Tambahan (${customFields.size} modul) saat arsip data")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Backup otomatis SD Card/foto, Backup/Restore JSON manual & Ekspor Laporan Excel")
                }
            }

            BuiltInFeatureModule.ONLINE_PORTAL -> {
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_MODE.title} & kebijakan jaringan (${data.effectiveNetworkModePolicy().labelId})")
                if (includeUnavailableEffects) {
                    unavailable.add("Tautan & sinkronisasi pengajuan kredit pelanggan online")
                }
            }

            BuiltInFeatureModule.REGION_DIVISION -> {
                connected.add("Modul ${BuiltInFeatureModule.TOP_NAVIGATION.title} & ${BuiltInFeatureModule.DAILY_REMITTANCE.title}")
                if (data.availableRegions.size > 1 || data.regionCreditCounts.isNotEmpty()) {
                    connected.add("${data.availableRegions.size} daftar wilayah & pengelompokan staff/kredit per wilayah")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Mode Bagi Data Wilayah, pemindahan wilayah & isolasi kolektor per wilayah")
                }
            }

            BuiltInFeatureModule.DAILY_REMITTANCE -> {
                connected.add("Modul ${BuiltInFeatureModule.TOP_NAVIGATION.title} & ${BuiltInFeatureModule.REGION_DIVISION.title}")
                if (data.dailyRemittances.isNotEmpty() || data.pendingRemittancesCount > 0) {
                    connected.add("${data.dailyRemittances.size} riwayat setoran harian (${data.pendingRemittancesCount} menunggu verifikasi)")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Pengajuan Setoran Harian oleh User/Kolektor & verifikasi setoran oleh Super User")
                }
            }

            BuiltInFeatureModule.DASHBOARD_PAYMENT_WIDGET -> {
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_MODE.title}, ${BuiltInFeatureModule.HUTANG_PIUTANG.title} & ${BuiltInFeatureModule.THERMAL_PRINTER.title}")
                connected.add("Menampilkan ${data.activeCreditsCount} tagihan aktif (Harian, Mingguan, Bulanan) di Beranda")
                if (includeUnavailableEffects) {
                    unavailable.add("Widget pembayaran cepat & cetak struk langsung di halaman Beranda")
                }
            }

            BuiltInFeatureModule.BAD_DEBT_REGISTRY -> {
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_MODE.title} / ${BuiltInFeatureModule.HUTANG_PIUTANG.title} (peringatan NIK form)")
                connected.add("Modul ${BuiltInFeatureModule.TOP_NAVIGATION.title}")
                if (data.totalBadDebtBadgeCount > 0) {
                    connected.add("${data.sharedBadDebtCustomers.size} daftar NIK macet & ${data.unreportedAutoOverdueMacet.size} kandidat keterlambatan")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Deteksi otomatis NIK kredit macet & pelaporan blacklist lintas toko")
                }
            }

            BuiltInFeatureModule.REPORTS_TAB -> {
                connected.add("Modul ${BuiltInFeatureModule.GENERAL_CASHFLOW.title} & ${BuiltInFeatureModule.BACKUP_EXCEL.title} (Ekspor CSV)")
                connected.add("Modul ${BuiltInFeatureModule.DAILY_REMITTANCE.title} (kartu setoran di Laporan)")
                val widgetRep = data.activeDashboardWidgetModules().filter {
                    it.second.actionTarget == ModulePackageCodec.DashboardWidgetAction.REPORTS
                }
                if (widgetRep.isNotEmpty()) {
                    connected.add("Widget Beranda: ${widgetRep.joinToString { "\"${it.first.name}\"" }}")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Tab Laporan di navigasi bawah/atas & tombol Arus Kas di Beranda")
                    unavailable.add("Ringkasan arus kas harian/bulanan, riwayat mutasi & ekspor CSV")
                }
            }

            BuiltInFeatureModule.CATALOG_TAB -> {
                connected.add("Modul ${BuiltInFeatureModule.CREDIT_MODE.title} & ${BuiltInFeatureModule.HUTANG_PIUTANG.title}")
                connected.add("Data terhubung: ${data.customers.size} pelanggan/debitur & ${data.products.size} barang/paket")
                if (includeUnavailableEffects) {
                    unavailable.add("Tab Data & Pelanggan / Debitur & Paket di navigasi bawah & menu atas")
                    unavailable.add("Penambahan, pengeditan & pencarian katalog pelanggan/barang secara langsung")
                }
            }

            BuiltInFeatureModule.GENERAL_CASHFLOW -> {
                connected.add("Modul ${BuiltInFeatureModule.REPORTS_TAB.title} (Halaman Laporan Arus Kas)")
                if (includeUnavailableEffects) {
                    unavailable.add("Tombol catat pemasukan umum & pengeluaran/modal manual di Laporan")
                }
            }

            BuiltInFeatureModule.DASHBOARD_FILTERS -> {
                connected.add("Modul ${BuiltInFeatureModule.REGION_DIVISION.title} & ${BuiltInFeatureModule.STAFF_TEAM_MANAGEMENT.title}")
                if (includeUnavailableEffects) {
                    unavailable.add("Dropdown filter Semua Wilayah & Semua Data (User/Kolektor) di Beranda")
                }
            }

            BuiltInFeatureModule.BALANCE_PRIVACY_EYE -> {
                connected.add("Banner Total Piutang Berjalan di Beranda")
                if (includeUnavailableEffects) {
                    unavailable.add("Tombol ikon mata untuk menyamarkan/menampilkan nominal saldo di Beranda")
                }
            }

            BuiltInFeatureModule.APPEARANCE_THEME -> {
                connected.add("Modul ${BuiltInFeatureModule.TOP_NAVIGATION.title} (Mode Malam & Latar Galeri)")
                if (includeUnavailableEffects) {
                    unavailable.add("Kartu Tampilan Kaca Kristal & Latar Galeri di Pengaturan")
                    unavailable.add("Saklar Mode Malam, Ganti Latar Galeri & Reset Tampilan di Menu Atas")
                }
            }

            BuiltInFeatureModule.SCREEN_PRIVACY_GUARD -> {
                connected.add("Modul ${BuiltInFeatureModule.SENSITIVE_TX_PIN.title} (Keamanan Perangkat)")
                if (includeUnavailableEffects) {
                    unavailable.add("Kontrol & proteksi Anti-Screenshot (FLAG_SECURE) seluruh layar")
                    unavailable.add("Saklar Layar Tetap Menyala di halaman Pengaturan")
                }
            }

            BuiltInFeatureModule.RECEIPT_CUSTOMIZATION -> {
                connected.add("Modul ${BuiltInFeatureModule.THERMAL_PRINTER.title} & Kwitansi Digital")
                if (receiptMods.isNotEmpty()) {
                    connected.add("${receiptMods.size} modul Template Kwitansi & WA terpasang")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Kartu Tampilan Kwitansi Digital di Pengaturan & tombol edit gaya di lembar Kwitansi")
                }
            }

            BuiltInFeatureModule.STORE_IDENTITY -> {
                connected.add("Modul ${BuiltInFeatureModule.RECEIPT_CUSTOMIZATION.title} & PDF Perjanjian Kredit")
                if (agreementMods.isNotEmpty()) {
                    connected.add("${agreementMods.size} modul Template Perjanjian terpasang")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Kartu Identitas Usaha, Logo, TTD Pihak Pertama, Saksi & Template Akad di Pengaturan")
                }
            }

            BuiltInFeatureModule.AUTO_REMINDERS -> {
                connected.add("Notifikasi Jatuh Tempo Harian & Monitor Latar Belakang Super User")
                if (data.dueReminders.isNotEmpty()) {
                    connected.add("${data.dueReminders.size} pengingat jatuh tempo aktif saat ini")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Kartu pengaturan Notifikasi & Pengingat Otomatis di halaman Pengaturan")
                }
            }

            BuiltInFeatureModule.STAFF_TEAM_MANAGEMENT -> {
                connected.add("Modul ${BuiltInFeatureModule.REGION_DIVISION.title} & ${BuiltInFeatureModule.DASHBOARD_FILTERS.title}")
                if (data.allStaffAccounts.isNotEmpty()) {
                    connected.add("${data.allStaffAccounts.size} akun User & Kolektor terdaftar")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Kartu Manajemen Akun User & Kolektor (tambah/edit/hapus akun & izin staff) di Pengaturan")
                }
            }

            BuiltInFeatureModule.SUPER_USER_CHAT -> {
                connected.add("Notifikasi Pesan Super User & Beranda Super User")
                if (data.superUserChats.isNotEmpty()) {
                    connected.add("${data.superUserChats.size} riwayat pesan obrolan Super User")
                }
                if (includeUnavailableEffects) {
                    unavailable.add("Tombol Chat, lencana belum dibaca & ruang obrolan Super User di Beranda")
                }
            }

            BuiltInFeatureModule.DEVICE_PERMISSIONS_CARD -> {
                connected.add("Banner Izin Cepat Beranda & Kartu Izin Perangkat di Pengaturan")
                if (includeUnavailableEffects) {
                    unavailable.add("Banner cek izin perangkat di Beranda & kartu Izin & Stabilitas di Pengaturan")
                }
            }

            BuiltInFeatureModule.ONLINE_ONLY_MODE,
            BuiltInFeatureModule.OFFLINE_ONLY_MODE,
            BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE -> {
                connected.add("Kebijakan Jaringan Saat Ini: ${data.effectiveNetworkModePolicy().labelId}")
                connected.add("Modul ${BuiltInFeatureModule.ONLINE_PORTAL.title} & Sinkronisasi Cloud Real-Time")
                if (includeUnavailableEffects && feature == BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE) {
                    unavailable.add("Kebebasan operator beralih antara mode online dan offline (akan mengikuti aturan jaringan lain)")
                }
            }
        }
    }

    private fun countOtherFeatureRules(
        feature: BuiltInFeatureModule,
        excludedRuleKey: String,
        data: LedgerWorkspaceData
    ): Int {
        val keys = mutableSetOf<String>()
        data.catalogModules.forEach { cat ->
            val key = cat.moduleKey.ifBlank { cat.id }
            if (key == excludedRuleKey || cat.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE) return@forEach
            val toggle = ModulePackageCodec.parsePackageJson(cat.packageJson).getOrNull()?.payload
                as? ModulePackageCodec.ModulePayload.FeatureToggle
            if (toggle?.feature == feature) keys.add(key)
        }
        data.installedModules.forEach { inst ->
            val key = inst.moduleKey.ifBlank { inst.id }
            if (key == excludedRuleKey || inst.categoryEnum() != AppModuleCategory.FEATURE_TOGGLE) return@forEach
            val toggle = ModulePackageCodec.parsePackageJson(inst.packageJson).getOrNull()?.payload
                as? ModulePackageCodec.ModulePayload.FeatureToggle
            if (toggle?.feature == feature) keys.add(key)
        }
        return keys.size
    }

    private fun simulateBuiltInEnabledAfterRuleRemoval(
        feature: BuiltInFeatureModule,
        removedRuleKey: String,
        target: ModuleTargetSpec,
        data: LedgerWorkspaceData
    ): Boolean {
        val remainingInstalled = data.installedModules.filterNot {
            it.id == removedRuleKey || it.moduleKey == removedRuleKey
        }
        val remainingCatalog = data.catalogModules.filterNot {
            it.id == removedRuleKey || it.moduleKey == removedRuleKey
        }
        val previewRole = target.roles.firstOrNull()?.let { r ->
            WorkspaceRole.entries.firstOrNull { it.name == r }
        } ?: WorkspaceRole.SUPER_USER
        val firstAcct = target.accountKeys.firstOrNull().orEmpty()
        val ids = if (firstAcct.isNotBlank()) {
            setOf(firstAcct.lowercase(), firstAcct.lowercase().removePrefix("@"))
        } else {
            emptySet()
        }
        return when (feature) {
            BuiltInFeatureModule.ONLINE_ONLY_MODE ->
                com.bukukredit.bukukredit.ui.resolveEffectiveNetworkModePolicy(
                    forRole = previewRole,
                    forIdentifiers = ids,
                    installedModules = remainingInstalled,
                    catalogModules = remainingCatalog
                ) == com.bukukredit.bukukredit.data.model.NetworkModePolicy.ONLINE_ONLY
            BuiltInFeatureModule.OFFLINE_ONLY_MODE ->
                com.bukukredit.bukukredit.ui.resolveEffectiveNetworkModePolicy(
                    forRole = previewRole,
                    forIdentifiers = ids,
                    installedModules = remainingInstalled,
                    catalogModules = remainingCatalog
                ) == com.bukukredit.bukukredit.data.model.NetworkModePolicy.OFFLINE_ONLY
            BuiltInFeatureModule.ONLINE_AND_OFFLINE_MODE ->
                com.bukukredit.bukukredit.ui.resolveEffectiveNetworkModePolicy(
                    forRole = previewRole,
                    forIdentifiers = ids,
                    installedModules = remainingInstalled,
                    catalogModules = remainingCatalog
                ) == com.bukukredit.bukukredit.data.model.NetworkModePolicy.ONLINE_AND_OFFLINE
            else -> com.bukukredit.bukukredit.ui.resolveFeatureRuleWinner(
                feature = feature,
                forRole = previewRole,
                forIdentifiers = ids,
                installedModules = remainingInstalled,
                catalogModules = remainingCatalog
            ).enabled
        }
    }
}
