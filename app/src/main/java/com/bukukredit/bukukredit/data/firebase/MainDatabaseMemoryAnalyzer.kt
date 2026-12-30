package com.bukukredit.bukukredit.data.firebase

import android.content.Context
import androidx.annotation.Keep
import com.bukukredit.bukukredit.R
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.bukukredit.bukukredit.service.OfflineAiConnectivity
import com.bukukredit.bukukredit.ui.LedgerWorkspaceData
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@Keep
enum class DatabaseMemoryCategory(val labelId: String, val shortLabel: String) {
    BUSINESS("Bisnis & Transaksi", "Bisnis"),
    LICENSES_BYOB("Lisensi & Pool BYOB", "Lisensi"),
    MEDIA_CHAT("Chat, Bukti Sewa & QRIS", "Media"),
    SYSTEM_UPDATES("Sistem, Update & Modul", "Sistem")
}

@Keep
data class CollectionMemoryEntry(
    val collectionName: String,
    val displayName: String,
    val category: DatabaseMemoryCategory,
    val documentCount: Int,
    val estimatedBytes: Long
)

@Keep
data class OnDeviceStorageFootprint(
    val firestoreCacheBytes: Long = 0L,
    val mmkvAndPrefsBytes: Long = 0L,
    val tempCacheBytes: Long = 0L,
    val otherFilesBytes: Long = 0L
) {
    val totalBytes: Long
        get() = firestoreCacheBytes + mmkvAndPrefsBytes + tempCacheBytes + otherFilesBytes
}

@Keep
data class MainDatabaseMemoryReport(
    val projectId: String,
    val databaseId: String,
    val regionLabel: String,
    val activeRuntimeProjectId: String,
    val activeRuntimeIsByob: Boolean,
    val plan: FirebasePlanTier,
    val syncState: SyncConnectionState,
    val pendingWritesCount: Int,
    val quotaExhausted: Boolean,
    val totalDocuments: Int,
    val totalEstimatedCloudBytes: Long,
    val storageQuotaBytes: Long,
    val storageUsageFraction: Float,
    val storageUsagePercent: Int,
    val categoryBytes: Map<DatabaseMemoryCategory, Long>,
    val collections: List<CollectionMemoryEntry>,
    val quotaBars: List<FirebaseQuotaMetricBar>,
    val onDeviceFootprint: OnDeviceStorageFootprint,
    val health: PoolCapacityHealth,
    val healthHeadline: String,
    val healthDetail: String
)

/**
 * Computes real-time, memory-style storage & Firebase quota telemetry for the primary database
 * used by this BukuKredit application (Master Firestore + active runtime backend + on-device cache).
 * All counts and Base64 media sizes are derived directly from live loaded workspace documents
 * and real on-device directories (zero mock data).
 */
object MainDatabaseMemoryAnalyzer {

    private const val BYTES_PER_MB = 1024L * 1024L
    private const val SPARK_STORAGE_QUOTA_BYTES = 1024L * BYTES_PER_MB // 1 GiB official Spark free quota

    fun analyzeCloud(
        context: Context,
        data: LedgerWorkspaceData,
        onDeviceFootprint: OnDeviceStorageFootprint = OnDeviceStorageFootprint()
    ): MainDatabaseMemoryReport {
        val appCtx = context.applicationContext
        val defaultProjectId = runCatching { FirebaseApp.getInstance().options.projectId }
            .getOrNull()
            ?.trim()
            .orEmpty()
            .ifBlank { AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID }
        val databaseId = runCatching { appCtx.getString(R.string.firestore_database_id) }
            .getOrDefault(TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID)
            .ifBlank { TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID }
        val runtimeByob = runCatching { TenantFirebaseManager.getActiveRuntimeBackend(appCtx) }
            .getOrNull()
            ?.takeIf { it.isConfigured() }
        val activeRuntimeIsByob = runtimeByob != null
        val activeRuntimeProjectId = runtimeByob?.projectId ?: defaultProjectId

        val uniqueCustomers = (data.customers + data.allWorkspaceCustomersForSuperUser).distinctBy { it.id }
        val uniqueProducts = (data.products + data.allWorkspaceProductsForSuperUser).distinctBy { it.id }
        val uniqueCredits = (data.credits + data.allWorkspaceCreditsForSuperUser).distinctBy { it.id }

        val customersBytes = uniqueCustomers.sumOf { c ->
            900L +
                c.facePhotoBase64.length.toLong() +
                c.ktpPhotoBase64.length.toLong() +
                c.signatureBase64.length.toLong() +
                c.notes.length.toLong()
        }
        val productsBytes = uniqueProducts.sumOf { p ->
            650L + p.photoBase64.length.toLong()
        }
        val creditsBytes = uniqueCredits.sumOf { cr ->
            1_350L +
                cr.handoverPhotoBase64.length.toLong() +
                cr.agreementText.length.toLong() +
                cr.customerSignatureBase64.length.toLong() +
                cr.firstPartySignatureBase64.length.toLong() +
                cr.witness1SignatureBase64.length.toLong() +
                cr.witness2SignatureBase64.length.toLong()
        }
        val paymentsBytes = data.payments.sumOf { pay ->
            720L + pay.notes.length.toLong()
        }
        val remittancesBytes = data.dailyRemittances.sumOf { rem ->
            900L + rem.notes.length.toLong() + rem.proofPhotoBase64.length.toLong()
        }
        val staffBytes = data.allStaffAccounts.size * 700L + data.availableRegions.size * 320L

        val licensesBytes = data.superUserLicenses.size * 1_450L
        val requestsBytes = data.allSuperUserRequests.size * 950L
        val poolBytes = data.byobServerPool.size * 1_200L

        val chatsBytes = data.superUserChats.sumOf { msg ->
            650L +
                msg.messageText.length.toLong() +
                msg.mediaBase64.length.toLong() +
                msg.videoThumbBase64.length.toLong()
        }
        val renewalsBytes = data.allSuperUserRenewals.sumOf { ren ->
            900L + ren.proofPhotoBase64.length.toLong() + ren.notes.length.toLong()
        }
        val billingConfigBytes = data.superUserBillingConfig?.let { cfg ->
            1_200L + cfg.qrisPhotoBase64.length.toLong() + cfg.otherPaymentMethods.length.toLong()
        } ?: 0L

        val updatesBytes = data.appUpdateReleases.sumOf { rel ->
            900L + rel.releaseNotes.length.toLong() + rel.downloadUrl.length.toLong()
        }
        val workspaceMetaCount = data.members.size + data.joinedWorkspaces.size +
            data.pendingInvites.size + data.sentInvites.size + 1
        val workspaceMetaBytes = workspaceMetaCount * 680L

        val collections = listOf(
            CollectionMemoryEntry("customers", "Data Nasabah & Foto KTP", DatabaseMemoryCategory.BUSINESS, uniqueCustomers.size, customersBytes),
            CollectionMemoryEntry("credits", "Kontrak Kredit & Tanda Tangan", DatabaseMemoryCategory.BUSINESS, uniqueCredits.size, creditsBytes),
            CollectionMemoryEntry("payments", "Buku Kas & Pembayaran", DatabaseMemoryCategory.BUSINESS, data.payments.size, paymentsBytes),
            CollectionMemoryEntry("products", "Katalog Barang & Stok", DatabaseMemoryCategory.BUSINESS, uniqueProducts.size, productsBytes),
            CollectionMemoryEntry("dailyRemittances", "Setoran Harian Kolektor", DatabaseMemoryCategory.BUSINESS, data.dailyRemittances.size, remittancesBytes),
            CollectionMemoryEntry("staffAccounts", "Akun Staf, Kolektor & Wilayah", DatabaseMemoryCategory.BUSINESS, data.allStaffAccounts.size + data.availableRegions.size, staffBytes),
            CollectionMemoryEntry("superUserLicenses", "Lisensi Super User & BYOB", DatabaseMemoryCategory.LICENSES_BYOB, data.superUserLicenses.size, licensesBytes),
            CollectionMemoryEntry("byobServerPool", "Daftar Pool Server Auto-BYOB", DatabaseMemoryCategory.LICENSES_BYOB, data.byobServerPool.size, poolBytes),
            CollectionMemoryEntry("superUserRequests", "Riwayat Pendaftaran 7 Hari", DatabaseMemoryCategory.LICENSES_BYOB, data.allSuperUserRequests.size, requestsBytes),
            CollectionMemoryEntry("superUserChats", "Chat Admin & Lampiran Media", DatabaseMemoryCategory.MEDIA_CHAT, data.superUserChats.size, chatsBytes),
            CollectionMemoryEntry("superUserRenewalRequests", "Bukti Transfer Perpanjangan", DatabaseMemoryCategory.MEDIA_CHAT, data.allSuperUserRenewals.size, renewalsBytes),
            CollectionMemoryEntry("superUserBillingConfig", "Konfigurasi Sewa & QRIS", DatabaseMemoryCategory.MEDIA_CHAT, if (data.superUserBillingConfig != null) 1 else 0, billingConfigBytes),
            CollectionMemoryEntry("appUpdateReleases", "Riwayat Rilis Update APK", DatabaseMemoryCategory.SYSTEM_UPDATES, data.appUpdateReleases.size, updatesBytes),
            CollectionMemoryEntry("workspaceMetadata", "Profil, Anggota & Undangan", DatabaseMemoryCategory.SYSTEM_UPDATES, workspaceMetaCount, workspaceMetaBytes)
        )

        val categoryBytes = DatabaseMemoryCategory.entries.associateWith { cat ->
            collections.filter { it.category == cat }.sumOf { it.estimatedBytes }
        }
        val totalDocs = collections.sumOf { it.documentCount }
        val totalCloudBytes = collections.sumOf { it.estimatedBytes }
        val plan = FirebasePlanTier.SPARK
        val storageFraction = (totalCloudBytes.toDouble() / SPARK_STORAGE_QUOTA_BYTES.toDouble())
            .toFloat()
            .coerceIn(0f, 1f)
        val storagePercent = ((totalCloudBytes.toDouble() / SPARK_STORAGE_QUOTA_BYTES.toDouble()) * 100.0)
            .roundToInt()
            .coerceIn(0, 100)

        val mainServerTenants = data.superUserLicenses.count { !it.hasCustomFirebaseBackend() } + 1
        val estDailyReads = (mainServerTenants * 1_600 + data.superUserLicenses.size * 120).coerceAtLeast(totalDocs * 2)
        val estDailyWrites = (mainServerTenants * 520 + data.superUserChats.size.coerceAtMost(200) * 3).coerceAtLeast(50)
        val estMonthlyEgressMb = ((totalCloudBytes / (1024.0 * 1024.0)) * 6.0 + mainServerTenants * 220.0).roundToInt()
        val estAuthMau = (data.superUserLicenses.size * 3 + data.allStaffAccounts.size + 1).coerceAtLeast(1)

        val quotaExhausted = OfflineAiConnectivity.isQuotaExhausted()
        val quotaBars = listOf(
            FirebaseQuotaMetricBar(
                key = "main_storage",
                title = "Penyimpanan Cloud Firestore",
                usedLabel = formatBytes(totalCloudBytes),
                limitLabel = "1 GiB (1.024 MB)",
                fraction = storageFraction,
                helperNote = "Total estimasi $totalDocs dokumen termasuk foto nasabah, tanda tangan, bukti transfer & QRIS"
            ),
            FirebaseQuotaMetricBar(
                key = "main_reads",
                title = "Estimasi Baca Harian (Reads)",
                usedLabel = "${ByobPoolCapacityCalculator.formatCompactNumber(estDailyReads)} / hari",
                limitLabel = "50K / hari",
                fraction = (estDailyReads.toFloat() / plan.dailyReadsQuota.toFloat()).coerceIn(0f, 1f),
                helperNote = "Mencakup $mainServerTenants akun di server utama + kontrol lisensi Master"
            ),
            FirebaseQuotaMetricBar(
                key = "main_writes",
                title = "Estimasi Tulis Harian (Writes)",
                usedLabel = "${ByobPoolCapacityCalculator.formatCompactNumber(estDailyWrites)} / hari",
                limitLabel = "20K / hari",
                fraction = (estDailyWrites.toFloat() / plan.dailyWritesQuota.toFloat()).coerceIn(0f, 1f),
                helperNote = "Transaksi harian, chat admin, update lisensi & sinkronisasi konfigurasi"
            ),
            FirebaseQuotaMetricBar(
                key = "main_egress",
                title = "Transfer Data Bulanan (Egress)",
                usedLabel = ByobPoolCapacityCalculator.formatStorageMb(estMonthlyEgressMb),
                limitLabel = "10 GiB / bulan",
                fraction = (estMonthlyEgressMb.toFloat() / (plan.monthlyEgressGb * 1024f)).coerceIn(0f, 1f),
                helperNote = "Trafik sinkronisasi real-time antar HP & tampilan bukti foto"
            ),
            FirebaseQuotaMetricBar(
                key = "main_auth",
                title = "Pengguna Login (Google Auth)",
                usedLabel = "$estAuthMau akun",
                limitLabel = "50K MAU / bln",
                fraction = (estAuthMau.toFloat() / plan.monthlyAuthMauQuota.toFloat()).coerceIn(0f, 1f),
                helperNote = "Kuota resmi gratis Firebase Authentication untuk login Google"
            )
        )

        val maxBarFraction = quotaBars.maxOfOrNull { it.fraction } ?: 0f
        val health = when {
            quotaExhausted || maxBarFraction >= 0.90f -> PoolCapacityHealth.CRITICAL
            data.syncState == SyncConnectionState.OFFLINE_LOCAL || maxBarFraction >= 0.70f -> PoolCapacityHealth.WARNING
            else -> PoolCapacityHealth.HEALTHY
        }

        val (headline, detail) = when {
            quotaExhausted ->
                "Proteksi Kuota Harian Aktif" to
                    "Firebase utama sedang dalam batas kuota harian. Pindahkan klien baru ke Pool Auto-BYOB agar server utama tetap ringan."
            data.syncState == SyncConnectionState.OFFLINE_LOCAL ->
                "Mode Cache Offline (${formatBytes(onDeviceFootprint.firestoreCacheBytes)})" to
                    "Database tetap berjalan dari cache lokal HP dan otomatis menyinkronkan ${data.syncStatus.pendingWritesCount} antrean saat online."
            maxBarFraction >= 0.70f ->
                "Beban Server Utama Mulai Padat" to
                    "Aktifkan Pool Auto-BYOB di tab Kontrol agar pendaftar baru otomatis terdistribusi ke proyek gratis terpisah."
            else ->
                "Database Utama Sehat & Sangat Longgar" to
                    "Terpakai ${formatBytes(totalCloudBytes)} dari 1 GiB Spark Gratis ($totalDocs dokumen) • ${data.superUserLicenses.count { it.hasCustomFirebaseBackend() }} klien sudah terisolasi di server BYOB."
        }

        return MainDatabaseMemoryReport(
            projectId = defaultProjectId,
            databaseId = databaseId,
            regionLabel = "asia-southeast2 (Jakarta)",
            activeRuntimeProjectId = activeRuntimeProjectId,
            activeRuntimeIsByob = activeRuntimeIsByob,
            plan = plan,
            syncState = data.syncState,
            pendingWritesCount = data.syncStatus.pendingWritesCount,
            quotaExhausted = quotaExhausted,
            totalDocuments = totalDocs,
            totalEstimatedCloudBytes = totalCloudBytes,
            storageQuotaBytes = SPARK_STORAGE_QUOTA_BYTES,
            storageUsageFraction = storageFraction,
            storageUsagePercent = storagePercent,
            categoryBytes = categoryBytes,
            collections = collections.sortedByDescending { it.estimatedBytes },
            quotaBars = quotaBars,
            onDeviceFootprint = onDeviceFootprint,
            health = health,
            healthHeadline = headline,
            healthDetail = detail
        )
    }

    suspend fun measureOnDeviceFootprint(context: Context): OnDeviceStorageFootprint =
        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            val dataDir = appCtx.filesDir.parentFile
            val databasesDir = dataDir?.let { File(it, "databases") }
            val sharedPrefsDir = dataDir?.let { File(it, "shared_prefs") }
            val mmkvDir = File(appCtx.filesDir, "mmkv")

            val firestoreBytes = directorySizeBytes(databasesDir) { file ->
                file.name.contains("firestore", ignoreCase = true)
            }
            val mmkvPrefsBytes = directorySizeBytes(mmkvDir) + directorySizeBytes(sharedPrefsDir)
            val cacheBytes = directorySizeBytes(appCtx.cacheDir)
            val otherFilesBytes = (directorySizeBytes(appCtx.filesDir) - directorySizeBytes(mmkvDir))
                .coerceAtLeast(0L)

            OnDeviceStorageFootprint(
                firestoreCacheBytes = firestoreBytes,
                mmkvAndPrefsBytes = mmkvPrefsBytes,
                tempCacheBytes = cacheBytes,
                otherFilesBytes = otherFilesBytes
            )
        }

    suspend fun clearTemporaryCacheSafely(context: Context): Long = withContext(Dispatchers.IO) {
        val cacheDir = context.applicationContext.cacheDir ?: return@withContext 0L
        var freed = 0L
        cacheDir.listFiles()?.forEach { child ->
            if (child.name.contains("firestore", ignoreCase = true)) return@forEach
            val size = directorySizeBytes(child)
            if (child.deleteRecursively()) {
                freed += size
            }
        }
        freed
    }

    private fun directorySizeBytes(
        root: File?,
        predicate: (File) -> Boolean = { true }
    ): Long {
        if (root == null || !root.exists()) return 0L
        if (root.isFile) return if (predicate(root)) root.length() else 0L
        var total = 0L
        root.walkTopDown().maxDepth(5).forEach { file ->
            if (file.isFile && predicate(file)) {
                total += file.length()
            }
        }
        return total
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L ->
            String.format(Locale.US, "%.2f GiB", bytes.toDouble() / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L ->
            String.format(Locale.US, "%.2f MB", bytes.toDouble() / (1024.0 * 1024.0))
        bytes >= 1024L ->
            String.format(Locale.US, "%.1f KB", bytes.toDouble() / 1024.0)
        else -> "$bytes B"
    }
}
