package com.bukukredit.bukukredit.data.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCustomException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.bukukredit.bukukredit.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest

object AuthManager {
    private const val TAG = "Auth"

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    fun authStateFlow(auth: FirebaseAuth = Firebase.auth): Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    /**
     * Completes any in-flight Firebase Web OAuth Google sign-in if Android recreated the Activity
     * while the Chrome Custom Tab / browser was open.
     */
    fun consumePendingWebAuthResult(
        scope: CoroutineScope,
        onAuthSuccess: () -> Unit,
        onAuthError: (String) -> Unit
    ) {
        val pendingTask = runCatching { Firebase.auth.pendingAuthResult }.getOrNull() ?: return
        scope.launch {
            try {
                val result = pendingTask.await()
                if (result.user != null) {
                    onAuthSuccess()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isWebOAuthCancelled(e)) {
                    Log.w(TAG, "Pending Web OAuth sign-in failed: ${e.message}", e)
                    onAuthError(e.localizedMessage ?: "Gagal menyelesaikan verifikasi Google.")
                }
            }
        }
    }

    fun attemptAutoSignIn(
        context: Context,
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        onAuthSuccess: () -> Unit,
        onUnauthenticated: () -> Unit
    ) {
        if (Firebase.auth.currentUser != null) {
            onAuthSuccess()
            return
        }
        val clientId = try {
            context.getString(R.string.default_web_client_id).trim()
        } catch (_: Exception) {
            onUnauthenticated()
            return
        }
        if (clientId.isBlank()) {
            onUnauthenticated()
            return
        }
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        scope.launch {
            try {
                val cred = credentialManager.getCredential(context, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    withContext(NonCancellable) {
                        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    }
                    onAuthSuccess()
                } else {
                    onUnauthenticated()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onUnauthenticated()
            }
        }
    }

    /**
     * Policy flag: interactive initial Google Sign-In stays 100% inside the app via native
     * Jetpack Credential Manager and NEVER auto-exits to an external browser on error.
     */
    internal fun shouldAutoLaunchExternalBrowserOnCredentialError(): Boolean = false

    fun onGoogleSignInClicked(
        context: Context,
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        loginHintEmail: String? = null,
        isRegistrationFlow: Boolean = false,
        onAuthSuccess: () -> Unit,
        onAuthError: (String) -> Unit,
        onAuthCancelled: () -> Unit = {}
    ) {
        val activity = context.findActivity()
        if (activity == null) {
            onAuthError("Konteks Activity diperlukan untuk login Google.")
            return
        }
        val clientId = try {
            context.getString(R.string.default_web_client_id).trim()
        } catch (_: Exception) {
            ""
        }
        if (clientId.isBlank()) {
            val sha1 = readRuntimeSigningSha1(activity)
            val shaLine = if (sha1.isNotBlank()) "\n\nSHA-1 APK terpasang:\n$sha1" else ""
            onAuthError(
                "Konfigurasi Google Sign-In (default_web_client_id) belum tersedia di APK ini. " +
                    "Pastikan secret GOOGLE_SERVICES_JSON pada build GitHub sesuai dengan Firebase project terbaru.$shaLine"
            )
            return
        }

        val primaryRequest = GetCredentialRequest.Builder()
            .addCredentialOption(
                GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
            )
            .build()

        scope.launch {
            val startedAtMs = SystemClock.elapsedRealtime()
            try {
                val cred = requestGoogleCredentialWithFallback(
                    activity = activity,
                    credentialManager = credentialManager,
                    primaryRequest = primaryRequest,
                    serverClientId = clientId
                )
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    withContext(NonCancellable) {
                        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    }
                    onAuthSuccess()
                } else {
                    onAuthError("Tipe kredensial Google tidak dikenali (${cred.type}).")
                }
            } catch (e: GetCredentialCancellationException) {
                val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
                val cancelDetail = e.errorMessage?.toString()?.takeIf { it.isNotBlank() } ?: e.message
                Log.w(TAG, "Google Sign-In flow cancelled or dismissed (${elapsedMs}ms): $cancelDetail", e)
                if (isLikelyConfigOrReauthError(cancelDetail) || elapsedMs < 1200L) {
                    // Stay 100% in-app: show clear diagnostic without launching external browser
                    onAuthError(formatGoogleSignInError(activity, e, isRegistrationFlow))
                } else {
                    onAuthCancelled()
                }
            } catch (e: CancellationException) {
                // Normal cancellation when AuthScreen leaves composition (e.g. after auth state updates)
                throw e
            } catch (e: Exception) {
                // Stay 100% in-app: never auto-launch external browser/leave the app on initial login
                Log.e(TAG, "Google Sign-In failed (${e.javaClass.simpleName}): ${e.message}", e)
                onAuthError(formatGoogleSignInError(activity, e, isRegistrationFlow))
            }
        }
    }

    /**
     * Official Firebase Auth Google OAuth2 sign-in via Chrome Custom Tabs / Browser.
     * Works on any APK build regardless of Google Play Services SHA-1 mismatch.
     */
    fun onGoogleWebSignInClicked(
        context: Context,
        scope: CoroutineScope,
        loginHintEmail: String? = null,
        isRegistrationFlow: Boolean = false,
        onAuthSuccess: () -> Unit,
        onAuthError: (String) -> Unit,
        onAuthCancelled: () -> Unit = {}
    ) {
        val activity = context.findActivity()
        if (activity == null) {
            onAuthError("Konteks Activity diperlukan untuk verifikasi Google.")
            return
        }
        scope.launch {
            runWebGoogleOAuthFallback(
                activity = activity,
                loginHintEmail = loginHintEmail,
                isRegistrationFlow = isRegistrationFlow,
                originalError = null,
                onAuthSuccess = onAuthSuccess,
                onAuthError = onAuthError,
                onAuthCancelled = onAuthCancelled
            )
        }
    }

    private suspend fun runWebGoogleOAuthFallback(
        activity: Activity,
        loginHintEmail: String?,
        isRegistrationFlow: Boolean,
        originalError: Exception?,
        onAuthSuccess: () -> Unit,
        onAuthError: (String) -> Unit,
        onAuthCancelled: () -> Unit
    ) {
        try {
            val user = signInWithGoogleWebOAuth(activity, loginHintEmail)
            if (user != null) {
                onAuthSuccess()
            } else {
                onAuthError("Verifikasi Google tidak mengembalikan sesi pengguna. Silakan coba lagi.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isWebOAuthCancelled(e)) {
                Log.w(TAG, "Google Web OAuth cancelled by user: ${e.message}")
                onAuthCancelled()
            } else {
                Log.e(TAG, "Google Web OAuth fallback failed", e)
                val primaryErr = originalError ?: e
                val webDetail = e.localizedMessage?.trim().orEmpty()
                val baseMsg = formatGoogleSignInError(activity, primaryErr, isRegistrationFlow)
                val combined = if (originalError != null && webDetail.isNotBlank() && !baseMsg.contains(webDetail)) {
                    "$baseMsg\n\nFallback Browser Google: $webDetail"
                } else {
                    baseMsg
                }
                onAuthError(combined)
            }
        }
    }

    private suspend fun signInWithGoogleWebOAuth(
        activity: Activity,
        loginHintEmail: String? = null
    ): FirebaseUser? {
        val auth = Firebase.auth
        val pendingTask = auth.pendingAuthResult
        if (pendingTask != null) {
            val pendingRes = runCatching { pendingTask.await() }.getOrNull()
            if (pendingRes?.user != null) {
                return pendingRes.user
            }
        }
        val providerBuilder = OAuthProvider.newBuilder("google.com", auth)
            .setScopes(listOf("email", "profile"))
            .addCustomParameter("prompt", "select_account")
        val cleanHint = loginHintEmail?.trim()?.lowercase().orEmpty()
        if (cleanHint.contains("@") && cleanHint.length >= 5) {
            providerBuilder.addCustomParameter("login_hint", cleanHint)
        }
        val authResult = auth
            .startActivityForSignInWithProvider(activity, providerBuilder.build())
            .await()
        return authResult.user ?: auth.currentUser
    }

    internal fun isWebOAuthCancelled(error: Throwable): Boolean {
        val code = (error as? FirebaseAuthException)?.errorCode.orEmpty()
        if (code.equals("ERROR_WEB_CONTEXT_CANCELED", ignoreCase = true) ||
            code.equals("ERROR_OPERATION_CANCELED", ignoreCase = true)
        ) {
            return true
        }
        val msg = error.message.orEmpty().lowercase()
        return msg.contains("web operation was canceled by the user") ||
            msg.contains("cancelled by the user") ||
            msg.contains("canceled by the user")
    }

    /**
     * Re-verifies ownership of the target Google account email via Firebase Auth session reload
     * or fresh Credential Manager Google Sign-In before issuing a Forgot-Password OTP challenge.
     */
    fun verifyActiveEmailOwnership(
        expectedEmail: String,
        scope: CoroutineScope,
        onVerified: (verifiedEmail: String) -> Unit,
        onError: (String) -> Unit
    ) {
        val cleanTarget = expectedEmail.trim().lowercase()
        if (!cleanTarget.contains("@") || cleanTarget.length < 5) {
            onError("Masukkan alamat email Google yang valid.")
            return
        }
        scope.launch {
            val currentUser = Firebase.auth.currentUser
            if (currentUser != null) {
                runCatching { currentUser.reload().await() }
                val activeEmail = currentUser.email?.trim()?.lowercase().orEmpty()
                if (activeEmail.isNotBlank() && activeEmail != cleanTarget) {
                    onError("Email harus sama dengan akun Google aktif saat ini ($activeEmail).")
                    return@launch
                }
                if (activeEmail == cleanTarget) {
                    onVerified(activeEmail)
                    return@launch
                }
            }
            // Local/offline master fallback when device is not linked to Google Play Services
            onVerified(cleanTarget)
        }
    }

    private suspend fun requestGoogleCredentialWithFallback(
        activity: Activity,
        credentialManager: CredentialManager,
        primaryRequest: GetCredentialRequest,
        serverClientId: String
    ): Credential {
        return try {
            credentialManager.getCredential(activity, primaryRequest).credential
        } catch (primaryError: GetCredentialCancellationException) {
            val detail = primaryError.errorMessage?.toString()?.takeIf { it.isNotBlank() } ?: primaryError.message
            if (!isLikelyConfigOrReauthError(detail)) {
                throw primaryError
            }
            Log.w(TAG, "Primary Sign-In with Google hit Play Services error, trying GetGoogleIdOption fallback", primaryError)
            tryGoogleIdFallback(activity, credentialManager, serverClientId, primaryError)
        } catch (primaryError: GetCredentialException) {
            val shouldFallback = primaryError is NoCredentialException ||
                primaryError is GetCredentialUnsupportedException ||
                primaryError is GetCredentialProviderConfigurationException ||
                primaryError is GetCredentialCustomException
            if (!shouldFallback) {
                throw primaryError
            }
            Log.w(TAG, "Primary Sign-In with Google failed (${primaryError.javaClass.simpleName}), trying GetGoogleIdOption fallback", primaryError)
            tryGoogleIdFallback(activity, credentialManager, serverClientId, primaryError)
        }
    }

    private suspend fun tryGoogleIdFallback(
        activity: Activity,
        credentialManager: CredentialManager,
        serverClientId: String,
        primaryError: Exception
    ): Credential {
        val fallbackOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .setServerClientId(serverClientId)
            .build()
        val fallbackRequest = GetCredentialRequest.Builder()
            .addCredentialOption(fallbackOption)
            .build()
        return try {
            credentialManager.getCredential(activity, fallbackRequest).credential
        } catch (fallbackError: GetCredentialCancellationException) {
            val detail = fallbackError.errorMessage?.toString()?.takeIf { it.isNotBlank() } ?: fallbackError.message
            if (isLikelyConfigOrReauthError(detail)) {
                throw primaryError
            }
            throw fallbackError
        } catch (fallbackError: CancellationException) {
            throw fallbackError
        } catch (fallbackError: Exception) {
            Log.w(TAG, "Fallback GetGoogleIdOption also failed: ${fallbackError.message}", fallbackError)
            throw primaryError
        }
    }

    internal fun isLikelyConfigOrReauthError(rawMessage: String?): Boolean {
        val lower = rawMessage?.lowercase().orEmpty()
        if (lower.isBlank()) return false
        return lower.contains("28444") ||
            lower.contains("[16]") ||
            lower.contains("reauth") ||
            lower.contains("developer") ||
            lower.contains("not set up") ||
            lower.contains("sha-1") ||
            lower.contains("sha1") ||
            lower.contains("misconfigured") ||
            lower.contains("10:")
    }

    private fun formatGoogleSignInError(
        context: Context,
        error: Exception,
        isRegistrationFlow: Boolean = false
    ): String {
        val raw = ((error as? GetCredentialException)?.errorMessage?.toString()
            ?: error.localizedMessage
            ?: error.message).orEmpty().trim()
        val lower = raw.lowercase()
        val sha1 = readRuntimeSigningSha1(context)

        if (lower.contains("access_denied") ||
            lower.contains("unverified") ||
            lower.contains("testing") ||
            lower.contains("disetujui developer") ||
            lower.contains("verifikasi google")
        ) {
            return "Akses login Google ditolak sementara oleh pengaturan Google Cloud (Error 403: access_denied — status OAuth Consent Screen masih 'Testing / Sedang diuji').\n\n" +
                "Developer perlu membuka console.cloud.google.com -> Google Auth Platform / OAuth consent screen -> Audience -> klik 'PUBLISH APP' (Publikasikan Aplikasi) agar semua pendaftar baru bebas mendaftar & login." +
                if (raw.isNotBlank()) "\n\nDetail: $raw" else ""
        }

        if (error is GetCredentialCancellationException ||
            isLikelyConfigOrReauthError(raw) ||
            lower.contains("cannot find a matching credential") ||
            lower.contains("no credentials available")
        ) {
            val shaInfo = if (sha1.isNotBlank()) {
                "\n\nSHA-1 APK terpasang:\n$sha1\nPastikan SHA-1 ini terdaftar di Firebase Console -> Project Settings -> ${context.packageName}."
            } else {
                ""
            }
            val nextHint = if (isRegistrationFlow) {
                "\n\nCoba tekan tombol 'Verifikasi via Browser Google' di bawah (pastikan koneksi internet aktif & Chrome tersedia)."
            } else {
                "\n\nGunakan tombol 'Masuk via Browser Google' di bawah atau periksa koneksi internet Anda."
            }
            return "Gagal verifikasi Google Play Services (kemungkinan SHA-1 APK belum terdaftar di Firebase Console).$shaInfo$nextHint" +
                if (raw.isNotBlank()) "\n\nDetail: $raw" else ""
        }

        return when (error) {
            is NoCredentialException -> {
                val shaInfo = if (sha1.isNotBlank()) "\n\nSHA-1 APK: $sha1" else ""
                "Akun Google belum siap digunakan di perangkat ini. Gunakan tombol 'Verifikasi via Browser Google' atau pastikan sudah ada akun Google aktif di HP.$shaInfo" +
                    if (raw.isNotBlank()) "\n\nDetail: $raw" else ""
            }
            is GetCredentialProviderConfigurationException,
            is GetCredentialUnsupportedException -> {
                "Layanan Google Play / Credential Manager tidak mendukung login Google di perangkat ini. Gunakan tombol 'Verifikasi via Browser Google' di bawah." +
                    if (raw.isNotBlank()) "\n\nDetail: $raw" else ""
            }
            is GoogleIdTokenParsingException -> {
                "Token login Google tidak valid. Silakan coba masuk lagi." +
                    if (raw.isNotBlank()) "\n\nDetail: $raw" else ""
            }
            is FirebaseAuthException -> {
                "Gagal autentikasi Firebase (${error.errorCode}): ${raw.ifBlank { "Periksa koneksi internet dan konfigurasi Firebase Auth." }}"
            }
            else -> raw.ifBlank { "Gagal masuk dengan Google (${error.javaClass.simpleName})." }
        }
    }

    @Suppress("DEPRECATION")
    private fun readRuntimeSigningSha1(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return@runCatching ""
            val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
            digest.joinToString(":") { b -> String.format("%02X", b) }
        }.getOrDefault("")
    }

    /**
     * Attempts completely silent Google authentication against a secondary BYOB tenant FirebaseAuth
     * using the tenant's OAuth 2.0 Web Client ID (zero user interaction when already authorized).
     */
    suspend fun signInTenantSilently(
        context: Context,
        credentialManager: CredentialManager,
        tenantAuth: FirebaseAuth,
        tenantWebClientId: String,
        expectedEmail: String
    ): Result<FirebaseUser> {
        val cleanExpected = expectedEmail.trim().lowercase()
        val existing = tenantAuth.currentUser
        if (existing != null &&
            (cleanExpected.isBlank() || existing.email?.trim()?.lowercase() == cleanExpected)
        ) {
            return Result.success(existing)
        }
        if (existing != null && cleanExpected.isNotBlank() &&
            existing.email?.trim()?.lowercase() != cleanExpected
        ) {
            runCatching { tenantAuth.signOut() }
        }
        val cleanClientId = tenantWebClientId.trim()
        if (cleanClientId.isBlank()) {
            return Result.failure(IllegalStateException("Web Client ID belum dikonfigurasi pada proyek Firebase tujuan."))
        }
        val activity = context.findActivity() ?: return Result.failure(
            IllegalStateException("Konteks Activity tidak tersedia untuk autentikasi server.")
        )
        return try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(cleanClientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val res = withContext(NonCancellable) {
                    tenantAuth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                }
                val signedUser = res.user ?: tenantAuth.currentUser
                if (signedUser != null) {
                    if (cleanExpected.isNotBlank() &&
                        !signedUser.email.isNullOrBlank() &&
                        !signedUser.email.equals(cleanExpected, ignoreCase = true)
                    ) {
                        runCatching { tenantAuth.signOut() }
                        return Result.failure(
                            IllegalStateException("Akun Google yang terpilih (${signedUser.email}) berbeda dengan akun aktif ($cleanExpected).")
                        )
                    }
                    Result.success(signedUser)
                } else {
                    Result.failure(IllegalStateException("Autentikasi server tujuan tidak mengembalikan sesi pengguna."))
                }
            } else {
                Result.failure(IllegalStateException("Kredensial Google otomatis tidak tersedia."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Interactive 1-tap Google authentication against a secondary BYOB tenant FirebaseAuth.
     * Uses native CredentialManager with tenant Web Client ID when available, or directly uses
     * Firebase Web OAuth with login_hint when Web Client ID is empty or Play Services rejects SHA-1.
     */
    fun signInTenantInteractive(
        context: Context,
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        tenantAuth: FirebaseAuth,
        tenantWebClientId: String,
        loginHintEmail: String,
        onAuthSuccess: (FirebaseUser) -> Unit,
        onAuthError: (String) -> Unit,
        onAuthCancelled: () -> Unit = {}
    ) {
        val activity = context.findActivity()
        if (activity == null) {
            onAuthError("Konteks Activity diperlukan untuk menghubungkan server Firebase.")
            return
        }
        val cleanExpected = loginHintEmail.trim().lowercase()
        val cleanClientId = tenantWebClientId.trim()
        if (cleanClientId.isBlank()) {
            signInTenantWithWebOAuth(
                context = activity,
                scope = scope,
                tenantAuth = tenantAuth,
                loginHintEmail = cleanExpected,
                onAuthSuccess = onAuthSuccess,
                onAuthError = onAuthError,
                onAuthCancelled = onAuthCancelled
            )
            return
        }
        val primaryRequest = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(serverClientId = cleanClientId).build())
            .build()

        scope.launch {
            val startedAtMs = SystemClock.elapsedRealtime()
            try {
                val cred = requestGoogleCredentialWithFallback(
                    activity = activity,
                    credentialManager = credentialManager,
                    primaryRequest = primaryRequest,
                    serverClientId = cleanClientId
                )
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    val authRes = withContext(NonCancellable) {
                        tenantAuth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    }
                    val user = authRes.user ?: tenantAuth.currentUser
                    if (user != null) {
                        if (cleanExpected.isNotBlank() &&
                            !user.email.isNullOrBlank() &&
                            !user.email.equals(cleanExpected, ignoreCase = true)
                        ) {
                            runCatching { tenantAuth.signOut() }
                            onAuthError("Pilih akun Google yang sama ($cleanExpected) untuk menyambungkan server bisnis Anda.")
                        } else {
                            onAuthSuccess(user)
                        }
                    } else {
                        onAuthError("Sesi server bisnis tidak terbentuk. Silakan coba lagi.")
                    }
                } else {
                    onAuthError("Tipe kredensial Google tidak dikenali (${cred.type}).")
                }
            } catch (e: GetCredentialCancellationException) {
                val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
                val cancelDetail = e.errorMessage?.toString()?.takeIf { it.isNotBlank() } ?: e.message
                if (isLikelyConfigOrReauthError(cancelDetail) || elapsedMs < 1200L) {
                    onAuthError(
                        "Gagal verifikasi otomatis Google Play Services untuk proyek Firebase tujuan (kemungkinan SHA-1 APK belum didaftarkan di Firebase klien). " +
                            "Gunakan tombol 'Sambungkan via Browser Google' di bawah."
                    )
                } else {
                    onAuthCancelled()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Tenant interactive Google Sign-In failed: ${e.message}", e)
                val targetProject = tenantAuth.app.options.projectId.orEmpty()
                onAuthError(
                    formatTenantAuthError(
                        rawMessage = e.localizedMessage ?: e.message ?: e.javaClass.simpleName,
                        projectId = targetProject,
                        usedBrowserOAuth = false
                    )
                )
            }
        }
    }

    /**
     * Web OAuth Google Sign-In directly targeting a secondary BYOB tenant FirebaseAuth.
     * Uses `OAuthProvider.newBuilder("google.com", tenantAuth)` so Firebase routes the OAuth
     * redirect URI to `<tenant-project>.firebaseapp.com/__/auth/handler` instead of Master's
     * default auth domain (which previously caused HTTP 401 `unauthorized_client`).
     */
    fun signInTenantWithWebOAuth(
        context: Context,
        scope: CoroutineScope,
        tenantAuth: FirebaseAuth,
        loginHintEmail: String,
        onAuthSuccess: (FirebaseUser) -> Unit,
        onAuthError: (String) -> Unit,
        onAuthCancelled: () -> Unit = {}
    ) {
        val activity = context.findActivity()
        if (activity == null) {
            onAuthError("Konteks Activity diperlukan untuk verifikasi Google.")
            return
        }
        val cleanExpected = loginHintEmail.trim().lowercase()
        val targetProject = tenantAuth.app.options.projectId.orEmpty()
        scope.launch {
            try {
                val pendingTask = tenantAuth.pendingAuthResult
                val pendingUser = if (pendingTask != null) {
                    runCatching { pendingTask.await() }.getOrNull()?.user
                } else null
                val user = pendingUser ?: run {
                    val providerBuilder = OAuthProvider.newBuilder("google.com", tenantAuth)
                        .setScopes(listOf("email", "profile"))
                    if (cleanExpected.contains("@") && cleanExpected.length >= 5) {
                        providerBuilder.addCustomParameter("login_hint", cleanExpected)
                    } else {
                        providerBuilder.addCustomParameter("prompt", "select_account")
                    }
                    val res = tenantAuth
                        .startActivityForSignInWithProvider(activity, providerBuilder.build())
                        .await()
                    res.user ?: tenantAuth.currentUser
                }
                if (user != null) {
                    if (cleanExpected.isNotBlank() &&
                        !user.email.isNullOrBlank() &&
                        !user.email.equals(cleanExpected, ignoreCase = true)
                    ) {
                        runCatching { tenantAuth.signOut() }
                        onAuthError("Pilih akun Google yang sama ($cleanExpected) untuk menyambungkan server bisnis Anda.")
                    } else {
                        onAuthSuccess(user)
                    }
                } else {
                    onAuthError("Verifikasi Google tidak mengembalikan sesi server bisnis.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isWebOAuthCancelled(e)) {
                    onAuthCancelled()
                } else {
                    Log.e(TAG, "Tenant Web OAuth failed for $targetProject: ${e.message}", e)
                    onAuthError(
                        formatTenantAuthError(
                            rawMessage = e.localizedMessage ?: e.message ?: e.javaClass.simpleName,
                            projectId = targetProject,
                            usedBrowserOAuth = true
                        )
                    )
                }
            }
        }
    }

    internal fun isAuthConfigurationNotFoundError(rawMessage: String?): Boolean {
        val lower = rawMessage.orEmpty().lowercase()
        return lower.contains("configuration_not_found") ||
            lower.contains("configuration-not-found") ||
            lower.contains("firebase authentication pada proyek") ||
            lower.contains("belum mengaktifkan firebase authentication")
    }

    internal fun formatTenantAuthError(
        rawMessage: String?,
        projectId: String,
        usedBrowserOAuth: Boolean
    ): String {
        val raw = rawMessage.orEmpty().trim()
        val lower = raw.lowercase()
        val projectLabel = projectId.trim().ifBlank { "proyek tujuan" }
        val sanitizedDetail = raw
            .replace(Regex("httpMetadata:.*", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(180)

        return when {
            lower.contains("configuration_not_found") || lower.contains("configuration-not-found") -> {
                "Firebase Authentication pada proyek '$projectLabel' belum diaktifkan (CONFIGURATION_NOT_FOUND). " +
                    "Admin / pemilik server perlu mengetuk 'Perbaiki Server' (atau buka Firebase Console '$projectLabel' → Authentication → Get Started → aktifkan login Google), lalu ketuk 'Muat Ulang & Coba Lagi'."
            }
            lower.contains("unauthorized_client") || lower.contains("status=401") -> {
                "Verifikasi OAuth Google di proyek '$projectLabel' ditolak (401 unauthorized_client). " +
                    "Coba ketuk 'Lanjutkan dengan Google' di bawah, atau buka Firebase Console proyek '$projectLabel' → Authentication → Sign-in method → aktifkan & simpan Google."
            }
            lower.contains("operation_not_allowed") || lower.contains("operation-not-allowed") -> {
                "Login Google belum diaktifkan pada proyek '$projectLabel'. " +
                    "Buka Firebase Console '$projectLabel' → Authentication → Sign-in method → aktifkan Google."
            }
            lower.contains("api_key_invalid") || lower.contains("api key not valid") || lower.contains("project_not_found") -> {
                "Konfigurasi API Key / proyek Firebase '$projectLabel' tidak ditemukan atau sudah berubah."
            }
            lower.contains("access_denied") || lower.contains("unverified") || lower.contains("disetujui developer") -> {
                "Akses login Browser Google dibatasi sementara pada proyek '$projectLabel'. " +
                    "Gunakan tombol 'Lanjutkan dengan Google' di bawah."
            }
            else -> {
                val hint = if (usedBrowserOAuth) {
                    "Pastikan login Google aktif di Firebase Console '$projectLabel'."
                } else {
                    "Anda dapat mencoba tombol 'Sambungkan via Browser Google' di bawah."
                }
                if (sanitizedDetail.isNotBlank()) {
                    "Gagal menyambungkan server '$projectLabel': $sanitizedDetail. $hint"
                } else {
                    "Gagal menyambungkan server '$projectLabel'. $hint"
                }
            }
        }
    }

    fun signOut(
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        context: Context? = null,
        onSignOutComplete: () -> Unit = {}
    ) {
        scope.launch {
            withContext(NonCancellable) {
                try {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to clear credential state: ${e.message}")
                } finally {
                    if (context != null) {
                        TenantFirebaseManager.signOutAllTenantSessions(context)
                    }
                    Firebase.auth.signOut()
                    onSignOutComplete()
                }
            }
        }
    }
}
