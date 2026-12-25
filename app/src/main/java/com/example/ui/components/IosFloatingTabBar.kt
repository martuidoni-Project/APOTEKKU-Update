package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class IosFloatingTabItem(
    val id: String,
    val label: String,
    val iconRes: Int,
    val badgeCount: Int = 0,
    val testTag: String
)

/**
 * Floating iOS-style capsule bottom navigation bar with a spring-animated
 * sliding selection bubble, subtle specular glass rim, and badge counters.
 * Designed without heavy GPU blur passes so scrolling stays smooth on low-RAM devices.
 */
@Composable
fun IosFloatingTabBar(
    tabs: List<IosFloatingTabItem>,
    selectedIndex: Int,
    isDarkTheme: Boolean,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (tabs.isEmpty()) return

    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val safeSelectedIndex = selectedIndex.coerceIn(0, tabs.lastIndex)

    val dockGradient = if (isDarkTheme) {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                colorScheme.surfaceContainer.copy(alpha = 0.92f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.surfaceContainerLowest.copy(alpha = 0.97f),
                colorScheme.surfaceContainerLow.copy(alpha = 0.93f)
            )
        )
    }

    val dockBorderBrush = if (isDarkTheme) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.24f),
                colorScheme.outlineVariant.copy(alpha = 0.38f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.95f),
                colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        )
    }

    val bubbleGradient = if (isDarkTheme) {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.primary.copy(alpha = 0.32f),
                colorScheme.primary.copy(alpha = 0.18f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.primaryContainer.copy(alpha = 0.96f),
                colorScheme.primaryContainer.copy(alpha = 0.72f)
            )
        )
    }

    val bubbleBorderBrush = if (isDarkTheme) {
        Brush.verticalGradient(
            colors = listOf(
                colorScheme.primary.copy(alpha = 0.48f),
                colorScheme.primary.copy(alpha = 0.16f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.88f),
                colorScheme.primary.copy(alpha = 0.24f)
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .height(66.dp)
                .shadow(
                    elevation = if (isDarkTheme) 18.dp else 14.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = if (isDarkTheme) 0.52f else 0.16f),
                    spotColor = Color.Black.copy(alpha = if (isDarkTheme) 0.42f else 0.14f)
                )
                .clip(CircleShape)
                .background(dockGradient, CircleShape)
                .border(1.dp, dockBorderBrush, CircleShape)
                .padding(horizontal = 5.dp, vertical = 5.dp)
                .testTag("ios_floating_tab_bar")
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val tabWidth = maxWidth / tabs.size
                val bubbleOffsetX by animateDpAsState(
                    targetValue = tabWidth * safeSelectedIndex,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "ios_floating_bubble_offset"
                )

                // Sliding active glass bubble behind the selected tab
                Box(
                    modifier = Modifier
                        .offset(x = bubbleOffsetX)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(bubbleGradient, CircleShape)
                        .border(1.dp, bubbleBorderBrush, CircleShape)
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    tabs.forEachIndexed { index, tab ->
                        val isSelected = index == safeSelectedIndex
                        val contentColor by animateColorAsState(
                            targetValue = if (isSelected) colorScheme.primary else colorScheme.onSurfaceVariant,
                            animationSpec = tween(durationMillis = 180),
                            label = "ios_tab_color_${tab.id}"
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.09f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "ios_tab_scale_${tab.id}"
                        )
                        val interactionSource = remember(tab.id) { MutableInteractionSource() }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .semantics {
                                    role = Role.Tab
                                    selected = isSelected
                                }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = ripple(
                                        bounded = true,
                                        color = colorScheme.primary.copy(alpha = 0.25f)
                                    ),
                                    onClick = {
                                        if (!isSelected) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        onSelectIndex(index)
                                    }
                                )
                                .testTag(tab.testTag),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 2.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(tab.iconRes),
                                        contentDescription = tab.label,
                                        tint = contentColor,
                                        modifier = Modifier.size(21.dp)
                                    )
                                    if (tab.badgeCount > 0) {
                                        val badgeText = if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString()
                                        Surface(
                                            shape = CircleShape,
                                            color = colorScheme.error,
                                            contentColor = colorScheme.onError,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 9.dp, y = (-5).dp)
                                                .sizeIn(minWidth = 16.dp, minHeight = 16.dp)
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isDarkTheme) {
                                                        colorScheme.surfaceContainerHigh
                                                    } else {
                                                        colorScheme.surfaceContainerLowest
                                                    },
                                                    shape = CircleShape
                                                )
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 4.dp)
                                            ) {
                                                Text(
                                                    text = badgeText,
                                                    fontSize = 8.5.sp,
                                                    lineHeight = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = tab.label,
                                    fontSize = 9.5.sp,
                                    lineHeight = 11.sp,
                                    letterSpacing = (-0.25).sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = contentColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
