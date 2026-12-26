package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.local.cashier.CashierProduct
import com.example.data.remote.Medicine
import com.example.ui.InvoiceIntakeMetadata
import com.example.ui.InvoiceScanUiState
import com.example.ui.ReviewInvoiceLine
import com.example.ui.theme.ApotekStatusColors
import java.io.File

@Composable
fun InvoiceScanSheet(
    scanState: InvoiceScanUiState,
    catalogMedicines: List<Medicine>,
    cashierProductsById: Map<String, CashierProduct> = emptyMap(),
    onPhotoSelected: (Uri) -> Unit,
    onPhotosSelected: (List<Uri>) -> Unit = { uris -> uris.firstOrNull()?.let(onPhotoSelected) },
    onAppendInvoicePhotos: (List<Uri>) -> Unit = {},
    onRetryAnalyze: () -> Unit = {},
    onConfirmIntake: (
        invoiceNumber: String,
        supplierName: String,
        lines: List<ReviewInvoiceLine>,
        metadata: InvoiceIntakeMetadata
    ) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var appendCameraMode by remember { mutableStateOf(false) }
    var showCloseConfirm by remember { mutableStateOf(false) }

    val isIdle = scanState is InvoiceScanUiState.Idle
    val isReview = scanState is InvoiceScanUiState.Review

    fun handleCloseAction() {
        when (scanState) {
            is InvoiceScanUiState.Idle -> onDismiss()
            is InvoiceScanUiState.Analyzing -> onDismiss()
            is InvoiceScanUiState.Review -> showCloseConfirm = true
            is InvoiceScanUiState.Error -> {
                onReset()
                onDismiss()
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        val isAppend = appendCameraMode
        appendCameraMode = false
        if (success && uri != null) {
            if (isAppend) {
                onAppendInvoicePhotos(listOf(uri))
            } else {
                onPhotoSelected(uri)
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempInvoiceUri(context, cleanExisting = !appendCameraMode)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            appendCameraMode = false
        }
    }

    val pickMultiMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onPhotosSelected(uris)
        }
    }

    val appendMultiMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAppendInvoicePhotos(uris)
        }
    }

    fun launchCameraCapture(appendPage: Boolean = false) {
        appendCameraMode = appendPage
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            val uri = createTempInvoiceUri(context, cleanExisting = !appendPage)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = { if (isIdle) onDismiss() else handleCloseAction() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler {
            handleCloseAction()
        }

        val backdropInteraction = remember { MutableInteractionSource() }
        val sheetInteraction = remember { MutableInteractionSource() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.36f))
                .statusBarsPadding()
                .clickable(
                    interactionSource = backdropInteraction,
                    indication = null,
                    enabled = isIdle
                ) {
                    onDismiss()
                },
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isReview) Modifier.fillMaxHeight(0.97f) else Modifier)
                    .clickable(
                        interactionSource = sheetInteraction,
                        indication = null
                    ) { /* Consume taps inside sheet so backdrop is never triggered */ }
                    .testTag("invoice_scan_sheet_container"),
                shape = IosSheetShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isReview) Modifier.fillMaxHeight() else Modifier)
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = if (isReview) 16.dp else 20.dp)
                        .padding(
                            top = if (isReview) 12.dp else 16.dp,
                            bottom = if (isReview) 12.dp else 20.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(if (isReview) 8.dp else 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_receipt),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = if (isReview) "Hasil Scan Faktur" else "Tambah Stok dari Foto Faktur",
                                    style = if (isReview) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (scanState is InvoiceScanUiState.Review) {
                                        "${scanState.pageCount} hal. • ${scanState.lines.size} barang terbaca • Gulir untuk cek"
                                    } else {
                                        "Foto faktur PBF untuk baca obat & tambah stok otomatis"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { handleCloseAction() },
                            modifier = Modifier.testTag("invoice_sheet_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Tutup")
                        }
                    }
                    if (isReview) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    }

            when (scanState) {
                is InvoiceScanUiState.Idle -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_auto_awesome),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            Text(
                                text = "Pembacaan Faktur Cerdas",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Ambil foto atau pilih 1–5 lembar faktur PBF. AI membaca nama obat, konversi kemasan, HNA/diskon/PPN, batch, ED, serta belajar dari arsip faktur sebelumnya.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { launchCameraCapture(appendPage = false) },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("invoice_take_photo_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_camera), contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Foto Faktur", fontWeight = FontWeight.Bold)
                    }

                    FilledTonalButton(
                        onClick = {
                            pickMultiMediaLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("invoice_pick_gallery_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_photo_library), contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Galeri (1–5)", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }

            is InvoiceScanUiState.Analyzing -> {
                scanState.previewBitmap?.let { bmp ->
                    val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "Pratinjau faktur",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                        Column {
                            Text(
                                text = if (scanState.pageCount > 1) {
                                    "Menganalisis ${scanState.pageCount} halaman faktur..."
                                } else {
                                    "Menganalisis isi faktur..."
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = scanState.statusMessage
                                    ?: "Membaca obat, harga HNA/diskon, batch, ED & verifikasi total",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

                is InvoiceScanUiState.Error -> {
                    scanState.previewBitmap?.let { bmp ->
                        val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "Foto faktur",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                                .clip(MaterialTheme.shapes.medium)
                        )
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = ApotekStatusColors.DangerBg
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = ApotekStatusColors.Danger
                            )
                            Text(
                                text = scanState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = ApotekStatusColors.Danger
                            )
                        }
                    }
                    if (scanState.previewBitmap != null) {
                        Button(
                            onClick = onRetryAnalyze,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("invoice_retry_analyze_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Text("Coba Analisis Lagi", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onReset,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Pilih Foto Lain")
                        }
                        OutlinedButton(
                            onClick = { launchCameraCapture() },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Foto Ulang")
                        }
                    }
                }

                is InvoiceScanUiState.Review -> {
                    InvoiceReviewContent(
                        scanState = scanState,
                        catalogMedicines = catalogMedicines,
                        cashierProductsById = cashierProductsById,
                        onAppendCameraPage = { launchCameraCapture(appendPage = true) },
                        onAppendGalleryPages = {
                            appendMultiMediaLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onRetake = onReset,
                        onConfirmIntake = onConfirmIntake
                    )
                }
                    }
                }
            }
        }
    }

    if (showCloseConfirm) {
        IosAlertPopup(
            title = "Tutup Panel Faktur?",
            message = "Hasil pembacaan faktur belum disimpan ke gudang. Pilih Tutup Sementara untuk melanjutkan nanti tanpa memotret ulang.",
            confirmLabel = "Tutup Sementara",
            dismissLabel = "Lanjut Cek",
            onConfirm = {
                showCloseConfirm = false
                onDismiss()
            },
            onDismiss = { showCloseConfirm = false }
        )
    }
}

private fun createTempInvoiceUri(context: Context, cleanExisting: Boolean = true): Uri {
    val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
    val staleCutoff = System.currentTimeMillis() - 30L * 60L * 1000L
    dir.listFiles()?.forEach { file ->
        if (cleanExisting || file.lastModified() < staleCutoff) {
            file.delete()
        }
    }
    val file = File(dir, "faktur_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
}
