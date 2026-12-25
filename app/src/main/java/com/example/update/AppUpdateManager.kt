package com.example.update

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import com.example.BuildConfig
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

@Immutable
data class AppReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releaseNotes: String = "",
    val fileSizeBytes: Long = 0L,
    val isMandatory: Boolean = false,
    val sha256: String = ""
)

@Immutable
sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class Available(val release: AppReleaseInfo) : AppUpdateState
    data class Downloading(
        val release: AppReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateState
    data class ReadyToInstall(
        val release: AppReleaseInfo,
        val savedUriString: String?,
        val fileName: String
    ) : AppUpdateState
    data class Error(
        val release: AppReleaseInfo,
        val message: String
    ) : AppUpdateState
}

object AppUpdateHelper {
    const val CONFIG_COLLECTION = "app_config"
    const val CONFIG_DOCUMENT = "latest_release"
    private const val MAX_APK_BYTES = 250L * 1024L * 1024L

    fun isUpdateAvailable(currentVersionCode: Int, release: AppReleaseInfo): Boolean {
        return release.versionCode > currentVersionCode && isValidApkUrl(release.apkUrl)
    }

    fun isValidApkUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 1024) return false
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 }) return false
        return runCatching {
            val url = URL(trimmed)
            url.protocol.equals("https", ignoreCase = true) && !url.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun formatBytesMb(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val mb = safe.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    fun computeDownloadProgress(downloadedBytes: Long, totalBytes: Long): Float? {
        if (totalBytes <= 0L) return null
        return (downloadedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    fun sanitizeFileName(versionName: String): String {
        val safeVersion = versionName.trim()
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .ifBlank { "baru" }
        return "ApotekKu-v$safeVersion.apk"
    }

    fun parseReleaseNotesBullets(raw: String): List<String> {
        return raw.lineSequence()
            .map { it.trim().removePrefix("•").removePrefix("-").removePrefix("*").trim() }
            .filter { it.isNotBlank() }
            .take(6)
            .toList()
    }

    fun isLikelyHtmlContentType(contentType: String?): Boolean {
        if (contentType.isNullOrBlank()) return false
        return contentType.contains("text/html", ignoreCase = true)
    }

    fun isValidSize(bytes: Long): Boolean = bytes in 1L..MAX_APK_BYTES

    fun bytesToHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}

/**
 * Checks a tiny read-only Firestore document (`app_config/latest_release`) and downloads
 * signed APK updates from an external HTTPS host (e.g., GitHub Releases) directly to
 * the device's Downloads folder with live progress — without storing APKs in Firebase
 * or requesting restricted install/storage permissions.
 */
class AppUpdateManager(
    private val context: Context,
    private val firestore: FirebaseFirestore
) {
    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _isSheetVisible = MutableStateFlow(false)
    val isSheetVisible: StateFlow<Boolean> = _isSheetVisible.asStateFlow()

    private val _lastCheckedAtMillis = MutableStateFlow(0L)
    val lastCheckedAtMillis: StateFlow<Long> = _lastCheckedAtMillis.asStateFlow()

    private var hasAutoCheckedThisSession = false
    private var downloadJob: Job? = null

    suspend fun checkForUpdates(
        manual: Boolean = false,
        onFeedback: (String) -> Unit = {}
    ) {
        val current = _state.value
        if (current is AppUpdateState.Downloading) {
            if (manual) _isSheetVisible.value = true
            return
        }
        if (current is AppUpdateState.ReadyToInstall && manual) {
            _isSheetVisible.value = true
            return
        }
        if (!manual && hasAutoCheckedThisSession) return
        hasAutoCheckedThisSession = true

        if (manual) {
            _state.value = AppUpdateState.Checking
        }

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val snap = firestore
                    .collection(AppUpdateHelper.CONFIG_COLLECTION)
                    .document(AppUpdateHelper.CONFIG_DOCUMENT)
                    .get()
                    .await()
                if (!snap.exists()) return@runCatching null

                val versionCode = (snap.getLong("versionCode") ?: 0L).toInt()
                val versionName = snap.getString("versionName")?.trim().orEmpty()
                val apkUrl = snap.getString("apkUrl")?.trim().orEmpty()
                if (versionCode <= 0 || versionName.isBlank() || !AppUpdateHelper.isValidApkUrl(apkUrl)) {
                    return@runCatching null
                }
                AppReleaseInfo(
                    versionCode = versionCode,
                    versionName = versionName,
                    apkUrl = apkUrl,
                    releaseNotes = snap.getString("releaseNotes")?.trim().orEmpty(),
                    fileSizeBytes = (snap.getLong("fileSizeBytes") ?: 0L).coerceAtLeast(0L),
                    isMandatory = snap.getBoolean("isMandatory") ?: false,
                    sha256 = snap.getString("sha256")?.trim()?.lowercase(Locale.US).orEmpty()
                )
            }
        }

        _lastCheckedAtMillis.value = System.currentTimeMillis()
        result.onSuccess { release ->
            if (release != null && AppUpdateHelper.isUpdateAvailable(BuildConfig.VERSION_CODE, release)) {
                _state.value = AppUpdateState.Available(release)
                _isSheetVisible.value = true
            } else {
                if (_state.value is AppUpdateState.Checking) {
                    _state.value = AppUpdateState.Idle
                }
                if (manual) {
                    onFeedback("ApotekKu v${BuildConfig.VERSION_NAME} sudah versi terbaru.")
                }
            }
        }.onFailure {
            if (_state.value is AppUpdateState.Checking) {
                _state.value = AppUpdateState.Idle
            }
            if (manual) {
                onFeedback("Belum dapat mengecek pembaruan. Pastikan koneksi internet aktif.")
            }
        }
    }

    fun startDownload(scope: CoroutineScope, release: AppReleaseInfo) {
        if (!AppUpdateHelper.isValidApkUrl(release.apkUrl)) {
            _state.value = AppUpdateState.Error(release, "Link unduhan APK tidak valid (wajib HTTPS).")
            _isSheetVisible.value = true
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val opened = openInBrowser(release.apkUrl)
            if (opened) {
                _state.value = AppUpdateState.ReadyToInstall(
                    release = release,
                    savedUriString = null,
                    fileName = AppUpdateHelper.sanitizeFileName(release.versionName)
                )
            } else {
                _state.value = AppUpdateState.Error(release, "Tidak dapat membuka browser untuk mengunduh APK.")
            }
            return
        }

        downloadJob?.cancel()
        val fileName = AppUpdateHelper.sanitizeFileName(release.versionName)
        _state.value = AppUpdateState.Downloading(
            release = release,
            downloadedBytes = 0L,
            totalBytes = release.fileSizeBytes
        )
        _isSheetVisible.value = true

        downloadJob = scope.launch {
            var createdUri: Uri? = null
            try {
                val downloadResult = withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val contentValues = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val targetUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                        ?: throw IOException("Tidak dapat menyimpan file ke folder Unduhan.")
                    createdUri = targetUri

                    val conn = openHttpsConnectionWithRedirects(release.apkUrl)
                    try {
                        val responseCode = conn.responseCode
                        if (responseCode !in 200..299) {
                            throw IOException("Server mengembalikan kode HTTP $responseCode.")
                        }
                        if (AppUpdateHelper.isLikelyHtmlContentType(conn.contentType)) {
                            throw IOException("Link unduhan mengarah ke halaman web, bukan file APK langsung.")
                        }
                        val headerLength = conn.contentLengthLong.takeIf { it > 0L } ?: release.fileSizeBytes
                        if (headerLength > 0L && !AppUpdateHelper.isValidSize(headerLength)) {
                            throw IOException("Ukuran file APK melebihi batas aman.")
                        }

                        val digest = if (release.sha256.isNotBlank()) {
                            MessageDigest.getInstance("SHA-256")
                        } else {
                            null
                        }

                        var downloaded = 0L
                        var lastEmit = 0L
                        val out: OutputStream = resolver.openOutputStream(targetUri)
                            ?: throw IOException("Gagal membuka file tujuan di folder Unduhan.")

                        conn.inputStream.use { input ->
                            out.use { output ->
                                val buffer = ByteArray(16 * 1024)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    downloaded += read
                                    if (!AppUpdateHelper.isValidSize(downloaded)) {
                                        throw IOException("Ukuran file APK melebihi batas aman.")
                                    }
                                    output.write(buffer, 0, read)
                                    digest?.update(buffer, 0, read)

                                    val now = System.currentTimeMillis()
                                    if (now - lastEmit >= 120L) {
                                        lastEmit = now
                                        _state.value = AppUpdateState.Downloading(
                                            release = release,
                                            downloadedBytes = downloaded,
                                            totalBytes = maxOf(headerLength, downloaded)
                                        )
                                    }
                                }
                            }
                        }

                        if (downloaded <= 0L) {
                            throw IOException("File yang diunduh kosong.")
                        }
                        if (digest != null) {
                            val actualHex = AppUpdateHelper.bytesToHex(digest.digest())
                            if (!actualHex.equals(release.sha256, ignoreCase = true)) {
                                throw IOException("Checksum SHA-256 file tidak cocok. Unduhan dibatalkan demi keamanan.")
                            }
                        }

                        val readyValues = ContentValues().apply {
                            put(MediaStore.Downloads.IS_PENDING, 0)
                        }
                        resolver.update(targetUri, readyValues, null, null)
                        targetUri.toString()
                    } finally {
                        conn.disconnect()
                    }
                }

                _state.value = AppUpdateState.ReadyToInstall(
                    release = release,
                    savedUriString = downloadResult,
                    fileName = fileName
                )
            } catch (e: CancellationException) {
                deletePendingDownload(createdUri)
                _state.value = AppUpdateState.Available(release)
                throw e
            } catch (e: Exception) {
                deletePendingDownload(createdUri)
                _state.value = AppUpdateState.Error(
                    release = release,
                    message = e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Gagal mengunduh pembaruan. Coba lagi atau buka link di browser."
                )
                _isSheetVisible.value = true
            }
        }
    }

    private fun openHttpsConnectionWithRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(5) {
            if (!AppUpdateHelper.isValidApkUrl(currentUrl)) {
                throw IOException("Pengalihan link tidak aman (bukan HTTPS).")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "ApotekKu/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (location.isBlank()) throw IOException("Link redirect kosong.")
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IOException("Terlalu banyak pengalihan link unduhan.")
    }

    private fun deletePendingDownload(uri: Uri?) {
        if (uri == null) return
        runCatching { context.contentResolver.delete(uri, null, null) }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun dismissSheet() {
        _isSheetVisible.value = false
    }

    fun showSheet() {
        if (_state.value !is AppUpdateState.Idle && _state.value !is AppUpdateState.Checking) {
            _isSheetVisible.value = true
        }
    }

    fun openDownloadedApk(): Boolean {
        val current = _state.value as? AppUpdateState.ReadyToInstall ?: return false
        // Launch system Downloads app cleanly without requesting restricted REQUEST_INSTALL_PACKAGES
        val downloadsOpened = runCatching {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
        if (downloadsOpened) return true
        return openInBrowser(current.release.apkUrl)
    }

    fun openInBrowser(rawUrl: String): Boolean {
        if (!AppUpdateHelper.isValidApkUrl(rawUrl)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
    }
}
