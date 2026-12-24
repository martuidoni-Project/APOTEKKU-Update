package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object ApkShareHelper {

    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    suspend fun prepareAndShareApk(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        try {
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
                return@withContext Result.failure(
                    IllegalStateException("File APK aplikasi tidak tersedia untuk dibagikan.")
                )
            }

            val cacheSubDir = File(context.cacheDir, "shared_apk").apply { mkdirs() }
            cacheSubDir.listFiles()?.forEach { it.delete() }

            val versionSafe = BuildConfig.VERSION_NAME.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val destApk = File(cacheSubDir, "ApotekKu-v$versionSafe.apk")
            FileInputStream(sourceApk).use { input ->
                FileOutputStream(destApk).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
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
}
