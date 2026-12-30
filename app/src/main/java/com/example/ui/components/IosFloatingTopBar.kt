package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
 * Floating glass capsule top bar matching [IosFloatingTabBar] with zero shadow.
 * On compact screens (< 420dp), secondary actions (Theme & Share/Sync) tuck cleanly
 * into the right overflow menu so the warehouse title never truncates abruptly.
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
    var showOverflowMenu by remember { mutableStateOf(false) }

    val bubbleGradient = if (isDarkTheme) {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                colorScheme.surfaceContainerLowest.copy(alpha = 0.94f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.surfaceContainerLowest,
                colorScheme.surfaceContainerLowest.copy(alpha = 0.96f)
            )
        )
    }

    val bubbleBorderBrush = if (isDarkTheme) {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.primary.copy(alpha = 0.28f),
                colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.primary.copy(alpha = 0.20f),
                colorScheme.outlineVariant.copy(alpha = 0.65f)
            )
        )
    }

    val bubbleBorderWidth = if (isDarkTheme) 0.9.dp else 1.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("ios_floating_top_bar")
    ) {
        val isCompactWidth = maxWidth < 420.dp
        val showInlineBadge = !isOnCashier && maxWidth >= 420.dp

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left capsule: brand indicator / back button + warehouse status
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clip(CircleShape)
                    .background(bubbleGradient, CircleShape)
                    .border(bubbleBorderWidth, bubbleBorderBrush, CircleShape)
                    .padding(
                        start = if (isOnCashier) 4.dp else 12.dp,
                        end = 14.dp,
                        top = 6.dp,
                        bottom = 6.dp
                    )
                    .testTag("ios_floating_top_title_bubble"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                } else {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary.copy(alpha = if (isDarkTheme) 0.20f else 0.12f))
                            .border(
                                width = 1.dp,
                                color = colorScheme.primary.copy(alpha = if (isDarkTheme) 0.45f else 0.25f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_medication),
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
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
                        text = if (!isOnCashier && !showInlineBadge && subtitle.isNotBlank()) {
                            subtitle
                        } else if (!isOnCashier && !showInlineBadge) {
                            "Gudang Aktif"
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

            // Right capsule: crisp icons with full 48dp touch targets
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
                                tint = colorScheme.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                if (isOnCashier || !isCompactWidth) {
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
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (!isOnCashier && !isCompactWidth) {
                    IconButton(
                        onClick = onOpenShareSync,
                        modifier = Modifier.testTag("topbar_share_sync_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Bagikan APK & sinkron realtime",
                            tint = colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (!isOnCashier) {
                    IconButton(
                        onClick = onCheckAlerts,
                        modifier = Modifier.testTag("topbar_alert_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (totalAlerts > 0) {
                                    Badge(
                                        containerColor = colorScheme.error,
                                        contentColor = colorScheme.onError
                                    ) {
                                        Text(if (totalAlerts > 99) "99+" else totalAlerts.toString())
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = "Cek notifikasi stok & kadaluarsa",
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                if (!isOnCashier && isCompactWidth) {
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("topbar_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Menu lainnya",
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (isDarkTheme) "Mode Terang" else "Mode Gelap",
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(
                                            if (isDarkTheme) R.drawable.ic_light_mode else R.drawable.ic_dark_mode
                                        ),
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleTheme()
                                },
                                modifier = Modifier.testTag("topbar_theme_toggle_button")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Bagikan & Sinkron",
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenShareSync()
                                },
                                modifier = Modifier.testTag("topbar_share_sync_button")
                            )
                        }
                    }
                }
            }
        }
    }
}
