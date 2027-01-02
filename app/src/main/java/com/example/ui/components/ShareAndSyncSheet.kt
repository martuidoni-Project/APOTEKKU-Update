package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.BuildConfig
import com.example.R
import com.example.data.remote.Warehouse
import com.example.ui.PriceCloudSyncState
import com.example.ui.screens.signOutUser
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.update.AppUpdateHelper
import com.example.update.AppUpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private fun formatIntId(value: Int): String =
    NumberFormat.getIntegerInstance(Locale("in", "ID")).format(value)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareAndSyncSheet(
    warehouse: Warehouse?,
    currentUserId: String,
    currentUserName: String,
    currentUserEmail: String,
    isJoiningWarehouse: Boolean,
    isSharingApk: Boolean,
    onShareApk: () -> Unit,
    onJoinByCode: (String) -> Unit,
    onSwitchToPersonal: () -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit,
    onExportPricingBackup: (onReady: (Result<String>) -> Unit) -> Unit = {},
    onImportPricingBackup: (rawJson: String, onDone: (Result<Int>) -> Unit) -> Unit = { _, _ -> },
    priceCloudSyncState: PriceCloudSyncState = PriceCloudSyncState.Idle,
    onSyncAllPricesToCloud: () -> Unit = {},
    updateState: AppUpdateState = AppUpdateState.Idle,
    onCheckForUpdates: () -> Unit = {},
    onShowUpdateSheet: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var inviteCodeInput by remember { mutableStateOf("") }
    var pendingBackupJson by remember { mutableStateOf<String?>(null) }
    var isProcessingBackup by remember { mutableStateOf(false) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val jsonPayload = pendingBackupJson
        pendingBackupJson = null
        if (uri == null || jsonPayload == null) {
            isProcessingBackup = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val writeResult = withContext(Dispatchers.IO) {
                runCatching {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Tidak dapat membuka lokasi simpan.")
                    out.use { it.write(jsonPayload.toByteArray(Charsets.UTF_8)) }
                }
            }
            isProcessingBackup = false
            writeResult.onSuccess {
                onShowMessage("Cadangan harga berhasil disimpan.")
            }.onFailure { err ->
                onShowMessage("Gagal menyimpan file cadangan: ${err.localizedMessage ?: "coba lagi"}.")
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isProcessingBackup = true
        scope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Tidak dapat membaca file cadangan.")
                    input.use { stream ->
                        val maxBytes = 5_000_000
                        val buffer = ByteArray(8192)
                        val out = ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) {
                                throw IllegalArgumentException("Ukuran file cadangan melebihi batas 5 MB.")
                            }
                            out.write(buffer, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                }
            }
            readResult.onSuccess { rawJson ->
                onImportPricingBackup(rawJson) { importResult ->
                    isProcessingBackup = false
                    importResult.onSuccess { count ->
                        onShowMessage(
                            if (count > 0) "$count pengaturan harga/eceran berhasil dipulihkan."
                            else "File dibaca. Pengaturan akan diterapkan saat katalog tersinkron."
                        )
                    }.onFailure { err ->
                        onShowMessage("Gagal memulihkan harga: ${err.localizedMessage ?: "file tidak valid"}.")
                    }
                }
            }.onFailure { err ->
                isProcessingBackup = false
                onShowMessage("Gagal membaca file cadangan: ${err.localizedMessage ?: "coba lagi"}.")
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = IosSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.36f),
        dragHandle = { IosSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Bagikan APK & Sinkron Realtime",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Kirim file APK atau sambungkan beberapa HP ke gudang yang sama",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup")
                }
            }

            // 1. Share APK Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        MaterialTheme.shapes.large
                    ),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "1. Bagikan Aplikasi (APK) ke Device Lain",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Kirim file instalasi ApotekKu.apk via WhatsApp, Bluetooth, atau Nearby Share tanpa perlu unduh ulang.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onShareApk,
                        enabled = !isSharingApk,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("share_apk_button"),
                        shape = IosPillShape
                    ) {
                        if (isSharingApk) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Menyiapkan APK...")
                        } else {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Bagikan File APK Sekarang", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 2. Active Realtime Warehouse & Invite Code Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        0.75.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        IosGroupedCardShape
                    ),
                shape = IosGroupedCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "2. Gudang Tersinkron Realtime",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = warehouse?.name ?: "Memuat gudang...",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (warehouse != null) {
                            Surface(
                                color = ApotekStatusColors.SafeBg,
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = "${warehouse.memberUids.size} Perangkat",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ApotekStatusColors.Safe,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    if (warehouse != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Kode Gabung Gudang Ini:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = warehouse.inviteCode,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontFamily = JetBrainsMonoFamily
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilledTonalButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(
                                                ClipData.newPlainText("Kode Gudang ApotekKu", warehouse.inviteCode)
                                            )
                                            onShowMessage("Kode ${warehouse.inviteCode} disalin")
                                        }
                                    ) {
                                        Text("Salin")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(
                                                    Intent.EXTRA_TEXT,
                                                    "Gabung ke stok gudang realtime '${warehouse.name}' di ApotekKu dengan kode: ${warehouse.inviteCode}"
                                                )
                                            }
                                            context.startActivity(
                                                Intent.createChooser(intent, "Kirim Kode Gabung Gudang")
                                            )
                                        }
                                    ) {
                                        Text("Kirim")
                                    }
                                }
                            }
                        }
                        Text(
                            text = "Perangkat lain yang masuk dengan akun Google yang sama otomatis tersinkron, atau gunakan Kode Gabung di atas untuk perangkat dengan akun Google berbeda.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 3. Join Another Warehouse by Code
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        0.75.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        IosGroupedCardShape
                    ),
                shape = IosGroupedCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "3. Gabung Gudang Perangkat Lain",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = inviteCodeInput,
                            onValueChange = { inviteCodeInput = it.uppercase().take(32) },
                            label = { Text("Masukkan Kode Gabung") },
                            placeholder = { Text("Contoh: APT1A2B3C") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = JetBrainsMonoFamily
                            ),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (inviteCodeInput.isNotBlank() && !isJoiningWarehouse) {
                                        onJoinByCode(inviteCodeInput)
                                    }
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("join_warehouse_code_input")
                        )
                        Button(
                            onClick = { onJoinByCode(inviteCodeInput) },
                            enabled = inviteCodeInput.trim().length >= 4 && !isJoiningWarehouse,
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("join_warehouse_submit_button")
                        ) {
                            if (isJoiningWarehouse) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Gabung")
                            }
                        }
                    }

                    if (warehouse != null && warehouse.ownerId != currentUserId) {
                        TextButton(
                            onClick = onSwitchToPersonal,
                            enabled = !isJoiningWarehouse
                        ) {
                            Text("Kembali ke Gudang Pribadi Saya")
                        }
                    }
                }
            }

            // 4. Backup & Restore Pricing / Retail Settings Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        0.75.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        IosGroupedCardShape
                    ),
                shape = IosGroupedCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "4. Harga, Eceran & Sinkron Kasir Web",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Unggah harga jual final (kemasan & eceran, sudah termasuk diskon, PPN 11%, margin, dan pembulatan Rp 500) ke Firestore agar Kasir Web 100% sama dengan Kasir APK.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val isSyncingPrices = priceCloudSyncState is PriceCloudSyncState.Running
                    Button(
                        onClick = onSyncAllPricesToCloud,
                        enabled = !isSyncingPrices && warehouse != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("sync_all_prices_cloud_button"),
                        shape = IosPillShape
                    ) {
                        if (isSyncingPrices) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            val running = priceCloudSyncState as PriceCloudSyncState.Running
                            Text(
                                text = "Menyinkronkan ${formatIntId(running.processed)} / ${formatIntId(running.total)} barang...",
                                maxLines = 1,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Sinkronkan Semua Harga ke Cloud",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                    when (priceCloudSyncState) {
                        is PriceCloudSyncState.Running -> {
                            val progress = if (priceCloudSyncState.total > 0) {
                                (priceCloudSyncState.processed.toFloat() / priceCloudSyncState.total.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        }
                        is PriceCloudSyncState.Completed -> {
                            val hasIssues = priceCloudSyncState.missingOrFailedCount > 0
                            val bg = if (hasIssues) ApotekStatusColors.WarningBg else ApotekStatusColors.SafeBg
                            val fg = if (hasIssues) ApotekStatusColors.Warning else ApotekStatusColors.Safe
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = bg,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (hasIssues) {
                                            "Selesai: ${formatIntId(priceCloudSyncState.syncedCount)} berhasil, ${formatIntId(priceCloudSyncState.missingOrFailedCount)} tidak ditemukan/gagal dari ${formatIntId(priceCloudSyncState.totalCount)} barang."
                                        } else {
                                            "Selesai! ${formatIntId(priceCloudSyncState.syncedCount)} harga barang tersinkron ke Cloud."
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = fg
                                    )
                                    if (priceCloudSyncState.sampleMissingNames.isNotEmpty()) {
                                        Text(
                                            text = "Contoh gagal/tidak ditemukan di Firestore: ${priceCloudSyncState.sampleMissingNames.joinToString(", ")}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        is PriceCloudSyncState.Failed -> {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Gagal: ${priceCloudSyncState.message}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                        PriceCloudSyncState.Idle -> Unit
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text(
                        text = "Cadangan lokal JSON sebelum update atau pindah HP:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                isProcessingBackup = true
                                onExportPricingBackup { result ->
                                    result.onSuccess { jsonPayload ->
                                        pendingBackupJson = jsonPayload
                                        exportBackupLauncher.launch("apotekku_pengaturan_harga.json")
                                    }.onFailure { err ->
                                        isProcessingBackup = false
                                        onShowMessage(
                                            "Gagal menyiapkan cadangan: ${err.localizedMessage ?: "coba lagi"}."
                                        )
                                    }
                                }
                            },
                            enabled = !isProcessingBackup && warehouse != null,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pricing_backup_export_button")
                        ) {
                            Text("Cadangkan Harga", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                importBackupLauncher.launch(
                                    arrayOf("application/json", "text/plain", "*/*")
                                )
                            },
                            enabled = !isProcessingBackup && warehouse != null,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pricing_backup_import_button")
                        ) {
                            Text("Pulihkan Harga", maxLines = 1)
                        }
                    }
                    if (isProcessingBackup) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Memproses file cadangan...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 5. App Update (OTA) Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        0.75.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        IosGroupedCardShape
                    ),
                shape = IosGroupedCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "5. Pembaruan Aplikasi (OTA)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    val updateStatusText = when (updateState) {
                        is AppUpdateState.Checking -> "Sedang mengecek versi terbaru..."
                        is AppUpdateState.Available -> "Pembaruan v${updateState.release.versionName} tersedia."
                        is AppUpdateState.Downloading -> {
                            val pct = AppUpdateHelper.computeDownloadProgress(
                                updateState.downloadedBytes,
                                updateState.totalBytes
                            )?.let { " ${(it * 100f).roundToInt()}%" }.orEmpty()
                            "Mengunduh pembaruan v${updateState.release.versionName}$pct..."
                        }
                        is AppUpdateState.ReadyToInstall ->
                            "Pembaruan v${updateState.release.versionName} siap dipasang."
                        is AppUpdateState.Error ->
                            "Unduhan v${updateState.release.versionName} gagal. Ketuk untuk mencoba lagi."
                        is AppUpdateState.Idle ->
                            "Versi terpasang: v${BuildConfig.VERSION_NAME} • Cek rilis APK terbaru tanpa memenuhi kuota Firebase."
                    }
                    Text(
                        text = updateStatusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = when (updateState) {
                            is AppUpdateState.Available,
                            is AppUpdateState.ReadyToInstall -> ApotekStatusColors.Safe
                            is AppUpdateState.Error -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    val hasActiveUpdate = updateState is AppUpdateState.Available ||
                        updateState is AppUpdateState.Downloading ||
                        updateState is AppUpdateState.ReadyToInstall ||
                        updateState is AppUpdateState.Error
                    val buttonLabel = when (updateState) {
                        is AppUpdateState.Checking -> "Mengecek..."
                        is AppUpdateState.Available -> "Update ke v${updateState.release.versionName}"
                        is AppUpdateState.Downloading -> "Lihat Progres Unduhan"
                        is AppUpdateState.ReadyToInstall -> "Pasang v${updateState.release.versionName}"
                        is AppUpdateState.Error -> "Coba Lagi"
                        is AppUpdateState.Idle -> "Cek Pembaruan Aplikasi"
                    }
                    FilledTonalButton(
                        onClick = {
                            if (hasActiveUpdate) {
                                onDismiss()
                                onShowUpdateSheet()
                            } else {
                                onCheckForUpdates()
                            }
                        },
                        enabled = updateState !is AppUpdateState.Checking,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("check_ota_update_button"),
                        shape = IosPillShape
                    ) {
                        if (updateState is AppUpdateState.Checking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_download),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(buttonLabel, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Account Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentUserName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (currentUserEmail.isNotBlank()) {
                        Text(
                            text = currentUserEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        signOutUser(credentialManager, scope)
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Text("Keluar Akun")
                }
            }
        }
    }
}
