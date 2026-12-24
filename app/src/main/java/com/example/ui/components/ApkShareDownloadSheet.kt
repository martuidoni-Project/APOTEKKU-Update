package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.update.AppUpdateHelper
import com.example.util.ApkFileInfo
import com.example.util.SavedApkResult
import kotlin.math.roundToInt

sealed interface ApkDownloadUiState {
    data object Idle : ApkDownloadUiState
    data class Downloading(
        val copiedBytes: Long,
        val totalBytes: Long
    ) : ApkDownloadUiState
    data class Saved(val result: SavedApkResult) : ApkDownloadUiState
    data class Error(val message: String) : ApkDownloadUiState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkShareDownloadSheet(
    apkInfo: ApkFileInfo?,
    downloadState: ApkDownloadUiState,
    isSharingApk: Boolean,
    shareErrorMessage: String?,
    onDownloadApk: () -> Unit,
    onShareApk: () -> Unit,
    onOpenDownloads: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDownloading = downloadState is ApkDownloadUiState.Downloading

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
                .padding(bottom = 24.dp)
                .testTag("auth_apk_menu_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IosSheetHeader(
                title = stringResource(R.string.apk_menu_title),
                subtitle = stringResource(R.string.apk_menu_subtitle),
                onDismiss = onDismiss,
                leadingIcon = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_download),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            )

            // File metadata chip row
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = apkInfo?.fileName ?: "ApotekKu-v${BuildConfig.VERSION_NAME}.apk",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFamily
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (apkInfo != null && apkInfo.sizeBytes > 0L) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = IosPillShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        ) {
                            Text(
                                text = AppUpdateHelper.formatBytesMb(apkInfo.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Option 1: Direct Download APK to Downloads folder
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = IosGroupedCardShape,
                color = when (downloadState) {
                    is ApkDownloadUiState.Saved -> ApotekStatusColors.SafeBg.copy(alpha = 0.55f)
                    is ApkDownloadUiState.Error -> ApotekStatusColors.DangerBg.copy(alpha = 0.55f)
                    else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                },
                border = BorderStroke(
                    1.dp,
                    when (downloadState) {
                        is ApkDownloadUiState.Saved -> ApotekStatusColors.Safe.copy(alpha = 0.45f)
                        is ApkDownloadUiState.Error -> ApotekStatusColors.Danger.copy(alpha = 0.45f)
                        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                    }
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = when (downloadState) {
                                is ApkDownloadUiState.Saved -> ApotekStatusColors.Safe.copy(alpha = 0.16f)
                                is ApkDownloadUiState.Error -> ApotekStatusColors.Danger.copy(alpha = 0.16f)
                                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                when (downloadState) {
                                    is ApkDownloadUiState.Saved -> Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = stringResource(R.string.apk_menu_download_success_title),
                                        tint = ApotekStatusColors.Safe,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    is ApkDownloadUiState.Error -> Icon(
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = ApotekStatusColors.Danger,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    else -> Icon(
                                        painter = painterResource(R.drawable.ic_download),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (downloadState) {
                                    is ApkDownloadUiState.Saved ->
                                        stringResource(R.string.apk_menu_download_success_title)
                                    else -> stringResource(R.string.apk_menu_download_title)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = when (downloadState) {
                                    is ApkDownloadUiState.Saved -> ApotekStatusColors.Safe
                                    is ApkDownloadUiState.Error -> ApotekStatusColors.Danger
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = when (downloadState) {
                                    is ApkDownloadUiState.Saved -> stringResource(
                                        R.string.apk_menu_download_success_desc,
                                        downloadState.result.displayName
                                    )
                                    is ApkDownloadUiState.Error -> downloadState.message
                                    else -> stringResource(R.string.apk_menu_download_desc)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = downloadState is ApkDownloadUiState.Downloading,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        val downloading = downloadState as? ApkDownloadUiState.Downloading
                        if (downloading != null) {
                            val rawProgress = AppUpdateHelper.computeDownloadProgress(
                                downloading.copiedBytes,
                                downloading.totalBytes
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (rawProgress != null) {
                                    val animatedProgress by animateFloatAsState(
                                        targetValue = rawProgress,
                                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        label = "apk_save_progress"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(IosPillShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                                                .clip(IosPillShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(IosPillShape)
                                    )
                                }
                                val pctText = rawProgress?.let { "${(it * 100f).roundToInt()}% • " }.orEmpty()
                                val sizeText = if (downloading.totalBytes > 0L) {
                                    "${AppUpdateHelper.formatBytesMb(downloading.copiedBytes)} / ${AppUpdateHelper.formatBytesMb(downloading.totalBytes)}"
                                } else {
                                    AppUpdateHelper.formatBytesMb(downloading.copiedBytes)
                                }
                                Text(
                                    text = "$pctText$sizeText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    when (downloadState) {
                        is ApkDownloadUiState.Saved -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onOpenDownloads,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ApotekStatusColors.Safe,
                                        contentColor = Color.White
                                    ),
                                    shape = IosPillShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("auth_open_downloads_button")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_download),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.apk_menu_open_downloads),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        else -> {
                            Button(
                                onClick = onDownloadApk,
                                enabled = !isDownloading && !isSharingApk,
                                shape = IosPillShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("auth_download_apk_button")
                            ) {
                                if (isDownloading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.apk_menu_downloading))
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_download),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.apk_menu_download_action),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Option 2: Share APK via system chooser (WhatsApp, Bluetooth, Nearby Share, etc.)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = IosGroupedCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(
                    0.75.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.apk_menu_share_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.apk_menu_share_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!shareErrorMessage.isNullOrBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = ApotekStatusColors.DangerBg
                        ) {
                            Text(
                                text = shareErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = ApotekStatusColors.Danger,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onShareApk,
                        enabled = !isSharingApk && !isDownloading,
                        shape = IosPillShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("auth_send_apk_share_button")
                    ) {
                        if (isSharingApk) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.apk_menu_sharing))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.apk_menu_share_action),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.apk_menu_note_install),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}
