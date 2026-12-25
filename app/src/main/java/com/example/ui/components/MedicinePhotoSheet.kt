package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.remote.Medicine
import com.example.ui.DetectedPackageInfo
import com.example.ui.PackageScanUiState
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelSmall
import com.example.util.Formatters
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MedicinePhotoSheet(
    scanState: PackageScanUiState,
    catalogMedicines: List<Medicine>,
    onPrimaryPhotoSelected: (Uri) -> Unit,
    onSecondaryPhotoSelected: (Uri) -> Unit,
    onProceedAddStock: (existingMedicine: Medicine, info: DetectedPackageInfo) -> Unit,
    onProceedCreateNew: (info: DetectedPackageInfo) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var captureAsSecondary by remember { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            if (captureAsSecondary) onSecondaryPhotoSelected(uri) else onPrimaryPhotoSelected(uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempPackagePhotoUri(context)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        }
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            if (captureAsSecondary) onSecondaryPhotoSelected(uri) else onPrimaryPhotoSelected(uri)
        }
    }

    fun launchCamera(secondary: Boolean) {
        captureAsSecondary = secondary
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            val uri = createTempPackagePhotoUri(context)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            onReset()
            onDismiss()
        },
        sheetState = sheetState,
        shape = IosSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.36f),
        dragHandle = { IosSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_medication),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Foto Box Obat / Botol Sirup",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Deteksi nama obat, dosis, pabrik, kategori, batch & ED",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = {
                        onReset()
                        onDismiss()
                    }
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup")
                }
            }

            when (scanState) {
                is PackageScanUiState.Idle -> {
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
                                    text = "Deteksi Kemasan Obat Teliti",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "Foto bagian depan box atau label botol sirup dengan cahaya cukup. Sistem otomatis membaca merek, dosis/ml, kandungan, pabrik, kategori rak apotek, nomor batch, dan tanggal kadaluarsa.",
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
                            onClick = { launchCamera(secondary = false) },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("package_take_photo_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_camera), contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Kamera", fontWeight = FontWeight.Bold)
                        }

                        FilledTonalButton(
                            onClick = {
                                captureAsSecondary = false
                                pickMediaLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("package_pick_gallery_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_photo_library), contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Dari Galeri", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                is PackageScanUiState.Analyzing -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        scanState.primaryPreview?.let { bmp ->
                            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = "Pratinjau foto kemasan",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(150.dp)
                                    .clip(MaterialTheme.shapes.medium)
                            )
                        }
                        scanState.secondaryPreview?.let { bmp ->
                            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = "Pratinjau foto sisi batch",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(150.dp)
                                    .clip(MaterialTheme.shapes.medium)
                            )
                        }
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
                                    text = "Membaca label box / botol...",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Mengenali nama, dosis, pabrik, batch, dan ED",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                is PackageScanUiState.Error -> {
                    scanState.primaryPreview?.let { bmp ->
                        val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "Foto kemasan",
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onReset,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pilih Foto Lain")
                        }
                        Button(
                            onClick = { launchCamera(secondary = false) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Foto Ulang")
                        }
                    }
                }

                is PackageScanUiState.Result -> {
                    val info = scanState.info
                    var selectedMatchedId by remember(info) { mutableStateOf(info.matchedMedicineId) }
                    var showMatchSelector by remember { mutableStateOf(false) }
                    val matchedMed = remember(selectedMatchedId, catalogMedicines) {
                        selectedMatchedId?.let { id -> catalogMedicines.firstOrNull { it.id == id } }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        info.primaryPreviewBitmap?.let { bmp ->
                            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = "Foto kemasan utama",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(115.dp)
                                    .clip(MaterialTheme.shapes.medium)
                            )
                        }
                        info.secondaryPreviewBitmap?.let { bmp ->
                            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = "Foto sisi batch dan ED",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(115.dp)
                                    .clip(MaterialTheme.shapes.medium)
                            )
                        }
                    }

                    // Match status banner + manual link selector
                    Box {
                        Surface(
                            onClick = { if (catalogMedicines.isNotEmpty()) showMatchSelector = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = if (matchedMed != null) ApotekStatusColors.SafeBg else ApotekStatusColors.InfoBg
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (matchedMed != null) {
                                        "Cocok dengan Stok Ada: ${matchedMed.name} (${matchedMed.stock} ${matchedMed.unit})"
                                    } else {
                                        "Terdeteksi Sebagai Barang Baru • ${info.packageType}"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (matchedMed != null) ApotekStatusColors.Safe else ApotekStatusColors.Info
                                )
                                if (catalogMedicines.isNotEmpty()) {
                                    Text(
                                        text = "Ketuk untuk ubah tautan ke barang gudang lain / jadikan baru",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (matchedMed != null) ApotekStatusColors.Safe else ApotekStatusColors.Info
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showMatchSelector,
                            onDismissRequest = { showMatchSelector = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("+ Jadikan Barang Baru") },
                                onClick = {
                                    selectedMatchedId = null
                                    showMatchSelector = false
                                }
                            )
                            catalogMedicines.forEach { med ->
                                val mfgSuffix = med.manufacturer.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
                                DropdownMenuItem(
                                    text = { Text("${med.name}$mfgSuffix (${med.stock} ${med.unit})") },
                                    onClick = {
                                        selectedMatchedId = med.id
                                        showMatchSelector = false
                                    }
                                )
                            }
                        }
                    }

                    // Detailed read summary card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                MaterialTheme.shapes.medium
                            ),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = info.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (info.genericName.isNotBlank() && !info.genericName.equals(info.name, ignoreCase = true)) {
                                Text(
                                    text = "Kandungan: ${info.genericName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DetectedFieldChip("Kategori: ${info.category}")
                                DetectedFieldChip("Satuan: ${info.unit}")
                                if (info.manufacturer.isNotBlank()) {
                                    DetectedFieldChip("Pabrik: ${info.manufacturer}")
                                }
                                if (info.batchNumber.isNotBlank()) {
                                    DetectedFieldChip("Batch: ${info.batchNumber}")
                                }
                                val edFormatted = info.expiryDateMillis?.let { Formatters.formatDateShort(it) }
                                if (edFormatted != null) {
                                    DetectedFieldChip("ED: $edFormatted")
                                }
                                if (info.barcode.isNotBlank()) {
                                    DetectedFieldChip("Barcode: ${info.barcode}")
                                }
                            }
                            Text(
                                text = info.detectionNotes,
                                style = MonoLabelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Second angle option (very helpful when Batch & ED are on box side/bottle neck)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { launchCamera(secondary = true) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("package_add_second_angle_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (info.secondaryPreviewBitmap == null) "Foto Sisi Batch/ED" else "Ulang Foto Sisi Batch/ED",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = onReset) {
                            Text("Foto Ulang")
                        }
                    }

                    if (matchedMed != null) {
                        Button(
                            onClick = { onProceedAddStock(matchedMed, info) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("package_proceed_restock_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Lanjut Tambah Stok (${matchedMed.name})", fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = { onProceedCreateNew(info.copy(matchedMedicineId = null)) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Atau Simpan Sebagai Barang Baru")
                        }
                    } else {
                        Button(
                            onClick = { onProceedCreateNew(info) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("package_proceed_create_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Lanjut Simpan Barang Baru", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetectedFieldChip(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

fun createTempPackagePhotoUri(context: Context): Uri {
    val dir = File(context.cacheDir, "packages").apply { mkdirs() }
    val cutoff = System.currentTimeMillis() - 10 * 60 * 1000L
    dir.listFiles()?.forEach { file ->
        if (file.lastModified() < cutoff) file.delete()
    }
    val file = File(dir, "pkg_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
}

@Composable
fun PackageInlineCaptureStrip(
    title: String,
    subtitle: String,
    scanState: PackageScanUiState,
    onAnalyzePrimary: (Uri) -> Unit,
    onAnalyzeSecondary: (Uri) -> Unit,
    onReset: () -> Unit,
    cameraTestTag: String,
    galleryTestTag: String
) {
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var captureAsSecondary by remember { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            if (captureAsSecondary) onAnalyzeSecondary(uri) else onAnalyzePrimary(uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempPackagePhotoUri(context)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        }
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            if (captureAsSecondary) onAnalyzeSecondary(uri) else onAnalyzePrimary(uri)
        }
    }

    fun launchCamera(secondary: Boolean) {
        captureAsSecondary = secondary
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            val uri = createTempPackagePhotoUri(context)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_auto_awesome),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
            }

            when (scanState) {
                is PackageScanUiState.Analyzing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Membaca label box / botol...",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                is PackageScanUiState.Error -> {
                    Text(
                        text = scanState.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = ApotekStatusColors.Danger
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { launchCamera(secondary = false) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(cameraTestTag)
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_camera), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Foto Ulang")
                        }
                        TextButton(onClick = onReset) {
                            Text("Reset")
                        }
                    }
                }
                is PackageScanUiState.Result -> {
                    Text(
                        text = "Terisi: ${scanState.info.detectionNotes}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ApotekStatusColors.Safe,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { launchCamera(secondary = true) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Foto Sisi Batch/ED",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = onReset) {
                            Text("Foto Baru")
                        }
                    }
                }
                is PackageScanUiState.Idle -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { launchCamera(secondary = false) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(cameraTestTag)
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_camera), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Kamera Box/Botol", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                captureAsSecondary = false
                                pickMediaLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(0.85f)
                                .testTag(galleryTestTag)
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_photo_library), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Galeri", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

