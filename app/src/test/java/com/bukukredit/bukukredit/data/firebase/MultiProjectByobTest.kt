package com.bukukredit.bukukredit.data.firebase

import com.bukukredit.bukukredit.data.model.SuperUserLicense
import com.bukukredit.bukukredit.data.model.TenantBackendRoute
import com.bukukredit.bukukredit.data.model.TenantFirebaseBackendConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiProjectByobTest {

    private val sampleGoogleServicesJson = """
        {
          "project_info": {
            "project_number": "123456789012",
            "project_id": "toko-makmur-byob",
            "storage_bucket": "toko-makmur-byob.firebasestorage.app"
          },
          "client": [
            {
              "client_info": {
                "mobilesdk_app_id": "1:123456789012:android:abcdef0123456789",
                "android_client_info": {
                  "package_name": "com.bukukredit.bukukredit"
                }
              },
              "oauth_client": [
                {
                  "client_id": "123456789012-android.apps.googleusercontent.com",
                  "client_type": 1
                },
                {
                  "client_id": "123456789012-webclient.apps.googleusercontent.com",
                  "client_type": 3
                }
              ],
              "api_key": [
                {
                  "current_key": "AIzaSyTestKeyForUnitTests1234567890"
                }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun parseGoogleServicesJson_extractsAllFieldsForMatchingPackage() {
        val result = GoogleServicesJsonParser.parse(
            rawJson = sampleGoogleServicesJson,
            expectedPackageName = "com.bukukredit.bukukredit"
        )
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertTrue(parsed.packageNameMatches)
        assertTrue(parsed.warnings.isEmpty())
        assertEquals("toko-makmur-byob", parsed.config.projectId)
        assertEquals("AIzaSyTestKeyForUnitTests1234567890", parsed.config.apiKey)
        assertEquals("1:123456789012:android:abcdef0123456789", parsed.config.applicationId)
        assertEquals("123456789012-webclient.apps.googleusercontent.com", parsed.config.webClientId)
        assertEquals("toko-makmur-byob.firebasestorage.app", parsed.config.storageBucket)
        assertEquals("123456789012", parsed.config.gcmSenderId)
        assertEquals("(default)", parsed.config.effectiveDatabaseId())
    }

    @Test
    fun parseGoogleServicesJson_warnsWhenPackageNameDiffers() {
        val result = GoogleServicesJsonParser.parse(
            rawJson = sampleGoogleServicesJson,
            expectedPackageName = "com.other.package"
        )
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertFalse(parsed.packageNameMatches)
        assertTrue(parsed.warnings.any { it.contains("com.other.package") })
    }

    @Test
    fun parseGoogleServicesJson_rejectsMalformedJson() {
        val result = GoogleServicesJsonParser.parse("{ invalid json")
        assertTrue(result.isFailure)
    }

    @Test
    fun tenantBackendConfig_validateForSave_enforcesRequiredFieldsOnlyWhenEnabled() {
        val disabledEmpty = TenantFirebaseBackendConfig(enabled = false)
        assertTrue(disabledEmpty.validateForSave().isSuccess)

        val enabledMissingApiKey = TenantFirebaseBackendConfig(
            enabled = true,
            projectId = "valid-project-123",
            apiKey = "",
            applicationId = "1:123:android:abc"
        )
        assertTrue(enabledMissingApiKey.validateForSave().isFailure)

        val enabledValid = TenantFirebaseBackendConfig(
            enabled = true,
            label = "  Server Cabang A  ",
            projectId = "  valid-project-123  ",
            apiKey = "  AIzaSyValidApiKey123456789  ",
            applicationId = "  1:123456:android:abcdef1234  ",
            databaseId = ""
        )
        val validated = enabledValid.validateForSave().getOrThrow()
        assertEquals("Server Cabang A", validated.label)
        assertEquals("valid-project-123", validated.projectId)
        assertEquals("(default)", validated.effectiveDatabaseId())
    }

    @Test
    fun tenantBackendConfig_fingerprintIsDeterministicAndSensitiveToChanges() {
        val a = TenantFirebaseBackendConfig(
            enabled = true,
            projectId = "proj-a",
            apiKey = "AIzaSyA1234567890",
            applicationId = "1:1:android:aaa",
            databaseId = "(default)"
        )
        val b = a.copy()
        val c = a.copy(databaseId = "custom-db")

        assertEquals(a.fingerprint(), b.fingerprint())
        assertNotEquals(a.fingerprint(), c.fingerprint())
    }

    @Test
    fun superUserLicenseAndRoute_convertCleanlyToTenantConfig() {
        val disabledLicense = SuperUserLicense(
            email = "owner@test.com",
            firebaseBackendEnabled = false,
            firebaseProjectId = "proj-a",
            firebaseApiKey = "AIzaSyA1234567890",
            firebaseApplicationId = "1:1:android:aaa"
        )
        assertNull(disabledLicense.toTenantFirebaseBackendConfig())

        val enabledLicense = disabledLicense.copy(
            firebaseBackendEnabled = true,
            firebaseAppCheckDebugToken = "11111111-2222-3333-4444-555555555555"
        )
        val cfg = enabledLicense.toTenantFirebaseBackendConfig()
        assertNotNull(cfg)
        assertEquals("proj-a", cfg!!.projectId)
        assertEquals("11111111-2222-3333-4444-555555555555", cfg.appCheckDebugToken)

        val route = TenantBackendRoute(
            targetEmail = "staff@test.com",
            ownerEmail = "owner@test.com",
            firebaseProjectId = "proj-a",
            firebaseApiKey = "AIzaSyA1234567890",
            firebaseApplicationId = "1:1:android:aaa",
            active = true
        )
        assertNotNull(route.toTenantFirebaseBackendConfig())
        assertNull(route.copy(active = false).toTenantFirebaseBackendConfig())
    }

    @Test
    fun autoProvisioner_validatesProjectIdAndExtractsGoogleApiErrors() {
        assertTrue(FirebaseTenantAutoProvisioner.isValidProjectId("toko-makmur-2026"))
        assertFalse(FirebaseTenantAutoProvisioner.isValidProjectId("../evil-path"))
        assertFalse(FirebaseTenantAutoProvisioner.isValidProjectId("UPPERCASE"))

        val errMsg = FirebaseTenantAutoProvisioner.extractGoogleApiError(
            """{"error":{"code":403,"message":"Caller does not have permission"}}"""
        )
        assertEquals("Caller does not have permission", errMsg)

        val detailedErr = FirebaseTenantAutoProvisioner.extractGoogleApiError(
            """{"error":{"code":400,"message":"Request contains an invalid argument.","details":[{"fieldViolations":[{"description":"Invalid ruleset source"}]}]}}"""
        )
        assertTrue(detailedErr.contains("Invalid ruleset source"))
    }

    @Test
    fun autoProvisioner_parsesAccessibleProjectsAndSuggestsValidProjectIds() {
        val sampleResponse = """
            {
              "results": [
                {"projectId": "z-toko-jaya", "displayName": "Z Toko Jaya", "projectNumber": "111", "state": "ACTIVE"},
                {"projectId": "a-kredit-pro", "displayName": "A Kredit Pro", "projectNumber": "222", "state": "ACTIVE"},
                {"projectId": "old-deleted", "displayName": "Deleted One", "projectNumber": "333", "state": "DELETED"}
              ]
            }
        """.trimIndent()
        val parsed = FirebaseTenantAutoProvisioner.parseFirebaseProjectsResponse(sampleResponse)
        assertEquals(2, parsed.size)
        assertEquals("a-kredit-pro", parsed[0].projectId)
        assertEquals("z-toko-jaya", parsed[1].projectId)

        val suggested = FirebaseTenantAutoProvisioner.suggestProjectId("Rayan Hadi Saputra!", "4821")
        assertTrue(FirebaseTenantAutoProvisioner.isValidProjectId(suggested))
        assertTrue(suggested.startsWith("bk-"))
    }

    @Test
    fun byobPoolServer_deterministicallyLoadBalancesActiveServersOnly() {
        val poolA = com.bukukredit.bukukredit.data.model.ByobPoolServer(
            id = "bk-pool-a",
            firebaseBackendLabel = "Pool A",
            firebaseProjectId = "bk-pool-a",
            firebaseApiKey = "AIzaSyPoolAKey12345678901234567890",
            firebaseApplicationId = "1:111:android:aaa111222333",
            active = true,
            autoAssignNewUsers = true
        )
        val poolB = poolA.copy(
            id = "bk-pool-b",
            firebaseBackendLabel = "Pool B",
            firebaseProjectId = "bk-pool-b"
        )
        val pausedPool = poolA.copy(
            id = "bk-pool-off",
            firebaseProjectId = "bk-pool-off",
            active = true,
            autoAssignNewUsers = false
        )

        val picked1 = com.bukukredit.bukukredit.data.model.ByobPoolServer.pickForEmail(
            "klien.baru@gmail.com",
            listOf(poolB, pausedPool, poolA)
        )
        val picked2 = com.bukukredit.bukukredit.data.model.ByobPoolServer.pickForEmail(
            "KLIEN.BARU@GMAIL.COM ",
            listOf(poolA, poolB, pausedPool)
        )
        assertNotNull(picked1)
        assertEquals(picked1!!.firebaseProjectId, picked2!!.firebaseProjectId)
        assertTrue(picked1.firebaseProjectId == "bk-pool-a" || picked1.firebaseProjectId == "bk-pool-b")

        // When only paused pool exists, returns null
        assertNull(
            com.bukukredit.bukukredit.data.model.ByobPoolServer.pickForEmail(
                "klien@gmail.com",
                listOf(pausedPool)
            )
        )
    }

    @Test
    fun autoProvisioner_parsesDohIpv4AnswersIgnoringCnames() {
        val sampleDoh = """
            {
              "Status": 0,
              "Answer": [
                {"name": "firebaserules.googleapis.com.", "type": 5, "TTL": 300, "data": "googleapis.l.google.com."},
                {"name": "googleapis.l.google.com.", "type": 1, "TTL": 180, "data": "142.250.4.95"},
                {"name": "googleapis.l.google.com.", "type": 1, "TTL": 180, "data": "142.251.12.95"},
                {"name": "googleapis.l.google.com.", "type": 28, "TTL": 180, "data": "2404:6800:4003:c0f::5f"}
              ]
            }
        """.trimIndent()
        val ips = FirebaseTenantAutoProvisioner.parseDohAnswerIps(sampleDoh)
        assertEquals(listOf("142.250.4.95", "142.251.12.95"), ips)
    }

    @Test
    fun autoRecovery_detectsDeletedDatabaseAndDeletedProjectErrors() {
        val notFoundEx = com.google.firebase.firestore.FirebaseFirestoreException(
            "NOT_FOUND: The database (default) does not exist for project bk-toko-1234",
            com.google.firebase.firestore.FirebaseFirestoreException.Code.NOT_FOUND
        )
        assertTrue(FirestoreDatabaseAutoRecovery.isMissingDatabaseError(notFoundEx))

        val precondDbEx = com.google.firebase.firestore.FirebaseFirestoreException(
            "The Cloud Firestore database does not exist",
            com.google.firebase.firestore.FirebaseFirestoreException.Code.FAILED_PRECONDITION
        )
        assertTrue(FirestoreDatabaseAutoRecovery.isMissingDatabaseError(precondDbEx))

        val deniedEx = com.google.firebase.firestore.FirebaseFirestoreException(
            "Missing or insufficient permissions",
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        assertFalse(FirestoreDatabaseAutoRecovery.isMissingDatabaseError(deniedEx))

        val unavailableEx = com.google.firebase.firestore.FirebaseFirestoreException(
            "Failed to get document because the client is offline",
            com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE
        )
        assertFalse(FirestoreDatabaseAutoRecovery.isMissingDatabaseError(unavailableEx))

        assertTrue(FirestoreDatabaseAutoRecovery.isDeletedProjectOrAuthError("PROJECT_NOT_FOUND"))
        assertTrue(FirestoreDatabaseAutoRecovery.isDeletedProjectOrAuthError("API_KEY_INVALID: API key not valid"))
        assertFalse(FirestoreDatabaseAutoRecovery.isDeletedProjectOrAuthError("Network timeout"))
    }

    @Test
    fun autoProvisioner_buildsPrefixAndParsesCloudResourceManagerSearchResults() {
        assertEquals("bk-rayan-hadi-", FirebaseTenantAutoProvisioner.projectIdPrefixFor("Rayan Hadi"))
        assertEquals("bk-rayanhadisaput-", FirebaseTenantAutoProvisioner.projectIdPrefixFor("rayanhadisaputra@gmail.com"))

        val sampleCrmSearch = """
            {
              "projects": [
                {"name": "projects/987654321", "projectId": "bk-rayan-4821", "displayName": "Rayan Kredit", "state": "ACTIVE"},
                {"name": "projects/111222333", "projectId": "bk-rayan-1111", "displayName": "Old Deleted", "state": "DELETE_REQUESTED"},
                {"name": "projects/444555666", "projectId": "bk-rayan-2200", "displayName": "Rayan Backup", "state": "ACTIVE"}
              ]
            }
        """.trimIndent()
        val parsed = FirebaseTenantAutoProvisioner.parseCloudResourceManagerProjectsSearch(sampleCrmSearch)
        assertEquals(2, parsed.size)
        assertEquals("bk-rayan-2200", parsed[0].projectId)
        assertEquals("444555666", parsed[0].projectNumber)
        assertEquals("bk-rayan-4821", parsed[1].projectId)
        assertEquals("987654321", parsed[1].projectNumber)
    }

    @Test
    fun autoByobOrchestrator_allowsManualAndAutoClientProjectsWhileBlockingMaster() {
        assertTrue(AutoByobRegistrationOrchestrator.isAllowedClientByobProjectId("bk-rayan-4821"))
        assertTrue(AutoByobRegistrationOrchestrator.isAllowedClientByobProjectId("toko-rayan-kredit-2026"))
        assertFalse(AutoByobRegistrationOrchestrator.isAllowedClientByobProjectId(AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID))
        assertFalse(AutoByobRegistrationOrchestrator.isAllowedClientByobProjectId("INVALID_UPPER"))
        assertFalse(AutoByobRegistrationOrchestrator.isAllowedClientByobProjectId("ab"))
    }

    @Test
    fun authManager_formatsTenantUnauthorizedClientErrorCleanlyWithoutRawHttpMetadata() {
        val raw = "The supplied auth credential is incorrect, malformed or has expired. " +
            "[ Error getting access token from google.com, OAuth2 redirect uri is: " +
            "https://imperial-signer-281009.firebaseapp.com/__/auth/handler, response: " +
            "OAuth2TokenResponse{params: error=unauthorized_client&error_description=Unauthorized, " +
            "httpMetadata: HttpMetadata{status=401, cachePolicy=NO_CACHE, headers=HTTP/1.1 200 OK}} ]"

        val formatted = AuthManager.formatTenantAuthError(
            rawMessage = raw,
            projectId = "bukukredit-eb975",
            usedBrowserOAuth = true
        )
        assertTrue(formatted.contains("bukukredit-eb975"))
        assertTrue(formatted.contains("401 unauthorized_client"))
        assertFalse(formatted.contains("HttpMetadata"))
        assertFalse(formatted.contains("cachePolicy"))
    }

    @Test
    fun autoProvisioner_sanitizesProjectDisplayNameForCloudResourceManager() {
        val allowedPattern = Regex("^[A-Za-z0-9' !\\-]{4,30}$")

        val poolName = FirebaseTenantAutoProvisioner.sanitizeProjectDisplayName("Pool Auto-BYOB #1", "bk-pool-1234")
        assertEquals("Pool Auto-BYOB 1", poolName)
        assertTrue(allowedPattern.matches(poolName))

        val bulletName = FirebaseTenantAutoProvisioner.sanitizeProjectDisplayName(
            "Rayan • Toko Kredit (Cabang 1)",
            "bk-rayan-4821"
        )
        assertEquals("Rayan Toko Kredit Cabang 1", bulletName)
        assertTrue(allowedPattern.matches(bulletName))

        val tooShort = FirebaseTenantAutoProvisioner.sanitizeProjectDisplayName("ab", "bk-ab-1234")
        assertTrue(tooShort.length in 4..30)
        assertTrue(allowedPattern.matches(tooShort))

        val onlySymbols = FirebaseTenantAutoProvisioner.sanitizeProjectDisplayName("### ••• @@@", "bk-klien-99")
        assertTrue(onlySymbols.length in 4..30)
        assertTrue(allowedPattern.matches(onlySymbols))

        val tooLong = FirebaseTenantAutoProvisioner.sanitizeProjectDisplayName(
            "Super Panjang Nama Toko Kredit Elektronik Sejahtera Cabang Utama #99",
            "bk-toko-9999"
        )
        assertTrue(tooLong.length in 4..30)
        assertTrue(allowedPattern.matches(tooLong))
    }

    @Test
    fun byobPoolDiagnostics_evaluatesSyncAndPoolHealthAndFormatsReport() {
        assertEquals(
            DiagnosticSeverity.HEALTHY,
            ByobPoolSyncDiagnostics.evaluateSyncSeverity(
                networkOnline = true,
                manualOffline = false,
                quotaActive = false,
                masterAuthValid = true,
                masterReachable = true,
                hasPendingWrites = false
            )
        )
        assertEquals(
            DiagnosticSeverity.OFFLINE,
            ByobPoolSyncDiagnostics.evaluateSyncSeverity(
                networkOnline = false,
                manualOffline = false,
                quotaActive = false,
                masterAuthValid = true,
                masterReachable = false,
                hasPendingWrites = false
            )
        )
        assertEquals(
            DiagnosticSeverity.WARNING,
            ByobPoolSyncDiagnostics.evaluateSyncSeverity(
                networkOnline = true,
                manualOffline = false,
                quotaActive = false,
                masterAuthValid = true,
                masterReachable = true,
                hasPendingWrites = true
            )
        )

        val (healthyPoolSev, healthyPoolRec) = ByobPoolSyncDiagnostics.evaluatePoolServerResult(
            active = true,
            autoAssignNewUsers = true,
            reachable = true,
            rulesProtected = true,
            hasWebClientId = true
        )
        assertEquals(DiagnosticSeverity.HEALTHY, healthyPoolSev)
        assertNull(healthyPoolRec)

        val (unprotectedSev, unprotectedRec) = ByobPoolSyncDiagnostics.evaluatePoolServerResult(
            active = true,
            autoAssignNewUsers = true,
            reachable = true,
            rulesProtected = false,
            hasWebClientId = true
        )
        assertEquals(DiagnosticSeverity.WARNING, unprotectedSev)
        assertNotNull(unprotectedRec)

        val (unreachableSev, unreachableRec) = ByobPoolSyncDiagnostics.evaluatePoolServerResult(
            active = true,
            autoAssignNewUsers = true,
            reachable = false,
            rulesProtected = false,
            hasWebClientId = false,
            probeTitle = "Database Firestore Belum Dibuat"
        )
        assertEquals(DiagnosticSeverity.ERROR, unreachableSev)
        assertTrue(unreachableRec!!.contains("Firestore Database"))

        val samplePool = PoolServerDiagnosticResult(
            projectId = "bk-pool-1234",
            label = "Pool Auto-BYOB 1",
            databaseId = "(default)",
            active = true,
            autoAssignNewUsers = true,
            isReadyForAutoAssign = true,
            hasWebClientId = true,
            isMasterProjectCollision = false,
            reachable = true,
            rulesProtected = true,
            firebaseAppInitialized = true,
            latencyMs = 148L,
            statusTitle = "Terhubung & Terlindungi Rules",
            statusDetail = "OK",
            severity = DiagnosticSeverity.HEALTHY
        )
        assertEquals(
            DiagnosticSeverity.HEALTHY,
            ByobPoolSyncDiagnostics.classifyOverallSeverity(DiagnosticSeverity.HEALTHY, listOf(samplePool))
        )
        assertEquals(
            DiagnosticSeverity.WARNING,
            ByobPoolSyncDiagnostics.classifyOverallSeverity(DiagnosticSeverity.HEALTHY, emptyList())
        )
        assertEquals("148 ms", ByobPoolSyncDiagnostics.formatLatencyMs(148L))
        assertEquals("-", ByobPoolSyncDiagnostics.formatLatencyMs(null))

        val sampleSync = FirebaseSyncDiagnosticResult(
            networkOnline = true,
            transportLabel = "Wi-Fi Aktif",
            manualOfflineEnabled = false,
            quotaProtectionActive = false,
            masterProjectId = "imperial-signer-281009",
            masterDatabaseId = "(default)",
            masterAuthEmail = "saputragadel@gmail.com",
            masterAuthTokenValid = true,
            masterFirestoreReachable = true,
            masterLatencyMs = 95L,
            masterFromCache = false,
            masterHasPendingWrites = false,
            masterSyncDetail = "Tersinkron langsung",
            activeBackendLabel = "Server Utama (Master)",
            activeBackendProjectId = "imperial-signer-281009",
            activeBackendIsByob = false,
            activeTenantAuthSignedIn = true,
            liveServerPoolCount = 1,
            appPackageName = "com.bukukredit.bukukredit",
            signingSha1 = "AA:BB",
            signingSha256 = "CC:DD",
            severity = DiagnosticSeverity.HEALTHY
        )
        val report = ByobPoolSyncDiagnosticReport(
            executedAtMillis = 1_767_000_000_000L,
            overallSeverity = DiagnosticSeverity.HEALTHY,
            summaryHeadline = "Semua Koneksi & Sinkronisasi Sehat",
            summaryDetail = "1/1 server siap.",
            syncStatus = sampleSync,
            poolResults = listOf(samplePool),
            activePoolReadyCount = 1,
            totalPoolCount = 1
        )
        val text = report.toShareableTextReport()
        assertTrue(text.contains("bk-pool-1234"))
        assertTrue(text.contains("95 ms"))
        assertTrue(text.contains("148 ms"))
    }

    @Test
    fun realtimeSyncMonitor_resolvesDisconnectAndRecoveryBannerStates() {
        FirebaseRealtimeSyncMonitor.reset()

        val onlineSynced = SyncStatusInfo(
            connectionState = SyncConnectionState.ONLINE_SYNCED,
            isNetworkOnline = true,
            isManualOfflineMode = false,
            pendingWritesCount = 0,
            lastSyncedAtMillis = 1_767_000_000_000L
        )
        assertNull(
            FirebaseRealtimeSyncMonitor.resolveBannerModel(
                syncInfo = onlineSynced,
                isQuotaExhausted = false,
                signal = FirebaseRealtimeSyncSignal()
            )
        )

        // OS network lost -> NO_INTERNET banner
        val noNetBanner = FirebaseRealtimeSyncMonitor.resolveBannerModel(
            syncInfo = onlineSynced.copy(
                connectionState = SyncConnectionState.OFFLINE_LOCAL,
                isNetworkOnline = false,
                pendingWritesCount = 2,
                pendingSummary = "2 pembayaran"
            ),
            isQuotaExhausted = false,
            signal = FirebaseRealtimeSyncSignal()
        )
        assertNotNull(noNetBanner)
        assertEquals(FirebaseDisconnectionReason.NO_INTERNET, noNetBanner!!.reason)
        assertEquals(FirebaseSyncBannerSeverity.DISCONNECTED, noNetBanner.severity)
        assertEquals(2, noNetBanner.pendingWritesCount)

        // Device online, but Firestore listener failed -> SERVER_ERROR banner
        FirebaseRealtimeSyncMonitor.onListenerError(
            com.google.firebase.firestore.FirebaseFirestoreException(
                "Backend unavailable",
                com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE
            )
        )
        val serverErrBanner = FirebaseRealtimeSyncMonitor.resolveBannerModel(
            syncInfo = onlineSynced,
            isQuotaExhausted = false,
            signal = FirebaseRealtimeSyncMonitor.signal.value
        )
        assertNotNull(serverErrBanner)
        assertEquals(FirebaseDisconnectionReason.SERVER_ERROR, serverErrBanner!!.reason)
        assertTrue(serverErrBanner.title.contains("UNAVAILABLE"))

        // Server ack arrives -> automatically clears error and returns null (healthy)
        FirebaseRealtimeSyncMonitor.onSnapshotMetadata(isFromCache = false, hasPendingWrites = false)
        assertNull(
            FirebaseRealtimeSyncMonitor.resolveBannerModel(
                syncInfo = onlineSynced,
                isQuotaExhausted = false,
                signal = FirebaseRealtimeSyncMonitor.signal.value
            )
        )

        // Normal optimistic local write (e.g. Pay & Print) -> MUST NOT trigger CACHE_ONLY_DISCONNECTED
        FirebaseRealtimeSyncMonitor.onSnapshotMetadata(isFromCache = true, hasPendingWrites = true)
        assertNull(
            FirebaseRealtimeSyncMonitor.resolveBannerModel(
                syncInfo = onlineSynced,
                isQuotaExhausted = false,
                signal = FirebaseRealtimeSyncMonitor.signal.value
            )
        )

        // Subsequently serving cache-only while online (no pending writes) -> CACHE_ONLY_DISCONNECTED banner
        FirebaseRealtimeSyncMonitor.onSnapshotMetadata(isFromCache = true, hasPendingWrites = false)
        val cacheBanner = FirebaseRealtimeSyncMonitor.resolveBannerModel(
            syncInfo = onlineSynced,
            isQuotaExhausted = false,
            signal = FirebaseRealtimeSyncMonitor.signal.value
        )
        assertNotNull(cacheBanner)
        assertEquals(FirebaseDisconnectionReason.CACHE_ONLY_DISCONNECTED, cacheBanner!!.reason)

        // Quota exhausted takes priority over cache-only
        val quotaBanner = FirebaseRealtimeSyncMonitor.resolveBannerModel(
            syncInfo = onlineSynced,
            isQuotaExhausted = true,
            signal = FirebaseRealtimeSyncMonitor.signal.value
        )
        assertNotNull(quotaBanner)
        assertEquals(FirebaseDisconnectionReason.QUOTA_EXHAUSTED, quotaBanner!!.reason)
        assertEquals(FirebaseSyncBannerSeverity.QUOTA_PAUSED, quotaBanner.severity)

        FirebaseRealtimeSyncMonitor.reset()
    }

    @Test
    fun autoProvisioner_detectsUserProjectDeniedAndServicePropagation403Errors() {
        val userProjDeniedBody = """{"error":{"code":403,"message":"Caller does not have required permission to use project bk-pool-auto-byob-1980. Grant the caller the roles/serviceusage.serviceUsageConsumer role, or a custom role with the serviceusage.services.use permission (USER_PROJECT_DENIED)"}}"""
        assertTrue(FirebaseTenantAutoProvisioner.isUserProjectDeniedError(403, userProjDeniedBody))
        assertFalse(FirebaseTenantAutoProvisioner.isUserProjectDeniedError(404, userProjDeniedBody))
        assertFalse(FirebaseTenantAutoProvisioner.isUserProjectDeniedError(403, """{"error":{"message":"Permission denied"}}"""))

        val svcDisabledBody = """{"error":{"code":403,"message":"Firebase Management API has not been used in project 12345 before or it is disabled. (SERVICE_DISABLED)"}}"""
        assertTrue(FirebaseTenantAutoProvisioner.isServicePropagationError(403, svcDisabledBody))
        assertFalse(FirebaseTenantAutoProvisioner.isServicePropagationError(200, svcDisabledBody))
    }

    @Test
    fun authProbeAndFormatter_detectsConfigurationNotFoundReliably() {
        val ready = FirebaseTenantAutoProvisioner.classifyAuthProbeResponse(200, """{"kind":"identitytoolkit#CreateAuthUriResponse","registered":false}""")
        assertTrue(ready.isReady)
        assertEquals(FirebaseTenantAutoProvisioner.AuthProbeStatus.READY, ready.status)

        val notConfigured = FirebaseTenantAutoProvisioner.classifyAuthProbeResponse(
            400,
            """{"error":{"code":400,"message":"CONFIGURATION_NOT_FOUND"}}"""
        )
        assertFalse(notConfigured.isReady)
        assertEquals(FirebaseTenantAutoProvisioner.AuthProbeStatus.CONFIGURATION_NOT_FOUND, notConfigured.status)

        val badKey = FirebaseTenantAutoProvisioner.classifyAuthProbeResponse(
            400,
            """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","errors":[{"reason":"API_KEY_INVALID"}]}}"""
        )
        assertEquals(FirebaseTenantAutoProvisioner.AuthProbeStatus.API_KEY_INVALID, badKey.status)

        val rawErr = "An internal error has occurred. [ CONFIGURATION_NOT_FOUND ]"
        assertTrue(AuthManager.isAuthConfigurationNotFoundError(rawErr))
        val formatted = AuthManager.formatTenantAuthError(rawErr, "bk-pool-auto-byob-1148", usedBrowserOAuth = false)
        assertTrue(formatted.contains("bk-pool-auto-byob-1148"))
        assertTrue(formatted.contains("CONFIGURATION_NOT_FOUND"))
        assertTrue(AuthManager.isAuthConfigurationNotFoundError(formatted))

        val (authErrSev, authErrRec) = ByobPoolSyncDiagnostics.evaluatePoolServerResult(
            active = true,
            autoAssignNewUsers = true,
            reachable = false,
            rulesProtected = false,
            hasWebClientId = false,
            probeTitle = "Firebase Auth Belum Aktif (CONFIGURATION_NOT_FOUND)",
            authInitialized = false,
            authErrorCode = "CONFIGURATION_NOT_FOUND"
        )
        assertEquals(DiagnosticSeverity.ERROR, authErrSev)
        assertNotNull(authErrRec)
        assertTrue(authErrRec!!.contains("CONFIGURATION_NOT_FOUND"))
    }

    @Test
    fun projectCleanupEngine_guardsMasterProjectAndClassifiesDeleteResponses() {
        assertFalse(FirebaseProjectCleanupEngine.isDeletableExternalProject(AutoByobRegistrationOrchestrator.MASTER_PROJECT_ID))
        assertFalse(FirebaseProjectCleanupEngine.isDeletableExternalProject("IMPERIAL-SIGNER-281009"))
        assertFalse(FirebaseProjectCleanupEngine.isDeletableExternalProject(""))
        assertFalse(FirebaseProjectCleanupEngine.isDeletableExternalProject("../bad"))
        assertTrue(FirebaseProjectCleanupEngine.isDeletableExternalProject("bk-pool-auto-byob-1148"))

        val deletedOk = FirebaseProjectCleanupEngine.classifyProjectDeleteHttpResult(
            projectId = "bk-pool-auto-byob-1148",
            httpCode = 200,
            responseBody = """{"name":"operations/delete-123","done":true}""",
            databaseDeleted = true
        )
        assertTrue(deletedOk.projectDeleted)
        assertFalse(deletedOk.alreadyAbsent)

        val alreadyDeleted = FirebaseProjectCleanupEngine.classifyProjectDeleteHttpResult(
            projectId = "bk-pool-auto-byob-1148",
            httpCode = 404,
            responseBody = """{"error":{"code":404,"message":"Requested entity was not found (NOT_FOUND)"}}""",
            databaseDeleted = true
        )
        assertTrue(alreadyDeleted.projectDeleted)
        assertTrue(alreadyDeleted.alreadyAbsent)

        val forbidden = FirebaseProjectCleanupEngine.classifyProjectDeleteHttpResult(
            projectId = "bk-pool-auto-byob-1148",
            httpCode = 403,
            responseBody = """{"error":{"code":403,"message":"PERMISSION_DENIED"}}""",
            databaseDeleted = false
        )
        assertFalse(forbidden.projectDeleted)
        assertTrue(forbidden.detail.contains("403"))

        assertTrue(FirebaseProjectCleanupEngine.USER_WORKSPACE_SUBCOLLECTIONS.contains("customers"))
        assertTrue(FirebaseProjectCleanupEngine.USER_WORKSPACE_SUBCOLLECTIONS.contains("credits"))
        assertTrue(FirebaseProjectCleanupEngine.USER_WORKSPACE_SUBCOLLECTIONS.contains("payments"))
        assertTrue(FirebaseProjectCleanupEngine.USER_WORKSPACE_SUBCOLLECTIONS.contains("products"))
        assertTrue(FirebaseProjectCleanupEngine.USER_WORKSPACE_SUBCOLLECTIONS.contains("storeConfig"))
        assertEquals(15, FirebaseProjectCleanupEngine.USER_WORKSPACE_SUBCOLLECTIONS.size)
    }
}
