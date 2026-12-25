package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.coroutineContext

@Immutable
data class PairedPrinterDevice(
    val name: String,
    val address: String
)

@Immutable
data class ThermalPrinterConfig(
    val address: String = "",
    val name: String = "",
    val paperWidth: ThermalPaperWidth = ThermalPaperWidth.MM_58,
    val autoPrintEnabled: Boolean = false,
    val autoCutEnabled: Boolean = false
) {
    val isConfigured: Boolean get() = address.isNotBlank()
}

/**
 * Persists paired Classic Bluetooth thermal printer configuration locally using SharedPreferences.
 */
object ThermalPrinterPreferences {
    private const val PREFS_NAME = "apotekku_thermal_printer_prefs"
    private const val KEY_ADDRESS = "printer_address"
    private const val KEY_NAME = "printer_name"
    private const val KEY_PAPER_WIDTH = "printer_paper_width"
    private const val KEY_AUTO_PRINT = "printer_auto_print"
    private const val KEY_AUTO_CUT = "printer_auto_cut"

    private val _config = MutableStateFlow(ThermalPrinterConfig())
    val config: StateFlow<ThermalPrinterConfig> = _config.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context): StateFlow<ThermalPrinterConfig> {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    _config.value = ThermalPrinterConfig(
                        address = prefs.getString(KEY_ADDRESS, "").orEmpty(),
                        name = prefs.getString(KEY_NAME, "").orEmpty(),
                        paperWidth = ThermalPaperWidth.fromStorageKey(prefs.getString(KEY_PAPER_WIDTH, null)),
                        autoPrintEnabled = prefs.getBoolean(KEY_AUTO_PRINT, false),
                        autoCutEnabled = prefs.getBoolean(KEY_AUTO_CUT, false)
                    )
                    loaded = true
                }
            }
        }
        return config
    }

    fun selectPrinter(context: Context, device: PairedPrinterDevice) {
        update(context) { current ->
            current.copy(address = device.address, name = device.name)
        }
    }

    fun clearPrinter(context: Context) {
        update(context) { current ->
            current.copy(address = "", name = "", autoPrintEnabled = false)
        }
    }

    fun setPaperWidth(context: Context, paperWidth: ThermalPaperWidth) {
        update(context) { current -> current.copy(paperWidth = paperWidth) }
    }

    fun setAutoPrintEnabled(context: Context, enabled: Boolean) {
        update(context) { current -> current.copy(autoPrintEnabled = enabled) }
    }

    fun setAutoCutEnabled(context: Context, enabled: Boolean) {
        update(context) { current -> current.copy(autoCutEnabled = enabled) }
    }

    private fun update(context: Context, transform: (ThermalPrinterConfig) -> ThermalPrinterConfig) {
        ensureLoaded(context)
        val next = transform(_config.value)
        _config.value = next
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_ADDRESS, next.address)
            .putString(KEY_NAME, next.name)
            .putString(KEY_PAPER_WIDTH, next.paperWidth.storageKey)
            .putBoolean(KEY_AUTO_PRINT, next.autoPrintEnabled)
            .putBoolean(KEY_AUTO_CUT, next.autoCutEnabled)
            .apply()
    }
}

/**
 * Handles Classic Bluetooth (SPP / RFCOMM) connection and printing to ESC/POS thermal printers
 * such as VSC TM-58 / MP-58 / MP-80.
 */
object BluetoothPrinterManager {

    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val CHUNK_SIZE_BYTES = 512
    private const val CHUNK_PAUSE_MS = 20L
    private const val SPOOL_FLUSH_DELAY_MS = 320L
    private const val MAX_CONNECT_ATTEMPTS = 3
    private val RECONNECT_BACKOFF_MS = longArrayOf(450L, 900L)

    private val likelyPrinterKeywords = listOf(
        "vsc", "rpp", "mpt", "mtp", "pos", "printer", "thermal",
        "bluetooth printer", "bt-", "epp", "epson", "xprinter", "panda",
        "iware", "bellav", "kassen", "codeshop", "zywell", "gprinter"
    )

    fun requiresRuntimeConnectPermission(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun hasConnectPermission(context: Context): Boolean {
        if (!requiresRuntimeConnectPermission()) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun getBluetoothAdapter(context: Context): BluetoothAdapter? {
        val manager = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter
    }

    fun isBluetoothSupported(context: Context): Boolean = getBluetoothAdapter(context) != null

    fun isBluetoothEnabled(context: Context): Boolean {
        val adapter = getBluetoothAdapter(context) ?: return false
        return try {
            adapter.isEnabled
        } catch (_: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun getPairedPrinters(context: Context): Result<List<PairedPrinterDevice>> {
        if (!hasConnectPermission(context)) {
            return Result.failure(SecurityException("Izin Bluetooth belum diberikan."))
        }
        val adapter = getBluetoothAdapter(context)
            ?: return Result.failure(IllegalStateException("Perangkat ini tidak mendukung Bluetooth."))
        if (!adapter.isEnabled) {
            return Result.failure(IllegalStateException("Bluetooth sedang mati. Aktifkan Bluetooth terlebih dahulu."))
        }

        return try {
            val devices = adapter.bondedDevices.orEmpty()
                .map { device ->
                    PairedPrinterDevice(
                        name = device.safeDisplayName(),
                        address = device.address
                    )
                }
                .sortedWith(
                    compareByDescending<PairedPrinterDevice> { isLikelyThermalPrinter(it.name) }
                        .thenBy { it.name.lowercase() }
                )
            Result.success(devices)
        } catch (_: SecurityException) {
            Result.failure(SecurityException("Izin Bluetooth ditolak. Berikan izin Perangkat Sekitar."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Gagal membaca daftar perangkat Bluetooth: ${e.message ?: "error"}"))
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun printBytes(
        context: Context,
        printerAddress: String,
        bytes: ByteArray,
        onReconnecting: ((attempt: Int, maxAttempts: Int) -> Unit)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (printerAddress.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Pilih printer Bluetooth terlebih dahulu."))
        }
        if (!hasConnectPermission(context)) {
            return@withContext Result.failure(SecurityException("Izin Bluetooth belum diberikan."))
        }
        val adapter = getBluetoothAdapter(context)
            ?: return@withContext Result.failure(IllegalStateException("Perangkat ini tidak mendukung Bluetooth."))
        if (!adapter.isEnabled) {
            return@withContext Result.failure(IllegalStateException("Bluetooth sedang mati. Aktifkan Bluetooth terlebih dahulu."))
        }

        val device = try {
            adapter.getRemoteDevice(printerAddress)
        } catch (_: IllegalArgumentException) {
            return@withContext Result.failure(IllegalArgumentException("Alamat printer tidak valid."))
        }

        var socket: BluetoothSocket? = null
        try {
            socket = connectWithRetry(
                device = device,
                maxAttempts = MAX_CONNECT_ATTEMPTS,
                onReconnecting = onReconnecting
            )
            val outputStream = socket.outputStream
            var offset = 0
            while (offset < bytes.size) {
                coroutineContext.ensureActive()
                val length = (bytes.size - offset).coerceAtMost(CHUNK_SIZE_BYTES)
                outputStream.write(bytes, offset, length)
                offset += length
                if (offset < bytes.size) {
                    outputStream.flush()
                    delay(CHUNK_PAUSE_MS)
                }
            }
            outputStream.flush()
            // Give affordable VSC/POS thermal printers time to drain their buffer before closing RFCOMM.
            delay(SPOOL_FLUSH_DELAY_MS)
            Result.success(Unit)
        } catch (_: SecurityException) {
            Result.failure(SecurityException("Izin Bluetooth ditolak. Aktifkan izin Perangkat Sekitar."))
        } catch (_: IOException) {
            Result.failure(
                IOException("Gagal terhubung ke printer setelah $MAX_CONNECT_ATTEMPTS percobaan. Pastikan printer menyala, dalam jangkauan, dan kertas tersedia.")
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.failure(IllegalStateException("Gagal mencetak struk: ${e.message ?: "terjadi kesalahan"}"))
        } finally {
            try {
                socket?.close()
            } catch (_: IOException) {
                // Ignore close failure
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectWithRetry(
        device: BluetoothDevice,
        maxAttempts: Int,
        onReconnecting: ((attempt: Int, maxAttempts: Int) -> Unit)?
    ): BluetoothSocket {
        var lastError: IOException? = null
        for (attempt in 1..maxAttempts) {
            coroutineContext.ensureActive()
            if (attempt > 1) {
                onReconnecting?.let { callback ->
                    withContext(Dispatchers.Main.immediate) {
                        callback(attempt, maxAttempts)
                    }
                }
                val waitMs = RECONNECT_BACKOFF_MS.getOrElse(attempt - 2) { RECONNECT_BACKOFF_MS.last() }
                delay(waitMs)
                coroutineContext.ensureActive()
            }
            try {
                return connectWithFallback(device)
            } catch (ioError: IOException) {
                lastError = ioError
            }
        }
        throw lastError ?: IOException("Gagal membuka koneksi Bluetooth.")
    }

    fun openBluetoothSettings(context: Context) {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // Device may lack direct Bluetooth settings activity
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectWithFallback(device: BluetoothDevice): BluetoothSocket {
        val primarySocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
        return try {
            primarySocket.connect()
            primarySocket
        } catch (primaryError: IOException) {
            try {
                primarySocket.close()
            } catch (_: IOException) {
                // Ignore close error before fallback
            }
            // Many budget VSC/POS Bluetooth printers expose RFCOMM channel 1 without proper SDP entry.
            val fallbackSocket = try {
                val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                method.invoke(device, 1) as BluetoothSocket
            } catch (_: Exception) {
                throw primaryError
            }
            try {
                fallbackSocket.connect()
                fallbackSocket
            } catch (fallbackError: IOException) {
                try {
                    fallbackSocket.close()
                } catch (_: IOException) {
                    // Ignore close failure
                }
                throw fallbackError
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun BluetoothDevice.safeDisplayName(): String =
        try {
            name?.takeIf { it.isNotBlank() } ?: address
        } catch (_: SecurityException) {
            address
        }

    private fun isLikelyThermalPrinter(name: String): Boolean {
        val lower = name.lowercase()
        return likelyPrinterKeywords.any { lower.contains(it) }
    }
}
