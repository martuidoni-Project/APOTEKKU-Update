package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.ApotekStatusColors
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateHelper
import com.example.update.AppUpdateState
import kotlin.math.roundToInt

/**
 * Material 3 Bottom Sheet + animated Progress Bar for in-app APK updates
 * matching the approved Bottom Sheet visual reference.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateBottomSheet(
    state: AppUpdateState,
    onStartDownload: (AppReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
    onOpenDownloadedApk: () -> Unit,
    onOpenInBrowser: (String) -> Unit
) {
    val release = when (state) {
        is AppUpdateState.Available -> state.release
        is AppUpdateState.Downloading -> state.release
        is AppUpdateState.ReadyToInstall -> state.release
        is AppUpdateState.Error -> state.release
        else -> return
    }
    val allowDismiss = !release.isMandatory || state is AppUpdateState.Downloading
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { allowDismiss }
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (allowDismiss) onDismiss()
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
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .testTag("ota_update_bottom_sheet"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top icon badge
            val isReady = state is AppUpdateState.ReadyToInstall
            val isError = state is AppUpdateState.Error
            Surface(
                shape = CircleShape,
                color = when {
                    isReady -> ApotekStatusColors.SafeBg
                    isError -> ApotekStatusColors.WarningBg
                    else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                },
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when {
                        isReady -> Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Pembaruan siap dipasang",
                            tint = ApotekStatusColors.Safe,
                            modifier = Modifier.size(34.dp)
                        )
                        isError -> Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = "Unduhan gagal",
                            tint = ApotekStatusColors.Warning,
                            modifier = Modifier.size(32.dp)
                        )
                        else -> Icon(
                            painter = painterResource(id = R.drawable.ic_download),
                            contentDescription = "Unduh pembaruan",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }

            // Title & subtitle
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val title = when (state) {
                    is AppUpdateState.Available -> "Pembaruan Tersedia v${release.versionName}"
                    is AppUpdateState.Downloading -> "Mengunduh Pembaruan v${release.versionName}"
                    is AppUpdateState.ReadyToInstall -> "Pembaruan v${release.versionName} Siap"
                    is AppUpdateState.Error -> "Gagal Mengunduh v${release.versionName}"
                    else -> ""
                }
                val subtitle = when (state) {
                    is AppUpdateState.Available -> {
                        val sizePart = if (release.fileSizeBytes > 0L) {
                            " • ${AppUpdateHelper.formatBytesMb(release.fileSizeBytes)}"
                        } else {
                            ""
                        }
                        "Versi terpasang v${BuildConfig.VERSION_NAME} → v${release.versionName}$sizePart"
                    }
                    is AppUpdateState.Downloading ->
                        "Tetap gunakan aplikasi selagi mengunduh di latar belakang"
                    is AppUpdateState.ReadyToInstall ->
                        "File ${state.fileName} tersimpan di folder Unduhan. Ketuk Pasang Sekarang lalu pilih file APK untuk menginstall."
                    is AppUpdateState.Error -> state.message
                    else -> ""
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Progress bar for Downloading / ReadyToInstall states
            if (state is AppUpdateState.Downloading || state is AppUpdateState.ReadyToInstall) {
                val rawProgress = when (state) {
                    is AppUpdateState.Downloading ->
                        AppUpdateHelper.computeDownloadProgress(state.downloadedBytes, state.totalBytes)
                    is AppUpdateState.ReadyToInstall -> 1f
                    else -> 0f
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ota_download_progress_section"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (rawProgress != null) {
                        val animatedProgress by animateFloatAsState(
                            targetValue = rawProgress,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "ota_progress"
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (state is AppUpdateState.ReadyToInstall) {
                                            ApotekStatusColors.Safe
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        }
                                    )
                            )
                        }
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }

                    val progressLabel = when (state) {
                        is AppUpdateState.Downloading -> {
                            val pct = rawProgress?.let { "${(it * 100f).roundToInt()}% • " }.orEmpty()
                            val sizeText = if (state.totalBytes > 0L) {
                                "${AppUpdateHelper.formatBytesMb(state.downloadedBytes)} / ${AppUpdateHelper.formatBytesMb(state.totalBytes)}"
                            } else {
                                AppUpdateHelper.formatBytesMb(state.downloadedBytes)
                            }
                            pct to sizeText
                        }
                        is AppUpdateState.ReadyToInstall -> {
                            val totalText = if (release.fileSizeBytes > 0L) {
                                AppUpdateHelper.formatBytesMb(release.fileSizeBytes)
                            } else {
                                "Selesai diunduh"
                            }
                            "100% • " to totalText
                        }
                        else -> "" to ""
                    }
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) {
                                append(progressLabel.first)
                            }
                            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                                append(progressLabel.second)
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("ota_download_progress_text")
                    )
                }
            }

            // Release notes card
            val bullets = AppUpdateHelper.parseReleaseNotesBullets(release.releaseNotes)
            if (bullets.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(16.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) {
                                    append("Apa yang baru: ")
                                }
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                                    append(bullets.joinToString(" • "))
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Primary / Secondary Action Buttons (all >= 48.dp height)
            when (state) {
                is AppUpdateState.Available -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!release.isMandatory) {
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = IosPillShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("ota_later_button")
                            ) {
                                Text("Nanti", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Button(
                            onClick = { onStartDownload(release) },
                            shape = IosPillShape,
                            modifier = Modifier
                                .weight(1.2f)
                                .heightIn(min = 48.dp)
                                .testTag("ota_download_button")
                        ) {
                            Text("Unduh Pembaruan", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    TextButton(
                        onClick = { onOpenInBrowser(release.apkUrl) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ota_open_browser_button")
                    ) {
                        Text("Buka Link Unduhan di Browser")
                    }
                }

                is AppUpdateState.Downloading -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = IosPillShape,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("ota_hide_button")
                        ) {
                            Text("Sembunyikan", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Button(
                            onClick = onCancelDownload,
                            shape = IosPillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("ota_cancel_button")
                        ) {
                            Text("Batalkan", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }

                is AppUpdateState.ReadyToInstall -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onOpenDownloadedApk,
                            shape = IosPillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ApotekStatusColors.Safe,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ota_install_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Pasang Sekarang", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!release.isMandatory) {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    shape = IosPillShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("ota_install_later_button")
                                ) {
                                    Text("Pasang Nanti", fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                            TextButton(
                                onClick = { onOpenInBrowser(release.apkUrl) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("ota_ready_browser_button")
                            ) {
                                Text("Buka di Browser", maxLines = 1)
                            }
                        }
                    }
                }

                is AppUpdateState.Error -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onOpenInBrowser(release.apkUrl) },
                            shape = IosPillShape,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("ota_error_browser_button")
                        ) {
                            Text("Via Browser", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Button(
                            onClick = { onStartDownload(release) },
                            shape = IosPillShape,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("ota_retry_button")
                        ) {
                            Text("Coba Lagi", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }

                else -> Unit
            }
        }
    }
}
