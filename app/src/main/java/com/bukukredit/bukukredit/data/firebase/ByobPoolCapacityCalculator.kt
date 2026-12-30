package com.bukukredit.bukukredit.data.firebase

import com.bukukredit.bukukredit.data.model.ByobPoolServer
import com.bukukredit.bukukredit.data.model.SuperUserLicense
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Official Firebase plan specifications (Spark Free vs Blaze Pay-as-you-go) translated into
 * clear, memory-style capacity metrics for Master Super User monitoring.
 */
enum class FirebasePlanTier(
    val code: String,
    val displayName: String,
    val badgeLabel: String,
    val priceLabel: String,
    val storageQuotaMb: Int,
    val dailyReadsQuota: Int,
    val dailyWritesQuota: Int,
    val dailyDeletesQuota: Int,
    val monthlyEgressGb: Int,
    val monthlyAuthMauQuota: Int,
    val recommendedMaxTenants: Int,
    val shortSummary: String
) {
    SPARK(
        code = ByobPoolServer.PLAN_SPARK,
        displayName = "Firebase Spark (Gratis)",
        badgeLabel = "SPARK GRATIS",
        priceLabel = "Rp 0 / bulan",
        storageQuotaMb = 1024,          // 1 GiB free Firestore storage
        dailyReadsQuota = 50_000,       // 50,000 document reads/day
        dailyWritesQuota = 20_000,      // 20,000 document writes/day
        dailyDeletesQuota = 20_000,     // 20,000 document deletes/day
        monthlyEgressGb = 10,           // 10 GiB network egress/month
        monthlyAuthMauQuota = 50_000,   // 50,000 Monthly Active Users (Google Sign-In)
        recommendedMaxTenants = ByobPoolServer.DEFAULT_SPARK_MAX_TENANTS,
        shortSummary = "Paket gratis resmi Firebase: 1 GiB penyimpanan, 50.000 baca/hari, 20.000 tulis/hari, 10 GiB transfer/bulan, dan 50.000 akun login/bulan. Aman untuk ±25 toko aktif per proyek sebelum otomatis pindah ke Pool berikutnya."
    ),
    BLAZE(
        code = ByobPoolServer.PLAN_BLAZE,
        displayName = "Firebase Blaze (Fleksibel)",
        badgeLabel = "BLAZE PRO",
        priceLabel = "Gratis s.d. kuota Spark, lalu bayar sesuai pakai",
        storageQuotaMb = 10_240,        // 10 GiB comfortable visual ceiling (pay-as-you-go beyond 1 GiB free)
        dailyReadsQuota = 500_000,      // 500K reads/day visual ceiling (50K/day free included)
        dailyWritesQuota = 200_000,     // 200K writes/day visual ceiling (20K/day free included)
        dailyDeletesQuota = 200_000,
        monthlyEgressGb = 100,          // 100 GiB/month visual ceiling (10 GiB/month free included)
        monthlyAuthMauQuota = 50_000,   // 50,000 free MAU/month included
        recommendedMaxTenants = ByobPoolServer.DEFAULT_BLAZE_MAX_TENANTS,
        shortSummary = "Tetap mendapat seluruh kuota gratis harian Spark (1 GiB, 50K baca/hari, 20K tulis/hari), lalu otomatis lanjut tanpa berhenti jika pemakaian melebihi batas gratis."
    );

    companion object {
        fun fromRaw(raw: String?): FirebasePlanTier =
            if (raw?.trim().equals(BLAZE.code, ignoreCase = true)) BLAZE else SPARK
    }
}

enum class PoolServerAllocationStatus(val labelId: String) {
    ACTIVE_RECEIVING("Menerima Baru"),
    STANDBY_NEXT("Cadangan Siaga"),
    FULL_OVERFLOWED("Penuh • Auto-Pindah"),
    PAUSED("Dijeda")
}

enum class PoolCapacityHealth {
    HEALTHY,
    WARNING,
    CRITICAL,
    EMPTY
}

data class FirebaseQuotaMetricBar(
    val key: String,
    val title: String,
    val usedLabel: String,
    val limitLabel: String,
    val fraction: Float,
    val helperNote: String
)

data class PoolServerCapacitySnapshot(
    val server: ByobPoolServer,
    val plan: FirebasePlanTier,
    val priorityOrder: Int,
    val assignedTenants: Int,
    val storedAssignedTenants: Int,
    val maxTenants: Int,
    val remainingSlots: Int,
    val slotUsageFraction: Float,
    val slotUsagePercent: Int,
    val status: PoolServerAllocationStatus,
    val health: PoolCapacityHealth,
    val estimatedStorageMb: Int,
    val estimatedDailyReads: Int,
    val estimatedDailyWrites: Int,
    val estimatedDailyDeletes: Int,
    val estimatedMonthlyEgressGb: Float,
    val estimatedTotalUsersWithStaff: Int,
    val quotaBars: List<FirebaseQuotaMetricBar>,
    val assignedTenantEmails: List<String>,
    val needsCloudCountReconcile: Boolean
)

data class OverallPoolMemorySummary(
    val snapshots: List<PoolServerCapacitySnapshot>,
    val totalPoolServers: Int,
    val activePoolServers: Int,
    val fullPoolServers: Int,
    val standbyPoolServers: Int,
    val pausedPoolServers: Int,
    val totalAssignedTenants: Int,
    val totalMaxTenants: Int,
    val totalRemainingSlots: Int,
    val overallUsageFraction: Float,
    val overallUsagePercent: Int,
    val totalEstimatedStorageMb: Int,
    val totalStorageQuotaMb: Int,
    val totalEstimatedDailyReads: Int,
    val totalDailyReadsQuota: Int,
    val totalEstimatedDailyWrites: Int,
    val totalDailyWritesQuota: Int,
    val health: PoolCapacityHealth,
    val nextAutoAssignSnapshot: PoolServerCapacitySnapshot?,
    val allActivePoolsFull: Boolean,
    val routingHeadline: String,
    val routingDetail: String
)

/**
 * Calculates real-time memory-style capacity indicators and sequential auto-overflow status across
 * all Auto-BYOB Pool Servers using official Firebase Spark / Blaze plan quotas.
 */
object ByobPoolCapacityCalculator {

    // Conservative per-active-tenant BukuKredit workload estimates (Super User + ~3 Staff/Kolektor)
    const val ESTIMATED_STORAGE_MB_PER_TENANT = 35
    const val ESTIMATED_DAILY_READS_PER_TENANT = 1_800
    const val ESTIMATED_DAILY_WRITES_PER_TENANT = 650
    const val ESTIMATED_DAILY_DELETES_PER_TENANT = 80
    const val ESTIMATED_MONTHLY_EGRESS_GB_PER_TENANT = 0.32f
    const val ESTIMATED_ACCOUNTS_PER_TENANT = 4

    fun analyze(
        poolServers: List<ByobPoolServer>,
        licenses: List<SuperUserLicense> = emptyList(),
        useLicensesAsAuthoritativeCount: Boolean = true
    ): OverallPoolMemorySummary {
        val sortedServers = ByobPoolServer.sortByFillPriority(poolServers)
        val emailsByProjectId = mutableMapOf<String, MutableList<String>>()
        licenses.forEach { lic ->
            if (lic.firebaseBackendEnabled && lic.firebaseProjectId.isNotBlank()) {
                val key = lic.firebaseProjectId.trim().lowercase(Locale.US)
                emailsByProjectId.getOrPut(key) { mutableListOf() }.add(lic.email.trim().lowercase(Locale.US))
            }
        }

        val liveCountsByProjectId: Map<String, Int> = if (useLicensesAsAuthoritativeCount) {
            sortedServers.associate { server ->
                val key = server.firebaseProjectId.trim().lowercase(Locale.US)
                key to (emailsByProjectId[key]?.size ?: 0)
            }
        } else {
            sortedServers.associate { server ->
                val key = server.firebaseProjectId.trim().lowercase(Locale.US)
                key to server.assignedTenantsCount.coerceAtLeast(0)
            }
        }

        val chosenNextServer = ByobPoolServer.pickNextAvailable(sortedServers, liveCountsByProjectId)
        val chosenNextProjectId = chosenNextServer?.firebaseProjectId?.trim()?.lowercase(Locale.US)

        val snapshots = sortedServers.mapIndexed { idx, server ->
            val key = server.firebaseProjectId.trim().lowercase(Locale.US)
            val plan = FirebasePlanTier.fromRaw(server.effectivePlanCode())
            val maxCap = server.effectiveMaxTenants()
            val assignedEmails = emailsByProjectId[key]?.sorted().orEmpty()
            val liveCount = if (useLicensesAsAuthoritativeCount) {
                assignedEmails.size
            } else {
                server.assignedTenantsCount.coerceAtLeast(0)
            }
            val remaining = (maxCap - liveCount).coerceAtLeast(0)
            val fraction = (liveCount.toFloat() / maxCap.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1.5f)
            val percent = ((liveCount.toFloat() / maxCap.toFloat().coerceAtLeast(1f)) * 100f)
                .roundToInt()
                .coerceAtLeast(0)
            val isFull = liveCount >= maxCap

            val status = when {
                !server.isReadyForAutoAssign() -> PoolServerAllocationStatus.PAUSED
                isFull -> PoolServerAllocationStatus.FULL_OVERFLOWED
                key == chosenNextProjectId -> PoolServerAllocationStatus.ACTIVE_RECEIVING
                else -> PoolServerAllocationStatus.STANDBY_NEXT
            }

            val health = when {
                !server.isReadyForAutoAssign() -> PoolCapacityHealth.EMPTY
                percent >= 95 || isFull -> PoolCapacityHealth.CRITICAL
                percent >= 75 -> PoolCapacityHealth.WARNING
                else -> PoolCapacityHealth.HEALTHY
            }

            val estStorageMb = liveCount * ESTIMATED_STORAGE_MB_PER_TENANT
            val estReads = liveCount * ESTIMATED_DAILY_READS_PER_TENANT
            val estWrites = liveCount * ESTIMATED_DAILY_WRITES_PER_TENANT
            val estDeletes = liveCount * ESTIMATED_DAILY_DELETES_PER_TENANT
            val estEgressGb = liveCount * ESTIMATED_MONTHLY_EGRESS_GB_PER_TENANT
            val estTotalUsers = liveCount * ESTIMATED_ACCOUNTS_PER_TENANT

            val quotaBars = listOf(
                FirebaseQuotaMetricBar(
                    key = "storage",
                    title = "Penyimpanan Database (Firestore)",
                    usedLabel = formatStorageMb(estStorageMb),
                    limitLabel = formatStorageMb(plan.storageQuotaMb),
                    fraction = (estStorageMb.toFloat() / plan.storageQuotaMb.toFloat()).coerceIn(0f, 1f),
                    helperNote = if (plan == FirebasePlanTier.SPARK) {
                        "Kuota resmi Spark Gratis 1 GiB (~35 MB/toko aktif)"
                    } else {
                        "Gratis 1 GiB pertama, lalu fleksibel di paket Blaze"
                    }
                ),
                FirebaseQuotaMetricBar(
                    key = "reads",
                    title = "Baca Data Harian (Reads)",
                    usedLabel = "${formatCompactNumber(estReads)} / hari",
                    limitLabel = "${formatCompactNumber(plan.dailyReadsQuota)} / hari",
                    fraction = (estReads.toFloat() / plan.dailyReadsQuota.toFloat()).coerceIn(0f, 1f),
                    helperNote = if (plan == FirebasePlanTier.SPARK) {
                        "Batas resmi Spark 50.000 baca/hari (reset tiap hari)"
                    } else {
                        "Gratis 50.000 baca/hari pertama, lalu otomatis lanjut"
                    }
                ),
                FirebaseQuotaMetricBar(
                    key = "writes",
                    title = "Tulis Data Harian (Writes)",
                    usedLabel = "${formatCompactNumber(estWrites)} / hari",
                    limitLabel = "${formatCompactNumber(plan.dailyWritesQuota)} / hari",
                    fraction = (estWrites.toFloat() / plan.dailyWritesQuota.toFloat()).coerceIn(0f, 1f),
                    helperNote = if (plan == FirebasePlanTier.SPARK) {
                        "Batas resmi Spark 20.000 tulis & 20.000 hapus/hari"
                    } else {
                        "Gratis 20.000 tulis/hari pertama, lalu otomatis lanjut"
                    }
                ),
                FirebaseQuotaMetricBar(
                    key = "egress_auth",
                    title = "Transfer Bulanan & Akun Login",
                    usedLabel = String.format(Locale.US, "%.1f GiB • ~%d akun", estEgressGb, estTotalUsers),
                    limitLabel = "${plan.monthlyEgressGb} GiB • 50K MAU",
                    fraction = (estEgressGb / plan.monthlyEgressGb.toFloat()).coerceIn(0f, 1f),
                    helperNote = "Termasuk Super User + Staff/Kolektor (Auth gratis 50.000 MAU/bulan)"
                )
            )

            PoolServerCapacitySnapshot(
                server = server,
                plan = plan,
                priorityOrder = server.effectivePriorityOrder(),
                assignedTenants = liveCount,
                storedAssignedTenants = server.assignedTenantsCount,
                maxTenants = maxCap,
                remainingSlots = remaining,
                slotUsageFraction = fraction.coerceIn(0f, 1f),
                slotUsagePercent = percent,
                status = status,
                health = health,
                estimatedStorageMb = estStorageMb,
                estimatedDailyReads = estReads,
                estimatedDailyWrites = estWrites,
                estimatedDailyDeletes = estDeletes,
                estimatedMonthlyEgressGb = estEgressGb,
                estimatedTotalUsersWithStaff = estTotalUsers,
                quotaBars = quotaBars,
                assignedTenantEmails = assignedEmails,
                needsCloudCountReconcile = useLicensesAsAuthoritativeCount &&
                    liveCount != server.assignedTenantsCount
            )
        }

        val activeSnapshots = snapshots.filter { it.status != PoolServerAllocationStatus.PAUSED }
        val fullCount = activeSnapshots.count { it.status == PoolServerAllocationStatus.FULL_OVERFLOWED }
        val standbyCount = activeSnapshots.count { it.status == PoolServerAllocationStatus.STANDBY_NEXT }
        val pausedCount = snapshots.count { it.status == PoolServerAllocationStatus.PAUSED }

        val totalAssigned = activeSnapshots.sumOf { it.assignedTenants }
        val totalMax = activeSnapshots.sumOf { it.maxTenants }
        val totalRemaining = activeSnapshots.sumOf { it.remainingSlots }
        val overallFraction = if (totalMax > 0) {
            (totalAssigned.toFloat() / totalMax.toFloat()).coerceIn(0f, 1f)
        } else 0f
        val overallPercent = if (totalMax > 0) {
            ((totalAssigned.toFloat() / totalMax.toFloat()) * 100f).roundToInt()
        } else 0

        val nextSnap = snapshots.firstOrNull { it.status == PoolServerAllocationStatus.ACTIVE_RECEIVING }
            ?: snapshots.firstOrNull {
                it.server.firebaseProjectId.trim().lowercase(Locale.US) == chosenNextProjectId
            }
        val allActiveFull = activeSnapshots.isNotEmpty() && activeSnapshots.all { it.remainingSlots <= 0 }

        val overallHealth = when {
            activeSnapshots.isEmpty() -> PoolCapacityHealth.EMPTY
            allActiveFull || overallPercent >= 95 -> PoolCapacityHealth.CRITICAL
            overallPercent >= 75 || totalRemaining <= 5 -> PoolCapacityHealth.WARNING
            else -> PoolCapacityHealth.HEALTHY
        }

        val (routingHeadline, routingDetail) = when {
            activeSnapshots.isEmpty() -> {
                "Belum Ada Server Pool Aktif" to
                    "Tambahkan minimal 1 proyek Firebase di bawah agar pelanggan baru tinggal install & login tanpa setting database."
            }
            allActiveFull -> {
                val fallbackName = nextSnap?.server?.firebaseBackendLabel?.ifBlank { nextSnap.server.firebaseProjectId } ?: "-"
                "Semua Pool Penuh ($totalAssigned/$totalMax Toko)!" to
                    "Segera klik \"Tambah Server Pool\" agar pendaftar baru otomatis pindah ke proyek gratis baru. Sementara diarahkan ke $fallbackName."
            }
            else -> {
                val target = nextSnap!!
                val targetLabel = target.server.firebaseBackendLabel.ifBlank { target.server.firebaseProjectId }
                val overflowNote = if (fullCount > 0) {
                    "$fullCount Pool sebelumnya penuh & dilewati otomatis. "
                } else ""
                val standbyNote = if (standbyCount > 0) {
                    " ($standbyCount Pool cadangan siap menampung saat penuh)"
                } else {
                    " • Tambah Pool #${snapshots.size + 1} sebelum penuh agar auto-pindah berjalan mulus."
                }
                "Pendaftar Baru Masuk ke: $targetLabel (#${target.priorityOrder})" to
                    "${overflowNote}Terisi ${target.assignedTenants}/${target.maxTenants} toko (sisa ${target.remainingSlots} slot)$standbyNote"
            }
        }

        return OverallPoolMemorySummary(
            snapshots = snapshots,
            totalPoolServers = snapshots.size,
            activePoolServers = activeSnapshots.size,
            fullPoolServers = fullCount,
            standbyPoolServers = standbyCount,
            pausedPoolServers = pausedCount,
            totalAssignedTenants = totalAssigned,
            totalMaxTenants = totalMax,
            totalRemainingSlots = totalRemaining,
            overallUsageFraction = overallFraction,
            overallUsagePercent = overallPercent,
            totalEstimatedStorageMb = activeSnapshots.sumOf { it.estimatedStorageMb },
            totalStorageQuotaMb = activeSnapshots.sumOf { it.plan.storageQuotaMb },
            totalEstimatedDailyReads = activeSnapshots.sumOf { it.estimatedDailyReads },
            totalDailyReadsQuota = activeSnapshots.sumOf { it.plan.dailyReadsQuota },
            totalEstimatedDailyWrites = activeSnapshots.sumOf { it.estimatedDailyWrites },
            totalDailyWritesQuota = activeSnapshots.sumOf { it.plan.dailyWritesQuota },
            health = overallHealth,
            nextAutoAssignSnapshot = nextSnap,
            allActivePoolsFull = allActiveFull,
            routingHeadline = routingHeadline,
            routingDetail = routingDetail
        )
    }

    fun formatStorageMb(mb: Int): String = when {
        mb >= 1024 -> {
            val gb = mb.toDouble() / 1024.0
            if (mb % 1024 == 0) "${mb / 1024} GiB" else String.format(Locale.US, "%.2f GiB", gb)
        }
        else -> "$mb MB"
    }

    fun formatCompactNumber(value: Int): String = when {
        value >= 1_000_000 -> String.format(Locale.US, "%.1fJt", value / 1_000_000.0)
        value >= 1_000 -> {
            if (value % 1_000 == 0) "${value / 1_000}K"
            else String.format(Locale.US, "%.1fK", value / 1_000.0)
        }
        else -> value.toString()
    }
}
