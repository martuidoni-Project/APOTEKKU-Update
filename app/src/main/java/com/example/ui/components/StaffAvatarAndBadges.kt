package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.CategoryStockStat
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelSmall
import com.example.ui.theme.TabularTitleLarge
import com.example.util.ExpiryStatus

private val PillShape = RoundedCornerShape(999.dp)
private val MetricCardShape = RoundedCornerShape(20.dp)

@Composable
fun WarehouseBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.border(
            width = 0.75.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
            shape = PillShape
        ),
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = PillShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_warehouse),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "GUDANG",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
fun ExpiryStatusPill(status: ExpiryStatus, daysRemaining: Long, modifier: Modifier = Modifier) {
    val (bg, fg, text) = when (status) {
        ExpiryStatus.EXPIRED -> Triple(
            ApotekStatusColors.DangerBg,
            ApotekStatusColors.Danger,
            "Kadaluarsa"
        )
        ExpiryStatus.CRITICAL_30 -> Triple(
            ApotekStatusColors.DangerBg,
            ApotekStatusColors.Danger,
            "ED ${daysRemaining}h"
        )
        ExpiryStatus.WARNING_90 -> Triple(
            ApotekStatusColors.WarningBg,
            ApotekStatusColors.Warning,
            "ED ${daysRemaining}h"
        )
        ExpiryStatus.SAFE -> Triple(
            ApotekStatusColors.SafeBg,
            ApotekStatusColors.Safe,
            "Aman"
        )
    }
    Row(
        modifier = modifier
            .background(bg, PillShape)
            .border(0.6.dp, fg.copy(alpha = 0.24f), PillShape)
            .padding(horizontal = 8.dp, vertical = 3.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.5.dp)
                .clip(CircleShape)
                .background(fg)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun StockStatusPill(stock: Int, minStock: Int, unit: String, modifier: Modifier = Modifier) {
    val (bg, fg, label) = when {
        stock <= 0 -> Triple(ApotekStatusColors.DangerBg, ApotekStatusColors.Danger, "Habis (0)")
        stock <= minStock -> Triple(ApotekStatusColors.WarningBg, ApotekStatusColors.Warning, "Menipis: $stock $unit")
        else -> Triple(ApotekStatusColors.SafeBg, ApotekStatusColors.Safe, "$stock $unit")
    }
    Row(
        modifier = modifier
            .background(bg, PillShape)
            .border(0.6.dp, fg.copy(alpha = 0.24f), PillShape)
            .padding(horizontal = 8.dp, vertical = 3.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.5.dp)
                .clip(CircleShape)
                .background(fg)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun MetricHighlightCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val surfaceGradient = Brush.linearGradient(
        colors = listOf(
            accentColor.copy(alpha = 0.11f),
            colorScheme.surfaceContainerLowest
        ),
        start = Offset(0f, 0f),
        end = Offset(420f, 260f)
    )

    Column(
        modifier = modifier
            .clip(MetricCardShape)
            .background(colorScheme.surfaceContainerLowest)
            .background(surfaceGradient)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.92f, size.height * 0.10f),
                        radius = size.width * 0.65f
                    ),
                    center = Offset(size.width * 0.92f, size.height * 0.10f),
                    radius = size.width * 0.65f
                )
            }
            .border(
                width = 0.9.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.36f),
                        colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                ),
                shape = MetricCardShape
            )
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentColor.copy(alpha = 0.16f))
                    .border(0.75.dp, accentColor.copy(alpha = 0.28f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = value,
            style = TabularTitleLarge,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CategoryStockChart(
    stats: List<CategoryStockStat>,
    modifier: Modifier = Modifier
) {
    if (stats.isEmpty()) return
    val maxUnits = stats.maxOf { it.totalUnits }.coerceAtLeast(1)
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.tertiary

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(
                0.75.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                MaterialTheme.shapes.large
            ),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Distribusi Stok per Kategori",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            stats.forEachIndexed { idx, stat ->
                val ratio = (stat.totalUnits.toFloat() / maxUnits.toFloat()).coerceIn(0f, 1f)
                val barColor = if (idx % 2 == 0) primaryColor else secondaryColor
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${stat.category} (${stat.skuCount} item)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${stat.totalUnits} unit",
                            style = MonoLabelSmall,
                            fontWeight = FontWeight.Bold,
                            color = barColor
                        )
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                    ) {
                        drawRoundRect(
                            color = barColor.copy(alpha = 0.14f),
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                        )
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset.Zero,
                            size = Size(size.width * ratio, size.height),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}
