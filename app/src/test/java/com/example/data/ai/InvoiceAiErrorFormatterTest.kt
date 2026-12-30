package com.example.data.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceAiErrorFormatterTest {

    @Test
    fun appCheckInvalid_returnsSpecificAppCheckMessageAndCode() {
        val msg = InvoiceAnalyzer.formatIndonesianAiError(
            IllegalStateException("403 Firebase App Check token is invalid.")
        )
        assertTrue(msg.contains("App Check/reCAPTCHA"))
        assertTrue(msg.contains("APP_CHECK_INVALID"))
        assertFalse(msg.contains("Tutup lalu buka kembali"))
    }

    @Test
    fun recaptchaThrottle_returnsRateLimitMessage() {
        val msg = InvoiceAnalyzer.formatIndonesianAiError(
            IllegalStateException("reCAPTCHA error: too many attempts")
        )
        assertTrue(msg.contains("terlalu banyak percobaan"))
        assertTrue(msg.contains("RECAPTCHA_THROTTLE"))
    }

    @Test
    fun recaptchaNetworkFailure_returnsNetworkMessage() {
        val msg = InvoiceAnalyzer.formatIndonesianAiError(
            IllegalStateException("reCAPTCHA failed due to network unavailable")
        )
        assertTrue(msg.contains("koneksi internet"))
        assertTrue(msg.contains("RECAPTCHA_ERROR"))
    }

    @Test
    fun permissionDenied403_returnsPersistentAccessErrorWithoutLeakingSecrets() {
        val msg = InvoiceAnalyzer.formatIndonesianAiError(
            IllegalStateException("HTTP 403 PERMISSION_DENIED for key AIzaSySECRET1234567890")
        )
        assertTrue(msg.contains("menutup lalu membuka aplikasi tidak akan memperbaikinya"))
        assertTrue(msg.contains("PERMISSION_DENIED"))
        assertFalse(msg.contains("AIzaSy"))
    }

    @Test
    fun apiKeyServiceBlocked_extractsReasonCodeSafely() {
        val msg = InvoiceAnalyzer.formatIndonesianAiError(
            IllegalStateException("Request blocked: API_KEY_SERVICE_BLOCKED")
        )
        assertTrue(msg.contains("API_KEY_SERVICE_BLOCKED"))
        assertTrue(msg.contains("ditolak server"))
    }

    @Test
    fun unauthenticated401_returnsAuthErrorMessage() {
        val msg = InvoiceAnalyzer.formatIndonesianAiError(
            IllegalStateException("HTTP 401 UNAUTHENTICATED")
        )
        assertTrue(msg.contains("Otorisasi aplikasi"))
        assertTrue(msg.contains("UNAUTHENTICATED"))
    }

    @Test
    fun modelNotFound404_returnsModelErrorMessage() {
        val msg = InvoiceAnalyzer.formatIndonesianAiError(
            IllegalStateException("HTTP 404 model not found")
        )
        assertTrue(msg.contains("Model layanan AI"))
        assertTrue(msg.contains("HTTP_404"))
    }
}
