package com.bukukredit.bukukredit.data.firebase

import android.content.Context
import com.bukukredit.bukukredit.data.model.NetworkModePolicy
import com.bukukredit.bukukredit.service.OfflineAiConnectivity
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FirebaseRealtimeSyncSignal(
    val isServingFromCacheOnly: Boolean = false,
    val hasListenerError: Boolean = false,
    val lastErrorCode: String = "",
    val lastErrorMessage: String = "",
    val lastServerAckAtMillis: Long = 0L,
    val disconnectedSinceMillis: Long = 0L
)

enum class FirebaseSyncBannerSeverity {
    DISCONNECTED,
    QUOTA_PAUSED,
    SYNCING
}

enum class FirebaseDisconnectionReason {
    NO_INTERNET,
    MANUAL_OFFLINE,
    QUOTA_EXHAUSTED,
    SERVER_ERROR,
    CACHE_ONLY_DISCONNECTED,
    PENDING_SYNCING
}

data class FirebaseSyncAlertBannerModel(
    val reason: FirebaseDisconnectionReason,
    val severity: FirebaseSyncBannerSeverity,
    val badgeLabel: String,
    val title: String,
    val detail: String,
    val pendingWritesCount: Int,
    val lastSyncedLabel: String,
    val actionLabel: String?,
    val isPolicyLockedOffline: Boolean = false
)

/**
 * Real-time Firebase synchronization monitor fed directly by live Firestore snapshot listener
 * metadata (`isFromCache`, `hasPendingWrites`) and stream errors, combined with OS network
 * connectivity, manual offline toggle, and quota protection state.
 */
object FirebaseRealtimeSyncMonitor {
    private val _signal = MutableStateFlow(FirebaseRealtimeSyncSignal())
    val signal: StateFlow<FirebaseRealtimeSyncSignal> = _signal.asStateFlow()

    fun onSnapshotMetadata(isFromCache: Boolean, hasPendingWrites: Boolean) {
        val now = System.currentTimeMillis()
        _signal.update { cur ->
            if (!isFromCache) {
                cur.copy(
                    isServingFromCacheOnly = false,
                    hasListenerError = false,
                    lastErrorCode = "",
                    lastErrorMessage = "",
                    lastServerAckAtMillis = now,
                    disconnectedSinceMillis = 0L
                )
            } else {
                // Only flag cache-only disconnect when reading from cache WITHOUT an active local
                // optimistic write (local writes always emit a brief cache snapshot with
                // hasPendingWrites = true before the server ACK arrives ~200-800ms later).
                val shouldMarkCacheOnly = !hasPendingWrites &&
                    (cur.lastServerAckAtMillis > 0L || cur.isServingFromCacheOnly)
                cur.copy(
                    isServingFromCacheOnly = shouldMarkCacheOnly,
                    disconnectedSinceMillis = if (shouldMarkCacheOnly && cur.disconnectedSinceMillis == 0L) {
                        now
                    } else {
                        cur.disconnectedSinceMillis
                    }
                )
            }
        }
    }

    fun onListenerError(error: Throwable?) {
        if (error == null || error is CancellationException) return
        val firestoreErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        val code = firestoreErr?.code?.name ?: "NETWORK_ERROR"
        val rawMsg = firestoreErr?.localizedMessage ?: error.localizedMessage.orEmpty()
        val now = System.currentTimeMillis()
        _signal.update { cur ->
            cur.copy(
                hasListenerError = true,
                lastErrorCode = code,
                lastErrorMessage = rawMsg.take(180),
                disconnectedSinceMillis = if (cur.disconnectedSinceMillis == 0L) now else cur.disconnectedSinceMillis
            )
        }
    }

    fun onServerVerifiedConnected() {
        val now = System.currentTimeMillis()
        _signal.update {
            it.copy(
                isServingFromCacheOnly = false,
                hasListenerError = false,
                lastErrorCode = "",
                lastErrorMessage = "",
                lastServerAckAtMillis = now,
                disconnectedSinceMillis = 0L
            )
        }
    }

    fun reset() {
        _signal.value = FirebaseRealtimeSyncSignal()
    }

    /**
     * Actively probes the current business Firestore instance (`Source.SERVER`) after re-enabling
     * network so tapping "Hubungkan Ulang" immediately verifies live Firebase connectivity.
     */
    suspend fun verifyLiveReconnect(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        if (!OfflineAiConnectivity.isNetworkAvailable(appCtx)) {
            return@withContext Result.failure(
                IllegalStateException("Internet perangkat masih terputus. Periksa Wi-Fi atau data seluler.")
            )
        }
        val activeDb = runCatching { FirestoreProvider.getActiveBusinessDatabase(appCtx) }.getOrNull()
            ?: return@withContext Result.failure(IllegalStateException("Database Firebase belum siap."))
        runCatching { activeDb.enableNetwork().await() }
        val activeAuth = runCatching { FirestoreProvider.getActiveBusinessAuth(appCtx) }.getOrNull()
        val uid = activeAuth?.currentUser?.uid.orEmpty()

        val probeOutcome = withTimeoutOrNull(7_000L) {
            try {
                if (uid.isNotBlank()) {
                    activeDb.collection("users").document(uid).get(Source.SERVER).await()
                } else {
                    activeDb.collection("_bukukredit_sync_ping").document("ping").get(Source.SERVER).await()
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (fe: FirebaseFirestoreException) {
                when (fe.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> {
                        // Server responded over network (rules active), channel is reachable
                        Result.success(Unit)
                    }
                    FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> {
                        OfflineAiConnectivity.onFirestoreQuotaExhausted(activeDb)
                        Result.failure(
                            IllegalStateException("Kuota baca harian Firestore masih penuh.")
                        )
                    }
                    else -> {
                        onListenerError(fe)
                        Result.failure(
                            IllegalStateException("Server Firebase belum merespons (${fe.code.name}).")
                        )
                    }
                }
            } catch (e: Exception) {
                onListenerError(e)
                Result.failure(
                    IllegalStateException(e.localizedMessage ?: "Gagal terhubung ulang ke server Firebase.")
                )
            }
        } ?: Result.failure(
            IllegalStateException("Waktu tunggu koneksi ke server Firebase habis. Coba beberapa saat lagi.")
        )

        if (probeOutcome.isSuccess) {
            onServerVerifiedConnected()
        }
        probeOutcome
    }

    /**
     * Pure resolver combining OS network status, manual offline toggle, quota state, pending writes,
     * and real-time Firestore listener signals into a single dashboard alert banner model.
     * Returns `null` when Firebase is cleanly online & synced with zero warnings.
     */
    fun resolveBannerModel(
        syncInfo: SyncStatusInfo,
        isQuotaExhausted: Boolean,
        signal: FirebaseRealtimeSyncSignal,
        networkPolicy: NetworkModePolicy = NetworkModePolicy.ONLINE_AND_OFFLINE
    ): FirebaseSyncAlertBannerModel? {
        val lastSyncedMillis = maxOf(syncInfo.lastSyncedAtMillis, signal.lastServerAckAtMillis)
        val lastSyncedLabel = formatLastSyncTime(lastSyncedMillis)
        val pending = syncInfo.pendingWritesCount.coerceAtLeast(0)
        val pendingNote = if (pending > 0) {
            val detail = syncInfo.pendingSummary.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            "$pending perubahan lokal$detail menunggu sinkronisasi."
        } else {
            "Perubahan tetap disimpan aman di perangkat dan otomatis sinkron saat tersambung."
        }

        if (networkPolicy == NetworkModePolicy.OFFLINE_ONLY) {
            return FirebaseSyncAlertBannerModel(
                reason = FirebaseDisconnectionReason.MANUAL_OFFLINE,
                severity = FirebaseSyncBannerSeverity.DISCONNECTED,
                badgeLabel = "Hanya Offline",
                title = "Sinkronisasi Firebase Dinonaktifkan",
                detail = "Kebijakan workspace mengunci aplikasi ke mode offline lokal. $pendingNote",
                pendingWritesCount = pending,
                lastSyncedLabel = lastSyncedLabel,
                actionLabel = null,
                isPolicyLockedOffline = true
            )
        }

        if (isQuotaExhausted) {
            return FirebaseSyncAlertBannerModel(
                reason = FirebaseDisconnectionReason.QUOTA_EXHAUSTED,
                severity = FirebaseSyncBannerSeverity.QUOTA_PAUSED,
                badgeLabel = "Kuota Penuh",
                title = "Sinkronisasi Firebase Dijeda (Kuota Harian)",
                detail = "Kuota baca harian server cloud penuh. $pendingNote",
                pendingWritesCount = pending,
                lastSyncedLabel = lastSyncedLabel,
                actionLabel = "Coba Online"
            )
        }

        if (syncInfo.isManualOfflineMode) {
            return FirebaseSyncAlertBannerModel(
                reason = FirebaseDisconnectionReason.MANUAL_OFFLINE,
                severity = FirebaseSyncBannerSeverity.DISCONNECTED,
                badgeLabel = "Offline Manual",
                title = "Sinkronisasi Firebase Dijeda",
                detail = "Mode Offline Manual sedang aktif. $pendingNote",
                pendingWritesCount = pending,
                lastSyncedLabel = lastSyncedLabel,
                actionLabel = "Aktifkan Online"
            )
        }

        if (!syncInfo.isNetworkOnline) {
            return FirebaseSyncAlertBannerModel(
                reason = FirebaseDisconnectionReason.NO_INTERNET,
                severity = FirebaseSyncBannerSeverity.DISCONNECTED,
                badgeLabel = "Terputus",
                title = "Sinkronisasi Firebase Terputus",
                detail = "Koneksi internet tidak tersedia. $pendingNote",
                pendingWritesCount = pending,
                lastSyncedLabel = lastSyncedLabel,
                actionLabel = "Coba Lagi"
            )
        }

        if (signal.hasListenerError) {
            val codeSuffix = signal.lastErrorCode.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            return FirebaseSyncAlertBannerModel(
                reason = FirebaseDisconnectionReason.SERVER_ERROR,
                severity = FirebaseSyncBannerSeverity.DISCONNECTED,
                badgeLabel = "Terputus",
                title = "Koneksi Server Firebase Terputus$codeSuffix",
                detail = "Gagal menerima pembaruan real-time dari server. $pendingNote",
                pendingWritesCount = pending,
                lastSyncedLabel = lastSyncedLabel,
                actionLabel = "Hubungkan Ulang"
            )
        }

        if (signal.isServingFromCacheOnly) {
            return FirebaseSyncAlertBannerModel(
                reason = FirebaseDisconnectionReason.CACHE_ONLY_DISCONNECTED,
                severity = FirebaseSyncBannerSeverity.DISCONNECTED,
                badgeLabel = "Cache Lokal",
                title = "Sinkronisasi Firebase Terputus",
                detail = "Perangkat online, tetapi server Firebase belum merespons (data dari cache lokal). $pendingNote",
                pendingWritesCount = pending,
                lastSyncedLabel = lastSyncedLabel,
                actionLabel = "Hubungkan Ulang"
            )
        }

        if (syncInfo.connectionState == SyncConnectionState.SYNCING || pending > 0) {
            return FirebaseSyncAlertBannerModel(
                reason = FirebaseDisconnectionReason.PENDING_SYNCING,
                severity = FirebaseSyncBannerSeverity.SYNCING,
                badgeLabel = "Sinkronisasi",
                title = if (pending > 0) {
                    "Menyinkronkan $pending Data ke Firebase..."
                } else {
                    "Menyinkronkan Data ke Firebase..."
                },
                detail = pendingNote,
                pendingWritesCount = pending,
                lastSyncedLabel = lastSyncedLabel,
                actionLabel = "Sinkron"
            )
        }

        return null
    }

    internal fun formatLastSyncTime(millis: Long): String {
        if (millis <= 0L) return ""
        return runCatching {
            SimpleDateFormat("HH:mm", Locale("id", "ID")).format(Date(millis))
        }.getOrDefault("")
    }
}
