package com.example.util

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

data class ApkFileInfo(
    val fileName: String,
    val sizeBytes: Long,
    val versionName: String
)

data class SavedApkResult(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long
)

object ApkShareHelper {

    const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private const val COPY_BUFFER_SIZE = 32 * 1024
    private const val PROGRESS_EMIT_INTERVAL_MS = 100L

    fun getSafeApkFileName(versionName: String = BuildConfig.VERSION_NAME): String {
        val versionSafe = versionName.trim()
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .ifBlank { "1.0" }
        return "ApotekKu-v$versionSafe.apk"
    }

    private fun resolveSourceApkFile(context: Context): File {
        val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getApplicationInfo(
                context.packageName,
                PackageManager.ApplicationInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getApplicationInfo(context.packageName, 0)
        }
        val sourceApk = File(appInfo.sourceDir)
        if (!sourceApk.exists() || !sourceApk.canRead()) {
            throw IllegalStateException("File APK aplikasi tidak tersedia untuk dibagikan.")
        }
        return sourceApk
    }

    fun getCurrentApkInfo(context: Context): Result<ApkFileInfo> = runCatching {
        val sourceApk = resolveSourceApkFile(context)
        ApkFileInfo(
            fileName = getSafeApkFileName(BuildConfig.VERSION_NAME),
            sizeBytes = sourceApk.length().coerceAtLeast(0L),
            versionName = BuildConfig.VERSION_NAME
        )
    }

    suspend fun prepareAndShareApk(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val sourceApk = resolveSourceApkFile(context)
            val cacheSubDir = File(context.cacheDir, "shared_apk").apply { mkdirs() }
            cacheSubDir.listFiles()?.forEach { it.delete() }

            val destApk = File(cacheSubDir, getSafeApkFileName(BuildConfig.VERSION_NAME))
            FileInputStream(sourceApk).use { input ->
                FileOutputStream(destApk).use { output ->
                    input.copyTo(output, bufferSize = COPY_BUFFER_SIZE)
                }
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                destApk
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = APK_MIME_TYPE
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Aplikasi ApotekKu v${BuildConfig.VERSION_NAME}")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Instal APK ApotekKu untuk kelola stok gudang obat & sinkronisasi realtime antar perangkat."
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(shareIntent, "Bagikan APK ApotekKu ke Perangkat Lain").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun saveApkToDownloads(
        context: Context,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<SavedApkResult> = withContext(Dispatchers.IO) {
        var createdUri: Uri? = null
        try {
            val sourceApk = resolveSourceApkFile(context)
            val totalBytes = sourceApk.length().coerceAtLeast(0L)
            val fileName = getSafeApkFileName(BuildConfig.VERSION_NAME)
            val resolver = context.contentResolver

            val contentValues = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, APK_MIME_TYPE)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val targetUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                ?: throw IOException("Tidak dapat menyimpan file ke folder Unduhan.")
            createdUri = targetUri

            val out = resolver.openOutputStream(targetUri)
                ?: throw IOException("Gagal membuka file tujuan di folder Unduhan.")

            val copiedBytes = copyStreamWithProgress(
                sourceApk = sourceApk,
                output = out,
                totalBytes = totalBytes,
                onProgress = onProgress
            )

            val readyValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(targetUri, readyValues, null, null)

            val resolvedName = queryDisplayName(context, targetUri) ?: fileName
            Result.success(
                SavedApkResult(
                    uri = targetUri,
                    displayName = resolvedName,
                    sizeBytes = copiedBytes
                )
            )
        } catch (e: CancellationException) {
            createdUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            throw e
        } catch (e: Exception) {
            createdUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            Result.failure(e)
        }
    }

    suspend fun copyApkToUri(
        context: Context,
        targetUri: Uri,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<SavedApkResult> = withContext(Dispatchers.IO) {
        try {
            val sourceApk = resolveSourceApkFile(context)
            val totalBytes = sourceApk.length().coerceAtLeast(0L)
            val out = context.contentResolver.openOutputStream(targetUri)
                ?: throw IOException("Gagal membuka lokasi penyimpanan file.")

            val copiedBytes = copyStreamWithProgress(
                sourceApk = sourceApk,
                output = out,
                totalBytes = totalBytes,
                onProgress = onProgress
            )
            val resolvedName = queryDisplayName(context, targetUri) ?: getSafeApkFileName(BuildConfig.VERSION_NAME)
            Result.success(
                SavedApkResult(
                    uri = targetUri,
                    displayName = resolvedName,
                    sizeBytes = copiedBytes
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun copyStreamWithProgress(
        sourceApk: File,
        output: OutputStream,
        totalBytes: Long,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit
    ): Long {
        var copied = 0L
        var lastEmit = 0L
        FileInputStream(sourceApk).use { input ->
            output.use { out ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    copied += read

                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= PROGRESS_EMIT_INTERVAL_MS || (totalBytes > 0L && copied >= totalBytes)) {
                        lastEmit = now
                        withContext(Dispatchers.Main) {
                            onProgress(copied, maxOf(totalBytes, copied))
                        }
                    }
                }
                out.flush()
            }
        }
        if (copied <= 0L) {
            throw IOException("File APK yang disimpan kosong.")
        }
        withContext(Dispatchers.Main) {
            onProgress(copied, maxOf(totalBytes, copied))
        }
        return copied
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index)?.takeIf { it.isNotBlank() } else null
            } else {
                null
            }
        }
    }.getOrNull()

    fun openDownloadsFolder(context: Context): Boolean = runCatching {
        val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.isSuccess
}
