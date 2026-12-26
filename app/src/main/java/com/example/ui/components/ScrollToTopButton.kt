package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Floating pill button that appears once the user scrolls down a list
 * and smoothly returns them to the very top with a single tap.
 */
@Composable
fun ScrollToTopButton(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    showAfterItemIndex: Int = 2,
    testTag: String = "scroll_to_top_button"
) {
    val scope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    val isDarkTheme = colorScheme.background.luminance() < 0.5f
    val showButton by remember(listState, showAfterItemIndex) {
        derivedStateOf {
            listState.firstVisibleItemIndex >= showAfterItemIndex ||
                (listState.firstVisibleItemIndex > 0 && listState.firstVisibleItemScrollOffset > 280)
        }
    }

    AnimatedVisibility(
        visible = showButton,
        modifier = modifier,
        enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
            scaleIn(
                initialScale = 0.8f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ),
        exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
            scaleOut(targetScale = 0.8f, animationSpec = spring(stiffness = Spring.StiffnessMedium))
    ) {
        Surface(
            onClick = {
                scope.launch {
                    if (listState.firstVisibleItemIndex > 20) {
                        listState.scrollToItem(8)
                    }
                    listState.animateScrollToItem(0)
                }
            },
            shape = CircleShape,
            color = colorScheme.surfaceContainerLowest,
            contentColor = colorScheme.primary,
            shadowElevation = 0.dp,
            border = BorderStroke(
                width = if (isDarkTheme) 1.dp else 1.2.dp,
                color = if (isDarkTheme) {
                    colorScheme.outlineVariant.copy(alpha = 0.7f)
                } else {
                    colorScheme.outline.copy(alpha = 0.36f)
                }
            ),
            modifier = Modifier
                .size(48.dp)
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "Kembali ke atas",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}
