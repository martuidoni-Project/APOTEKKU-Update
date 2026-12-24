package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.remote.Medicine

class LowStockNotifier(private val context: Context) {

    companion object {
        const val CHANNEL_ID = "apotekku_low_stock_alerts"
        private const val NOTIFICATION_ID_LOW_STOCK = 4101
        private const val NOTIFICATION_ID_EXPIRY = 4102
    }

    @Volatile
    private var channelCreated = false

    private fun ensureChannelCreated() {
        if (channelCreated) return
        createChannel()
        channelCreated = true
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.low_stock_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.low_stock_channel_desc)
                enableVibration(true)
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun notifyLowStock(lowStockMedicines: List<Medicine>) {
        if (lowStockMedicines.isEmpty() || !hasNotificationPermission()) return
        ensureChannelCreated()

        val outOfStockCount = lowStockMedicines.count { it.stock <= 0 }
        val title = when {
            outOfStockCount > 0 && lowStockMedicines.size == 1 ->
                "Stok Habis: ${lowStockMedicines.first().name}"
            lowStockMedicines.size == 1 ->
                "Stok Menipis: ${lowStockMedicines.first().name}"
            else ->
                "${lowStockMedicines.size} Obat Perlu Restok Segera"
        }

        val summaryText = lowStockMedicines.take(4).joinToString("\n") { med ->
            val status = if (med.stock <= 0) "HABIS" else "Sisa ${med.stock} ${med.unit} (Min ${med.minStock})"
            "• ${med.name}: $status"
        } + if (lowStockMedicines.size > 4) "\n+${lowStockMedicines.size - 4} obat lainnya" else ""

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_inventory)
            .setContentTitle(title)
            .setContentText(
                if (lowStockMedicines.size == 1) {
                    val m = lowStockMedicines.first()
                    "Sisa ${m.stock} ${m.unit} (batas min. ${m.minStock}) • Rak ${m.rackLocation}"
                } else {
                    "Ketuk untuk cek daftar stok obat yang hampir habis"
                }
            )
            .setStyle(NotificationCompat.BigTextStyle().bigText(summaryText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_LOW_STOCK, notification)
        } catch (_: SecurityException) {
            // Permission revoked between check and notify
        }
    }

    fun notifyExpiryWarning(criticalMedicines: List<Medicine>) {
        if (criticalMedicines.isEmpty() || !hasNotificationPermission()) return
        ensureChannelCreated()

        val expiredCount = criticalMedicines.count {
            Formatters.getExpiryStatus(it.expiryDateMillis) == ExpiryStatus.EXPIRED
        }
        val title = if (expiredCount > 0) {
            "$expiredCount Obat Kadaluarsa & ${criticalMedicines.size - expiredCount} Hampir ED"
        } else {
            "${criticalMedicines.size} Obat Mendekati Kadaluarsa"
        }

        val details = criticalMedicines.take(4).joinToString("\n") { med ->
            "• ${med.name} (ED: ${Formatters.formatDateShort(med.expiryDateMillis)})"
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_event_busy)
            .setContentTitle(title)
            .setContentText("Periksa batch obat kadaluarsa di menu Kadaluarsa")
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_EXPIRY, notification)
        } catch (_: SecurityException) {
            // Ignored
        }
    }
}
