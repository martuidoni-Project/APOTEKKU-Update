package com.example

import com.example.data.remote.toFriendlyIndonesianMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirestoreErrorFormatterTest {

    @Test
    fun permissionDeniedFirestoreExceptionReturnsFriendlyIndonesianText() {
        val ex = FirebaseFirestoreException(
            "PERMISSION_DENIED: Missing or insufficient permissions.",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val msg = ex.toFriendlyIndonesianMessage("Gagal")
        assertTrue(msg.contains("Izin akses data ditolak", ignoreCase = true))
        assertFalse(msg.contains("Missing or insufficient", ignoreCase = true))
    }

    @Test
    fun unavailableAndDeadlineExceededReturnNetworkMessages() {
        val unavailable = FirebaseFirestoreException(
            "UNAVAILABLE",
            FirebaseFirestoreException.Code.UNAVAILABLE
        )
        val deadline = FirebaseFirestoreException(
            "DEADLINE_EXCEEDED",
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
        )
        assertTrue(unavailable.toFriendlyIndonesianMessage("Gagal").contains("Koneksi", ignoreCase = true))
        assertTrue(deadline.toFriendlyIndonesianMessage("Gagal").contains("habis", ignoreCase = true))
    }

    @Test
    fun wrappedUnknownHostAndSocketTimeoutAreHandled() {
        val wrappedHost = RuntimeException("wrapper", UnknownHostException("firestore.googleapis.com"))
        val wrappedTimeout = RuntimeException("wrapper", SocketTimeoutException("read timed out"))
        assertTrue(wrappedHost.toFriendlyIndonesianMessage("Gagal").contains("internet", ignoreCase = true))
        assertTrue(wrappedTimeout.toFriendlyIndonesianMessage("Gagal").contains("lambat", ignoreCase = true))
    }

    @Test
    fun indonesianValidationMessageIsPreserved() {
        val ex = IllegalArgumentException("ID faktur tidak valid.")
        assertEquals("ID faktur tidak valid.", ex.toFriendlyIndonesianMessage("Gagal"))
    }

    @Test
    fun blankMessageUsesFallback() {
        val ex = RuntimeException("")
        assertEquals("Gagal memproses faktur", ex.toFriendlyIndonesianMessage("Gagal memproses faktur"))
    }
}
