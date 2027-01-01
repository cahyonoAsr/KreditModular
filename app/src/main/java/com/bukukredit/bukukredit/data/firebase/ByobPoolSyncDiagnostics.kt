package com.bukukredit.bukukredit.data.firebase

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import com.bukukredit.bukukredit.R
import com.bukukredit.bukukredit.data.model.ByobPoolServer
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import com.bukukredit.bukukredit.service.OfflineAiConnectivity
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticSeverity(val labelId: String) {
    HEALTHY("Sehat"),
    WARNING("Perlu Perhatian"),
    ERROR("Bermasalah"),
    OFFLINE("Offline")
}

data class FirebaseSyncDiagnosticResult(
    val networkOnline: Boolean,
    val transportLabel: String,
    val manualOfflineEnabled: Boolean,
    val quotaProtectionActive: Boolean,
    val masterProjectId: String,
    val masterDatabaseId: String,
    val masterAuthEmail: String,
    val masterAuthTokenValid: Boolean,
    val masterFirestoreReachable: Boolean,
    val masterLatencyMs: Long?,
    val masterFromCache: Boolean,
    val masterHasPendingWrites: Boolean,
    val masterSyncDetail: String,
    val activeBackendLabel: String,
    val activeBackendProjectId: String,
    val activeBackendIsByob: Boolean,
    val activeTenantAuthSignedIn: Boolean,
    val liveServerPoolCount: Int,
    val appPackageName: String,
    val signingSha1: String,
    val signingSha256: String,
    val severity: DiagnosticSeverity,
    val recommendation: String? = null
)

data class PoolServerDiagnosticResult(
    val projectId: String,
    val label: String,
    val databaseId: String,
    val active: Boolean,
    val autoAssignNewUsers: Boolean,
    val isReadyForAutoAssign: Boolean,
    val hasWebClientId: Boolean,
    val isMasterProjectCollision: Boolean,
    val reachable: Boolean,
    val rulesProtected: Boolean,
    val firebaseAppInitialized: Boolean,
    val latencyMs: Long?,
    val statusTitle: String,
    val statusDetail: String,
    val severity: DiagnosticSeverity,
    val recommendation: String? = null,
    val authInitialized: Boolean = true,
    val authErrorCode: String = ""
)

data class ByobPoolSyncDiagnosticReport(
    val executedAtMillis: Long,
    val overallSeverity: DiagnosticSeverity,
    val summaryHeadline: String,
    val summaryDetail: String,
    val syncStatus: FirebaseSyncDiagnosticResult,
    val poolResults: List<PoolServerDiagnosticResult>,
    val activePoolReadyCount: Int,
    val totalPoolCount: Int
) {
    fun toShareableTextReport(): String = ByobPoolSyncDiagnostics.buildShareableReport(this)
}

/**
 * Real-time diagnostic engine that verifies:
 * 1. Master Firebase Auth, Firestore live server sync status, pending offline writes, cache state,
 *    network transport, quota protection, and active runtime business backend routing.
 * 2. Every registered Auto-BYOB Pool server (`byobServerPool`), testing configuration integrity,
 *    Master-project collision safety, live Firestore server connectivity & latency, Firestore
 *    Security Rules enforcement, and Google Sign-In (`webClientId`) readiness.
 */
object ByobPoolSyncDiagnostics {

    suspend fun runFullDiagnostics(
        context: Context,
        knownPoolServers: List<ByobPoolServer> = emptyList(),
        onProgress: (String) -> Unit = {}
    ): ByobPoolSyncDiagnosticReport = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        OfflineAiConnectivity.init(appCtx)

        onProgress("Memeriksa koneksi jaringan & sesi Firebase Utama...")
        val networkOnline = OfflineAiConnectivity.isNetworkAvailable(appCtx)
        val transportLabel = detectNetworkTransportLabel(appCtx, networkOnline)
        val manualOffline = OfflineAiConnectivity.isManualOffline()
        val quotaActive = OfflineAiConnectivity.isQuotaExhausted()

        val defaultApp = runCatching { FirebaseApp.getInstance() }.getOrNull()
        val masterProjectId = defaultApp?.options?.projectId?.trim().orEmpty()
            .ifBlank { AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID }
        val masterDatabaseId = runCatching { appCtx.getString(R.string.firestore_database_id) }
            .getOrDefault(TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID)

        val masterUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        val masterEmail = masterUser?.email?.trim().orEmpty()
        val masterTokenValid = if (masterUser != null) {
            withTimeoutOrNull(4_500L) {
                runCatching { !masterUser.getIdToken(false).await().token.isNullOrBlank() }
                    .getOrDefault(false)
            } ?: false
        } else {
            false
        }

        // Probe Master Firestore live sync & fetch authoritative byobServerPool list from server
        onProgress("Menguji sinkronisasi live Firestore Utama...")
        val masterDb = runCatching { FirestoreProvider.getDatabase(appCtx) }.getOrNull()
        var masterReachable = false
        var masterLatencyMs: Long? = null
        var masterFromCache = true
        var masterHasPendingWrites = false
        var masterSyncDetail = "Database utama belum diinisialisasi."
        var livePoolServers: List<ByobPoolServer> = emptyList()

        if (masterDb != null) {
            if (!networkOnline || manualOffline || quotaActive) {
                // Check local cache state so admin can see whether offline writes are queued
                val cacheSnap = runCatching {
                    masterDb.collection("byobServerPool").get(Source.CACHE).await()
                }.getOrNull()
                masterFromCache = true
                masterHasPendingWrites = cacheSnap?.metadata?.hasPendingWrites() == true
                livePoolServers = cacheSnap?.documents?.mapNotNull { doc ->
                    runCatching { doc.toObject(ByobPoolServer::class.java)?.copy(id = doc.id) }.getOrNull()
                }.orEmpty()
                masterSyncDetail = when {
                    quotaActive -> "Proteksi Kuota Harian Firestore aktif — berjalan dari cache lokal."
                    manualOffline -> "Mode Offline Manual sedang aktif — sinkronisasi server dijeda."
                    else -> "Perangkat tidak terhubung ke internet — membaca dari cache lokal."
                }
            } else {
                val startedAt = SystemClock.elapsedRealtime()
                val probeOutcome = withTimeoutOrNull(8_000L) {
                    try {
                        val snap = masterDb.collection("byobServerPool")
                            .get(Source.SERVER)
                            .await()
                        val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
                        val parsed = snap.documents.mapNotNull { doc ->
                            runCatching { doc.toObject(ByobPoolServer::class.java)?.copy(id = doc.id) }.getOrNull()
                        }
                        Triple(snap, elapsed, parsed)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        e
                    }
                }
                when (probeOutcome) {
                    is Triple<*, *, *> -> {
                        val snap = probeOutcome.first as com.google.firebase.firestore.QuerySnapshot
                        masterLatencyMs = probeOutcome.second as Long
                        @Suppress("UNCHECKED_CAST")
                        livePoolServers = probeOutcome.third as List<ByobPoolServer>
                        masterReachable = true
                        masterFromCache = snap.metadata.isFromCache
                        masterHasPendingWrites = snap.metadata.hasPendingWrites()
                        masterSyncDetail = if (masterHasPendingWrites) {
                            "Server merespons (${formatLatencyMs(masterLatencyMs)}), masih ada antrean tulis lokal yang sedang dikirim."
                        } else {
                            "Tersinkron langsung ke server Firebase (${formatLatencyMs(masterLatencyMs)}) • ${livePoolServers.size} server pool terdaftar."
                        }
                    }
                    is FirebaseFirestoreException -> {
                        masterLatencyMs = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
                        if (OfflineAiConnectivity.isQuotaExhaustedError(probeOutcome)) {
                            masterSyncDetail = "Kuota baca harian Firestore Utama habis (RESOURCE_EXHAUSTED)."
                        } else {
                            masterSyncDetail = "Server menolak kueri (${probeOutcome.code.name}): ${probeOutcome.localizedMessage.orEmpty()}"
                        }
                    }
                    is Exception -> {
                        masterSyncDetail = "Gagal terhubung ke Firestore Utama: ${probeOutcome.localizedMessage ?: probeOutcome.javaClass.simpleName}"
                    }
                    null -> {
                        masterSyncDetail = "Waktu tunggu sinkronisasi Firestore Utama habis (> 8 detik)."
                    }
                }
            }
        }

        // Active business backend context (Master vs BYOB tenant)
        val activeRuntime = TenantFirebaseManager.getActiveRuntimeBackend(appCtx)
        val activeIsByob = activeRuntime != null && activeRuntime.isConfigured()
        val activeBackendProjectId = if (activeIsByob) activeRuntime!!.projectId else masterProjectId
        val activeBackendLabel = if (activeIsByob) {
            activeRuntime!!.label.ifBlank { activeRuntime.projectId }
        } else {
            "Server Utama (Master)"
        }
        val activeTenantAuthSignedIn = if (activeIsByob) {
            runCatching {
                TenantFirebaseManager.getTenantAuth(appCtx, activeRuntime!!).currentUser != null
            }.getOrDefault(false)
        } else {
            masterUser != null
        }

        // Also check pending writes on active business database if different or master
        if (activeIsByob && activeRuntime != null) {
            val activeDb = runCatching { TenantFirebaseManager.getTenantFirestore(appCtx, activeRuntime) }.getOrNull()
            val cacheCheck = runCatching {
                activeDb?.collection("customers")?.limit(5)?.get(Source.CACHE)?.await()
            }.getOrNull()
            if (cacheCheck?.metadata?.hasPendingWrites() == true) {
                masterHasPendingWrites = true
            }
        }

        val syncSeverity = evaluateSyncSeverity(
            networkOnline = networkOnline,
            manualOffline = manualOffline,
            quotaActive = quotaActive,
            masterAuthValid = masterUser != null && masterTokenValid,
            masterReachable = masterReachable,
            hasPendingWrites = masterHasPendingWrites
        )
        val syncRecommendation = when {
            quotaActive -> "Kuota harian Firestore penuh. Gunakan Pool Auto-BYOB agar trafik klien terpisah ke server masing-masing, atau tunggu reset harian."
            manualOffline -> "Matikan Mode Offline Manual agar perubahan data kembali tersinkron otomatis ke Firebase."
            !networkOnline -> "Periksa koneksi Wi-Fi atau data seluler perangkat Anda."
            masterUser == null || !masterTokenValid -> "Sesi Google Master perlu login ulang agar sinkronisasi & manajemen Pool berjalan normal."
            !masterReachable -> "Periksa koneksi internet/DNS atau status layanan Firestore pada proyek $masterProjectId."
            masterHasPendingWrites -> "Biarkan aplikasi terbuka beberapa detik hingga antrean data lokal selesai terkirim."
            else -> null
        }

        val syncResult = FirebaseSyncDiagnosticResult(
            networkOnline = networkOnline,
            transportLabel = transportLabel,
            manualOfflineEnabled = manualOffline,
            quotaProtectionActive = quotaActive,
            masterProjectId = masterProjectId,
            masterDatabaseId = masterDatabaseId,
            masterAuthEmail = masterEmail,
            masterAuthTokenValid = masterTokenValid,
            masterFirestoreReachable = masterReachable,
            masterLatencyMs = masterLatencyMs,
            masterFromCache = masterFromCache,
            masterHasPendingWrites = masterHasPendingWrites,
            masterSyncDetail = masterSyncDetail,
            activeBackendLabel = activeBackendLabel,
            activeBackendProjectId = activeBackendProjectId,
            activeBackendIsByob = activeIsByob,
            activeTenantAuthSignedIn = activeTenantAuthSignedIn,
            liveServerPoolCount = livePoolServers.size,
            appPackageName = TenantFirebaseManager.readAppPackageName(appCtx),
            signingSha1 = TenantFirebaseManager.readRuntimeSigningSha1(appCtx),
            signingSha256 = TenantFirebaseManager.readRuntimeSigningSha256(appCtx),
            severity = syncSeverity,
            recommendation = syncRecommendation
        )

        // Merge live server pool list + UI state list (preferring live server entries)
        val mergedPool = buildList {
            val seen = LinkedHashMap<String, ByobPoolServer>()
            livePoolServers.forEach { s ->
                val key = s.firebaseProjectId.trim().lowercase().ifBlank { s.id }
                seen[key] = s
            }
            knownPoolServers.forEach { s ->
                val key = s.firebaseProjectId.trim().lowercase().ifBlank { s.id }
                if (!seen.containsKey(key)) seen[key] = s
            }
            addAll(seen.values)
        }.sortedBy { it.firebaseProjectId.lowercase() }

        val poolResults = if (mergedPool.isEmpty()) {
            emptyList()
        } else {
            onProgress("Menguji koneksi ${mergedPool.size} server Pool Auto-BYOB...")
            coroutineScope {
                mergedPool.map { poolServer ->
                    async {
                        diagnoseSinglePoolServer(
                            context = appCtx,
                            server = poolServer,
                            canUseNetwork = networkOnline && !manualOffline && !quotaActive
                        )
                    }
                }.awaitAll()
            }
        }

        val readyHealthyCount = poolResults.count {
            it.isReadyForAutoAssign && it.reachable && it.authInitialized && !it.isMasterProjectCollision
        }
        val overallSeverity = classifyOverallSeverity(
            syncSeverity = syncResult.severity,
            poolResults = poolResults
        )
        val (headline, detail) = buildOverallSummary(
            overallSeverity = overallSeverity,
            syncResult = syncResult,
            poolResults = poolResults,
            readyHealthyCount = readyHealthyCount
        )

        ByobPoolSyncDiagnosticReport(
            executedAtMillis = System.currentTimeMillis(),
            overallSeverity = overallSeverity,
            summaryHeadline = headline,
            summaryDetail = detail,
            syncStatus = syncResult,
            poolResults = poolResults,
            activePoolReadyCount = readyHealthyCount,
            totalPoolCount = poolResults.size
        )
    }

    private suspend fun diagnoseSinglePoolServer(
        context: Context,
        server: ByobPoolServer,
        canUseNetwork: Boolean
    ): PoolServerDiagnosticResult {
        val pid = server.firebaseProjectId.trim()
        val label = server.firebaseBackendLabel.trim().ifBlank { pid.ifBlank { server.id } }
        val dbId = server.firebaseDatabaseId.trim().ifBlank { TenantFirebaseBackendConfig.DEFAULT_DATABASE_ID }
        val cfg = server.toTenantFirebaseBackendConfig()
        val hasWebClientId = server.firebaseWebClientId.trim().isNotBlank()
        val isMasterCollision = pid.equals(AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID, ignoreCase = true)

        // 1) Structural & safety validation
        val configValidation = cfg.validateForSave()
        if (isMasterCollision) {
            return PoolServerDiagnosticResult(
                projectId = pid,
                label = label,
                databaseId = dbId,
                active = server.active,
                autoAssignNewUsers = server.autoAssignNewUsers,
                isReadyForAutoAssign = false,
                hasWebClientId = hasWebClientId,
                isMasterProjectCollision = true,
                reachable = false,
                rulesProtected = false,
                firebaseAppInitialized = false,
                latencyMs = null,
                statusTitle = "Konflik Server Utama",
                statusDetail = "Proyek '$pid' adalah Server Utama dan tidak boleh dimasukkan ke Pool Auto-BYOB.",
                severity = DiagnosticSeverity.ERROR,
                recommendation = "Hapus entri ini dari Pool Auto-BYOB lalu tambahkan proyek Firebase terpisah."
            )
        }
        if (configValidation.isFailure) {
            return PoolServerDiagnosticResult(
                projectId = pid,
                label = label,
                databaseId = dbId,
                active = server.active,
                autoAssignNewUsers = server.autoAssignNewUsers,
                isReadyForAutoAssign = false,
                hasWebClientId = hasWebClientId,
                isMasterProjectCollision = false,
                reachable = false,
                rulesProtected = false,
                firebaseAppInitialized = false,
                latencyMs = null,
                statusTitle = "Konfigurasi Tidak Lengkap",
                statusDetail = configValidation.exceptionOrNull()?.message ?: "Field wajib Firebase belum lengkap.",
                severity = DiagnosticSeverity.ERROR,
                recommendation = "Hapus lalu tambahkan ulang server ini dengan 1-Klik atau impor google-services.json."
            )
        }

        // 2) Verify secondary FirebaseApp initializes cleanly
        val appInitialized = runCatching {
            TenantFirebaseManager.getOrCreateTenantApp(context, cfg)
            true
        }.getOrDefault(false)

        if (!canUseNetwork) {
            return PoolServerDiagnosticResult(
                projectId = pid,
                label = label,
                databaseId = dbId,
                active = server.active,
                autoAssignNewUsers = server.autoAssignNewUsers,
                isReadyForAutoAssign = server.isReadyForAutoAssign(),
                hasWebClientId = hasWebClientId,
                isMasterProjectCollision = false,
                reachable = false,
                rulesProtected = false,
                firebaseAppInitialized = appInitialized,
                latencyMs = null,
                statusTitle = "Tidak Dapat Diuji (Mode Offline)",
                statusDetail = "Konfigurasi lokal valid, tetapi ping live ke '$pid' dilewati karena perangkat sedang offline.",
                severity = DiagnosticSeverity.OFFLINE,
                recommendation = "Aktifkan koneksi online lalu jalankan Uji Ulang."
            )
        }

        // 3) Live server probe + latency measurement
        val startedAt = SystemClock.elapsedRealtime()
        val probe = TenantFirebaseManager.testTenantConnection(context, cfg)
        val latencyMs = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)

        val (severity, recommendation) = evaluatePoolServerResult(
            active = server.active,
            autoAssignNewUsers = server.autoAssignNewUsers,
            reachable = probe.reachable,
            rulesProtected = probe.rulesProtected,
            hasWebClientId = hasWebClientId,
            probeTitle = probe.title,
            authInitialized = probe.authInitialized,
            authErrorCode = probe.authErrorCode
        )

        return PoolServerDiagnosticResult(
            projectId = pid,
            label = label,
            databaseId = dbId,
            active = server.active,
            autoAssignNewUsers = server.autoAssignNewUsers,
            isReadyForAutoAssign = server.isReadyForAutoAssign(),
            hasWebClientId = hasWebClientId,
            isMasterProjectCollision = false,
            reachable = probe.reachable,
            rulesProtected = probe.rulesProtected,
            firebaseAppInitialized = appInitialized,
            latencyMs = latencyMs,
            statusTitle = probe.title,
            statusDetail = probe.detail,
            severity = severity,
            recommendation = recommendation,
            authInitialized = probe.authInitialized,
            authErrorCode = probe.authErrorCode
        )
    }

    internal fun evaluateSyncSeverity(
        networkOnline: Boolean,
        manualOffline: Boolean,
        quotaActive: Boolean,
        masterAuthValid: Boolean,
        masterReachable: Boolean,
        hasPendingWrites: Boolean
    ): DiagnosticSeverity = when {
        quotaActive -> DiagnosticSeverity.WARNING
        !networkOnline || manualOffline -> DiagnosticSeverity.OFFLINE
        !masterAuthValid || !masterReachable -> DiagnosticSeverity.ERROR
        hasPendingWrites -> DiagnosticSeverity.WARNING
        else -> DiagnosticSeverity.HEALTHY
    }

    internal fun evaluatePoolServerResult(
        active: Boolean,
        autoAssignNewUsers: Boolean,
        reachable: Boolean,
        rulesProtected: Boolean,
        hasWebClientId: Boolean,
        probeTitle: String = "",
        authInitialized: Boolean = true,
        authErrorCode: String = ""
    ): Pair<DiagnosticSeverity, String?> {
        if (!authInitialized || authErrorCode.equals("CONFIGURATION_NOT_FOUND", ignoreCase = true) ||
            probeTitle.contains("CONFIGURATION_NOT_FOUND", ignoreCase = true)
        ) {
            return DiagnosticSeverity.ERROR to
                "Firebase Authentication belum aktif (CONFIGURATION_NOT_FOUND). Ketuk 'Perbaiki Server' di kartu Pool, atau buka Firebase Console -> Authentication -> Get Started lalu aktifkan metode login Google."
        }
        if (!reachable) {
            val rec = if (probeTitle.contains("Belum Dibuat", ignoreCase = true)) {
                "Buka Firebase Console -> Firestore Database -> Buat database '(default)', lalu pasang firestore.rules."
            } else {
                "Periksa status proyek di Firebase Console, pastikan Firestore & Auth aktif, lalu ketuk 'Perbaiki Server'."
            }
            return DiagnosticSeverity.ERROR to rec
        }
        if (!active || !autoAssignNewUsers) {
            return DiagnosticSeverity.WARNING to
                "Server dapat dijangkau, tetapi sakelar Auto-Assign sedang MATI sehingga pendaftar baru tidak otomatis masuk ke sini."
        }
        if (!rulesProtected) {
            return DiagnosticSeverity.WARNING to
                "Database merespons namun Firestore Rules belum memblokir akses anonim. Ketuk 'Perbaiki Server' untuk memasang tenant_firestore.rules."
        }
        if (!hasWebClientId) {
            return DiagnosticSeverity.WARNING to
                "Web Client ID (OAuth) kosong — aktifkan metode login Google di Firebase Authentication lalu ketuk 'Perbaiki Server' agar login klien 1-ketuk lebih mulus."
        }
        return DiagnosticSeverity.HEALTHY to null
    }

    internal fun classifyOverallSeverity(
        syncSeverity: DiagnosticSeverity,
        poolResults: List<PoolServerDiagnosticResult>
    ): DiagnosticSeverity {
        if (syncSeverity == DiagnosticSeverity.OFFLINE) return DiagnosticSeverity.OFFLINE
        if (syncSeverity == DiagnosticSeverity.ERROR) return DiagnosticSeverity.ERROR
        if (poolResults.isEmpty()) return DiagnosticSeverity.WARNING
        val hasAnyHealthyReadyPool = poolResults.any {
            it.isReadyForAutoAssign && it.reachable && it.authInitialized && !it.isMasterProjectCollision
        }
        if (!hasAnyHealthyReadyPool) return DiagnosticSeverity.ERROR
        val hasAnyPoolError = poolResults.any { it.severity == DiagnosticSeverity.ERROR }
        val hasAnyPoolWarning = poolResults.any { it.severity == DiagnosticSeverity.WARNING }
        return when {
            syncSeverity == DiagnosticSeverity.WARNING || hasAnyPoolError || hasAnyPoolWarning ->
                DiagnosticSeverity.WARNING
            else -> DiagnosticSeverity.HEALTHY
        }
    }

    private fun buildOverallSummary(
        overallSeverity: DiagnosticSeverity,
        syncResult: FirebaseSyncDiagnosticResult,
        poolResults: List<PoolServerDiagnosticResult>,
        readyHealthyCount: Int
    ): Pair<String, String> {
        return when (overallSeverity) {
            DiagnosticSeverity.HEALTHY -> {
                "Semua Koneksi & Sinkronisasi Sehat" to
                    "Firebase Utama tersinkron (${formatLatencyMs(syncResult.masterLatencyMs)}) dan $readyHealthyCount/${poolResults.size} server Pool Auto-BYOB siap melayani pendaftar baru."
            }
            DiagnosticSeverity.OFFLINE -> {
                "Perangkat Dalam Mode Offline" to
                    syncResult.masterSyncDetail
            }
            DiagnosticSeverity.WARNING -> {
                if (poolResults.isEmpty()) {
                    "Firebase Tersinkron • Pool Auto-BYOB Kosong" to
                        "Sinkronisasi Server Utama sehat, namun belum ada server di Pool Auto-BYOB. Tambahkan minimal 1 server agar pendaftar baru otomatis BYOB."
                } else {
                    "Tersambung Dengan Catatan" to
                        "$readyHealthyCount dari ${poolResults.size} server Pool siap dipakai, tetapi ada peringatan yang sebaiknya diperiksa di bawah."
                }
            }
            DiagnosticSeverity.ERROR -> {
                if (!syncResult.masterFirestoreReachable) {
                    "Sinkronisasi Firebase Utama Bermasalah" to syncResult.masterSyncDetail
                } else {
                    "Server Pool Auto-BYOB Tidak Dapat Dijangkau" to
                        "Belum ada server Pool Auto-BYOB aktif yang lolos uji koneksi live. Periksa detail setiap server di bawah."
                }
            }
        }
    }

    fun formatLatencyMs(latencyMs: Long?): String =
        if (latencyMs == null || latencyMs <= 0L) "-" else "${latencyMs} ms"

    fun buildShareableReport(report: ByobPoolSyncDiagnosticReport): String {
        val sdf = SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale("id", "ID"))
        val ts = sdf.format(Date(report.executedAtMillis))
        val s = report.syncStatus
        return buildString {
            appendLine("=== DIAGNOSTIK POOL AUTO-BYOB & SINKRONISASI FIREBASE ===")
            appendLine("Waktu Uji     : $ts")
            appendLine("Status Umum   : ${report.overallSeverity.labelId} — ${report.summaryHeadline}")
            appendLine("Ringkasan     : ${report.summaryDetail}")
            appendLine()
            appendLine("[1] SINKRONISASI FIREBASE UTAMA")
            appendLine("- Jaringan    : ${s.transportLabel} (Online=${s.networkOnline}, OfflineManual=${s.manualOfflineEnabled}, ProteksiKuota=${s.quotaProtectionActive})")
            appendLine("- Proyek/DB   : ${s.masterProjectId} / ${s.masterDatabaseId}")
            appendLine("- Auth Master : ${s.masterAuthEmail.ifBlank { "(Belum login)" }} (TokenValid=${s.masterAuthTokenValid})")
            appendLine("- Firestore   : Reachable=${s.masterFirestoreReachable}, Latensi=${formatLatencyMs(s.masterLatencyMs)}, Cache=${s.masterFromCache}, PendingWrites=${s.masterHasPendingWrites}")
            appendLine("- Detail      : ${s.masterSyncDetail}")
            appendLine("- Backend Kini: ${s.activeBackendLabel} (${s.activeBackendProjectId})")
            appendLine("- Package APK : ${s.appPackageName}")
            if (s.signingSha1.isNotBlank()) appendLine("- SHA-1       : ${s.signingSha1}")
            appendLine()
            appendLine("[2] SERVER POOL AUTO-BYOB (${report.activePoolReadyCount}/${report.totalPoolCount} Siap)")
            if (report.poolResults.isEmpty()) {
                appendLine("- Belum ada server terdaftar di byobServerPool.")
            } else {
                report.poolResults.forEachIndexed { idx, p ->
                    appendLine("${idx + 1}. ${p.label} [${p.projectId}] — ${p.severity.labelId}")
                    appendLine("   Status: ${p.statusTitle} | AuthAktif=${p.authInitialized} | Latensi: ${formatLatencyMs(p.latencyMs)} | RulesAman=${p.rulesProtected} | AutoAssign=${p.isReadyForAutoAssign} | WebClientId=${p.hasWebClientId}")
                    appendLine("   Detail: ${p.statusDetail}")
                    if (!p.recommendation.isNullOrBlank()) {
                        appendLine("   Saran : ${p.recommendation}")
                    }
                }
            }
        }.trim()
    }

    private fun detectNetworkTransportLabel(context: Context, isOnline: Boolean): String {
        if (!isOnline) return "Tidak Ada Internet"
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "Online"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Online"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Aktif"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Data Seluler Aktif"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet Aktif"
            else -> "Online"
        }
    }
}
