package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.ApotekStatusColors

/**
 * Floating iOS-style glass capsule top bar matching [IosFloatingTabBar] with
 * zero shadow/elevation. Splits branding/status on the left bubble and quick
 * action icons on the right bubble so both stay airy and touch-accessible.
 */
@Composable
fun IosFloatingTopBar(
    title: String,
    subtitle: String,
    isDarkTheme: Boolean,
    isOnCashier: Boolean,
    pendingSaleCount: Int,
    totalAlerts: Int,
    onBackFromCashier: () -> Unit,
    onOpenCashier: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenShareSync: () -> Unit,
    onCheckAlerts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme

    val bubbleGradient = if (isDarkTheme) {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                colorScheme.surfaceContainer.copy(alpha = 0.92f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.surfaceContainerLowest,
                colorScheme.surfaceContainerLowest.copy(alpha = 0.98f)
            )
        )
    }

    val bubbleBorderBrush = if (isDarkTheme) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.24f),
                colorScheme.outlineVariant.copy(alpha = 0.38f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.outline.copy(alpha = 0.34f),
                colorScheme.outline.copy(alpha = 0.44f)
            )
        )
    }

    val bubbleBorderWidth = if (isDarkTheme) 1.dp else 1.2.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("ios_floating_top_bar")
    ) {
        val showInlineBadge = !isOnCashier && maxWidth >= 400.dp

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left capsule: brand title / back button + warehouse status
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clip(CircleShape)
                    .background(bubbleGradient, CircleShape)
                    .border(bubbleBorderWidth, bubbleBorderBrush, CircleShape)
                    .padding(
                        start = if (isOnCashier) 4.dp else 16.dp,
                        end = 14.dp,
                        top = 6.dp,
                        bottom = 6.dp
                    )
                    .testTag("ios_floating_top_title_bubble"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isOnCashier) {
                    IconButton(
                        onClick = onBackFromCashier,
                        modifier = Modifier.testTag("topbar_back_from_cashier")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Kembali ke gudang",
                            tint = colorScheme.onSurface
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (showInlineBadge) {
                            WarehouseBadge()
                        }
                    }
                    Text(
                        text = if (!isOnCashier && !showInlineBadge && !subtitle.contains("Gudang", ignoreCase = true)) {
                            "Gudang • $subtitle"
                        } else {
                            subtitle
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Right capsule: action icons with full 48dp touch targets and zero shadow
            Row(
                modifier = Modifier
                    .heightIn(min = 56.dp)
                    .clip(CircleShape)
                    .background(bubbleGradient, CircleShape)
                    .border(bubbleBorderWidth, bubbleBorderBrush, CircleShape)
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .testTag("ios_floating_top_actions_bubble"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isOnCashier) {
                    IconButton(
                        onClick = onOpenCashier,
                        modifier = Modifier.testTag("topbar_cashier_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (pendingSaleCount > 0) {
                                    Badge(
                                        containerColor = ApotekStatusColors.Warning,
                                        contentColor = colorScheme.surface
                                    ) {
                                        Text(pendingSaleCount.toString())
                                    }
                                }
                            }
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_point_of_sale),
                                contentDescription = "Buka Kasir Offline",
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier.testTag("topbar_theme_toggle_button")
                ) {
                    Icon(
                        painter = painterResource(
                            if (isDarkTheme) R.drawable.ic_light_mode else R.drawable.ic_dark_mode
                        ),
                        contentDescription = if (isDarkTheme) "Beralih ke tema terang" else "Beralih ke tema gelap",
                        tint = colorScheme.onSurface,
                        modifier = Modifier.size(21.dp)
                    )
                }
                if (!isOnCashier) {
                    IconButton(
                        onClick = onOpenShareSync,
                        modifier = Modifier.testTag("topbar_share_sync_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Bagikan APK & sinkron realtime",
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(
                        onClick = onCheckAlerts,
                        modifier = Modifier.testTag("topbar_alert_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (totalAlerts > 0) {
                                    Badge { Text(totalAlerts.toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = "Cek notifikasi stok & kadaluarsa",
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
