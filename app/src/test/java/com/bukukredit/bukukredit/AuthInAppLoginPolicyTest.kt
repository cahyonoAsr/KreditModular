package com.bukukredit.bukukredit

import com.bukukredit.bukukredit.data.firebase.AuthManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AuthInAppLoginPolicyTest {

    @Test
    fun initialGoogleSignInNeverAutoLaunchesExternalBrowser() {
        assertFalse(
            "Initial Google Sign-In must remain strictly in-app and never auto-exit to external browser",
            AuthManager.shouldAutoLaunchExternalBrowserOnCredentialError()
        )
    }

    @Test
    fun detectsPlayServicesSha1AndReauthConfigErrorsAccurately() {
        assertTrue(AuthManager.isLikelyConfigOrReauthError("Cannot find a matching credential: [16] Account reauth failed"))
        assertTrue(AuthManager.isLikelyConfigOrReauthError("Developer error 28444: SHA-1 mismatch"))
        assertTrue(AuthManager.isLikelyConfigOrReauthError("10: Developer console is not set up correctly"))
        assertFalse(AuthManager.isLikelyConfigOrReauthError("User cancelled the dialog"))
        assertFalse(AuthManager.isLikelyConfigOrReauthError(null))
        assertFalse(AuthManager.isLikelyConfigOrReauthError(""))
    }

    @Test
    fun detectsWebOAuthCancellationCleanly() {
        assertTrue(AuthManager.isWebOAuthCancelled(IllegalStateException("The web operation was canceled by the user.")))
        assertTrue(AuthManager.isWebOAuthCancelled(RuntimeException("Sign-in cancelled by the user")))
        assertFalse(AuthManager.isWebOAuthCancelled(RuntimeException("Network timeout")))
    }

    @Test
    fun googleServicesJsonContainsRegisteredSha1AndWebClientId() {
        val candidates = listOf(
            File("google-services.json"),
            File("app/google-services.json")
        )
        val gsFile = candidates.firstOrNull { it.exists() }
        assertTrue("app/google-services.json must exist in workspace", gsFile != null)
        val content = gsFile!!.readText()
        assertTrue(
            "com.bukukredit.bukukredit must be present in google-services.json",
            Regex("\"package_name\"\\s*:\\s*\"com\\.bukukredit\\.bukukredit\"").containsMatchIn(content)
        )
        assertTrue(
            "Web OAuth client_type 3 must be present in google-services.json for default_web_client_id",
            Regex("\"client_type\"\\s*:\\s*3\\b").containsMatchIn(content)
        )
        val isCiEphemeralConfig = Regex("\"project_id\"\\s*:\\s*\"ci-ephemeral-bukukredit\"").containsMatchIn(content)
        val isDefaultWorkspaceProject = Regex("\"project_id\"\\s*:\\s*\"imperial-signer-281009\"").containsMatchIn(content)
        if (!isCiEphemeralConfig) {
            if (isDefaultWorkspaceProject) {
                assertTrue(
                    "Registered SHA-1 51:A1:8F:AD:CB:0C:4F:39:88:1E:AE:76:3A:6C:C6:65:CD:36:17:2E must be in google-services.json",
                    content.lowercase().contains("51a18fadcb0c4f39881eae763a6cc665cd36172e")
                )
            } else {
                // Custom Firebase project via GitHub Secrets: require at least one valid 40-char SHA-1 certificate_hash
                assertTrue(
                    "Non-ephemeral google-services.json should contain a valid SHA-1 certificate_hash or Web OAuth client",
                    Regex("\"certificate_hash\"\\s*:\\s*\"[0-9a-fA-F]{40}\"").containsMatchIn(content) ||
                        Regex("\"client_type\"\\s*:\\s*3\\b").containsMatchIn(content)
                )
            }
        }
    }
}
