package com.example.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateHelperTest {

    @Test
    fun isUpdateAvailable_requiresHigherVersionAndValidHttpsUrl() {
        val valid = AppReleaseInfo(
            versionCode = 3,
            versionName = "1.2",
            apkUrl = "https://github.com/example/apotekku/releases/download/v1.2/app.apk"
        )
        assertTrue(AppUpdateHelper.isUpdateAvailable(currentVersionCode = 2, release = valid))
        assertFalse(AppUpdateHelper.isUpdateAvailable(currentVersionCode = 3, release = valid))
        assertFalse(AppUpdateHelper.isUpdateAvailable(currentVersionCode = 4, release = valid))

        val insecureHttp = valid.copy(apkUrl = "http://example.com/app.apk")
        assertFalse(AppUpdateHelper.isUpdateAvailable(currentVersionCode = 1, release = insecureHttp))
        assertFalse(AppUpdateHelper.isValidApkUrl("javascript:alert(1)"))
        assertFalse(AppUpdateHelper.isValidApkUrl("https://bad url.com/a.apk"))
    }

    @Test
    fun progressAndSizeFormatting_handleKnownAndUnknownLengths() {
        assertNull(AppUpdateHelper.computeDownloadProgress(500L, 0L))
        assertEquals(0.5f, AppUpdateHelper.computeDownloadProgress(512L, 1024L)!!, 0.001f)
        assertEquals(1.0f, AppUpdateHelper.computeDownloadProgress(2048L, 1024L)!!, 0.001f)
        assertEquals("12.5 MB", AppUpdateHelper.formatBytesMb((12.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun sanitizeFileNameAndReleaseNotes_cleanUnexpectedCharacters() {
        assertEquals("ApotekKu-v1.2_hotfix.apk", AppUpdateHelper.sanitizeFileName("1.2/hotfix"))
        assertEquals(
            listOf("Fitur A", "Fitur B"),
            AppUpdateHelper.parseReleaseNotesBullets("• Fitur A\n- Fitur B\n  \n")
        )
        assertTrue(AppUpdateHelper.isLikelyHtmlContentType("text/html; charset=utf-8"))
        assertFalse(AppUpdateHelper.isLikelyHtmlContentType("application/vnd.android.package-archive"))
    }
}
