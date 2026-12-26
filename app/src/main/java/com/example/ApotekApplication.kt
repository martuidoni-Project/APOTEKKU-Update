package com.example

import android.app.Application
import com.example.util.DailyAlertScheduler
import com.example.util.DailyAlertSnapshotStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class ApotekApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (DailyAlertSnapshotStore.load(this)?.autoNotifyEnabled != false) {
            DailyAlertScheduler.schedule(this)
        }
        appScope.launch {
            cleanStaleCacheDir("invoices")
            cleanStaleCacheDir("packages")
            cleanStaleCacheDir("exports")
            cleanStaleCacheDir("shared_apk")
        }
    }

    private fun cleanStaleCacheDir(subDir: String) {
        val dir = File(cacheDir, subDir)
        if (!dir.exists()) return
        val cutoff = System.currentTimeMillis() - 30L * 60L * 1000L
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) {
                file.delete()
            }
        }
    }
}
