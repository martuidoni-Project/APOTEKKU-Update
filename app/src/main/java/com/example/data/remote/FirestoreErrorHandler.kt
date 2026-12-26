package com.example.data.remote

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeoutException

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun Throwable.toFriendlyIndonesianMessage(fallback: String): String {
    val causes = generateSequence(this) { it.cause }.toList()
    val firestoreError = causes.firstOrNull { it is FirebaseFirestoreException } as? FirebaseFirestoreException
    if (firestoreError != null) {
        return when (firestoreError.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Izin akses data ditolak oleh server. Pastikan akun terdaftar di gudang ini atau coba lagi."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Koneksi ke server sedang terganggu. Periksa jaringan internet Anda lalu coba lagi."
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "Waktu koneksi ke server habis. Periksa jaringan lalu coba ulangi."
            FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
                "Kondisi data belum sesuai di server. Muat ulang data gudang lalu coba lagi."
            FirebaseFirestoreException.Code.INVALID_ARGUMENT ->
                "Ada format data yang tidak valid. Periksa kembali angka dan kolom yang diisi."
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                "Batas permintaan server sedang tercapai. Tunggu beberapa saat lalu coba lagi."
            FirebaseFirestoreException.Code.NOT_FOUND ->
                "Data tidak ditemukan di server. Coba muat ulang daftar gudang."
            FirebaseFirestoreException.Code.ALREADY_EXISTS ->
                "Data tersebut sudah ada. Muat ulang halaman untuk melihat versi terbaru."
            FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                "Sesi login Anda telah berakhir. Silakan masuk ulang dengan akun Google."
            FirebaseFirestoreException.Code.ABORTED ->
                "Data sedang diubah dari perangkat lain. Silakan coba simpan kembali."
            FirebaseFirestoreException.Code.CANCELLED ->
                "Proses dibatalkan. Silakan coba lagi."
            else -> fallback
        }
    }

    if (causes.any { it is UnknownHostException }) {
        return "Tidak ada koneksi internet. Periksa jaringan Anda lalu coba lagi."
    }
    if (causes.any { it is SocketTimeoutException || it is TimeoutException }) {
        return "Koneksi ke server terlalu lambat. Silakan coba beberapa saat lagi."
    }

    val rawMessage = causes.firstOrNull { !it.localizedMessage.isNullOrBlank() }?.localizedMessage?.trim()
    if (rawMessage.isNullOrBlank()) return fallback
    val upper = rawMessage.uppercase()
    if (upper.contains("PERMISSION_DENIED") || upper.contains("MISSING OR INSUFFICIENT PERMISSIONS")) {
        return "Izin akses data ditolak oleh server. Pastikan akun terdaftar di gudang ini atau coba lagi."
    }
    if (upper.contains("UNAVAILABLE") || upper.contains("UNABLE TO RESOLVE HOST")) {
        return "Tidak ada koneksi ke server. Periksa jaringan internet Anda lalu coba lagi."
    }
    if (upper.contains("DEADLINE_EXCEEDED") || upper.contains("TIMEOUT")) {
        return "Waktu koneksi habis. Periksa jaringan lalu coba ulangi."
    }
    if (upper.contains("UNAUTHENTICATED")) {
        return "Sesi login Anda telah berakhir. Silakan masuk ulang dengan akun Google."
    }
    return rawMessage
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = FirebaseAuth.getInstance()
    val currentUser = auth.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}
