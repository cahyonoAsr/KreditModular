package com.bukukredit.bukukredit

import com.bukukredit.bukukredit.data.model.AppUpdateRelease
import com.bukukredit.bukukredit.service.AppUpdateDownloader
import com.bukukredit.bukukredit.ui.screens.extractVersionNameFromApkFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateReleaseTest {

    @Test
    fun `exact same version name and code is hidden as not newer`() {
        val release = AppUpdateRelease(
            id = "rel1",
            versionName = "2.45.0-hybrid",
            versionCode = 61,
            active = true
        )
        assertTrue(release.isSameInstalledVersion(61, "2.45.0-hybrid"))
        assertFalse(release.isNewerThan(61, "2.45.0-hybrid"))
    }

    @Test
    fun `same version name with leading v or different case or bumped code is still hidden`() {
        val withPrefix = AppUpdateRelease(
            id = "rel2",
            versionName = "v2.45.0-HYBRID",
            versionCode = 62,
            active = true
        )
        assertTrue(withPrefix.isSameInstalledVersion(61, "2.45.0-hybrid"))
        assertFalse(withPrefix.isNewerThan(61, "2.45.0-hybrid"))
    }

    @Test
    fun `older release version is hidden even if versionCode was misconfigured higher`() {
        val older = AppUpdateRelease(
            id = "rel3",
            versionName = "2.44.0-hybrid",
            versionCode = 62,
            active = true
        )
        assertFalse(older.isSameInstalledVersion(61, "2.45.0-hybrid"))
        assertFalse(older.isNewerThan(61, "2.45.0-hybrid"))
    }

    @Test
    fun `genuinely newer release version is shown`() {
        val newerBoth = AppUpdateRelease(
            id = "rel4",
            versionName = "2.46.0-hybrid",
            versionCode = 62,
            active = true
        )
        assertFalse(newerBoth.isSameInstalledVersion(61, "2.45.0-hybrid"))
        assertTrue(newerBoth.isNewerThan(61, "2.45.0-hybrid"))

        val newerNameSameCode = AppUpdateRelease(
            id = "rel5",
            versionName = "2.46.0-hybrid",
            versionCode = 61,
            active = true
        )
        assertTrue(newerNameSameCode.isNewerThan(61, "2.45.0-hybrid"))

        val hotfixSuffixHigherCode = AppUpdateRelease(
            id = "rel6",
            versionName = "2.45.0-hybrid-r2",
            versionCode = 62,
            active = true
        )
        assertTrue(hotfixSuffixHigherCode.isNewerThan(61, "2.45.0-hybrid"))
    }

    @Test
    fun `normalizeDirectApkUrl extracts clean url from pasted share snippets and Drive links`() {
        val pastedSnippet = "Update APK terbaru:\nhttps://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUvWxYz/view?usp=sharing"
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjKlMnOpQrStUvWxYz&export=download&authuser=0&confirm=t",
            AppUpdateDownloader.normalizeDirectApkUrl(pastedSnippet)
        )

        val githubSnippet = "Link rilis https://github.com/org/repo/releases/download/v2.45.0-hybrid/BukuKredit-v2.45.0-hybrid-r8.apk."
        assertEquals(
            "https://github.com/org/repo/releases/download/v2.45.0-hybrid/BukuKredit-v2.45.0-hybrid-r8.apk",
            AppUpdateDownloader.normalizeDirectApkUrl(githubSnippet)
        )
    }

    @Test
    fun `extractVersionNameFromApkFileName parses standard BukuKredit APK names`() {
        assertEquals(
            "2.45.0-hybrid",
            extractVersionNameFromApkFileName("BukuKredit-v2.45.0-hybrid-r8.apk")
        )
        assertEquals(
            "2.46.0-hybrid",
            extractVersionNameFromApkFileName("BukuKredit-v2.46.0-hybrid-arm64-v8a-release.apk")
        )
    }
}
