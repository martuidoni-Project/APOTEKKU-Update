package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Clinical Emerald & iPhone-Clean Grouped Palette
val EmeraldPrimary = Color(0xFF0A7A68)
val EmeraldOnPrimary = Color(0xFFFFFFFF)
val EmeraldPrimaryContainer = Color(0xFFD6F5EC)
val EmeraldOnPrimaryContainer = Color(0xFF002921)

val TealSecondary = Color(0xFF47645D)
val TealOnSecondary = Color(0xFFFFFFFF)
val TealSecondaryContainer = Color(0xFFE3F0EC)
val TealOnSecondaryContainer = Color(0xFF0F2B25)

val AmberTertiary = Color(0xFFC96800)
val AmberOnTertiary = Color(0xFFFFFFFF)
val AmberTertiaryContainer = Color(0xFFFFE6CC)
val AmberOnTertiaryContainer = Color(0xFF3A1C00)

val ErrorCrimson = Color(0xFFFF3B30)
val ErrorContainerLight = Color(0xFFFFE5E5)
val OnErrorContainerLight = Color(0xFF5A0004)

val SurfaceLight = Color(0xFFF2F2F7)
val SurfaceContainerLowestLight = Color(0xFFFFFFFF)
val SurfaceContainerLowLight = Color(0xFFE9E9EF)
val SurfaceContainerLight = Color(0xFFE2E2E9)
val SurfaceContainerHighLight = Color(0xFFD8D8E0)
val OnSurfaceLight = Color(0xFF1C1C1E)
val OnSurfaceVariantLight = Color(0xFF636366)
val OutlineLight = Color(0xFF8E8E93)
val OutlineVariantLight = Color(0xFFD1D1D6)

// iPhone OLED Dark Theme Palette
val EmeraldPrimaryDark = Color(0xFF5EEAD4)
val EmeraldOnPrimaryDark = Color(0xFF003730)
val EmeraldPrimaryContainerDark = Color(0xFF0D4A40)
val EmeraldOnPrimaryContainerDark = Color(0xFFC2F7EC)

val TealSecondaryDark = Color(0xFFA8C9C0)
val TealOnSecondaryDark = Color(0xFF16332D)
val TealSecondaryContainerDark = Color(0xFF28423C)
val TealOnSecondaryContainerDark = Color(0xFFD4EFE8)

val AmberTertiaryDark = Color(0xFFFFB340)
val AmberOnTertiaryDark = Color(0xFF4B2700)
val AmberTertiaryContainerDark = Color(0xFF5E3400)
val AmberOnTertiaryContainerDark = Color(0xFFFFE0B5)

val ErrorCrimsonDark = Color(0xFFFF6961)
val ErrorContainerDark = Color(0xFF5C1518)
val OnErrorContainerDark = Color(0xFFFFDAD6)

val SurfaceDark = Color(0xFF000000)
val SurfaceContainerLowestDark = Color(0xFF1C1C1E)
val SurfaceContainerLowDark = Color(0xFF242426)
val SurfaceContainerDark = Color(0xFF2C2C2E)
val SurfaceContainerHighDark = Color(0xFF3A3A3C)
val OnSurfaceDark = Color(0xFFF2F2F7)
val OnSurfaceVariantDark = Color(0xFFAEAEB2)
val OutlineDark = Color(0xFF8E8E93)
val OutlineVariantDark = Color(0xFF38383A)

@Immutable
data class StatusColorSet(
    val safe: Color,
    val safeBg: Color,
    val warning: Color,
    val warningBg: Color,
    val danger: Color,
    val dangerBg: Color,
    val info: Color,
    val infoBg: Color
)

val LightStatusColors = StatusColorSet(
    safe = Color(0xFF138A5B),
    safeBg = Color(0xFFDCFCEB),
    warning = Color(0xFFD97706),
    warningBg = Color(0xFFFEF3C7),
    danger = Color(0xFFE11D48),
    dangerBg = Color(0xFFFFE4E6),
    info = Color(0xFF007AFF),
    infoBg = Color(0xFFE3F2FF)
)

val DarkStatusColors = StatusColorSet(
    safe = Color(0xFF34D399),
    safeBg = Color(0xFF0F2E22),
    warning = Color(0xFFFBBF24),
    warningBg = Color(0xFF362509),
    danger = Color(0xFFFF6961),
    dangerBg = Color(0xFF3A1417),
    info = Color(0xFF60A5FA),
    infoBg = Color(0xFF122B47)
)

val LocalApotekStatusColors = staticCompositionLocalOf { LightStatusColors }

// Semantic Pharmacy Status Colors (adapts automatically between Light & Dark themes)
object ApotekStatusColors {
    val Safe: Color @Composable get() = LocalApotekStatusColors.current.safe
    val SafeBg: Color @Composable get() = LocalApotekStatusColors.current.safeBg
    val Warning: Color @Composable get() = LocalApotekStatusColors.current.warning
    val WarningBg: Color @Composable get() = LocalApotekStatusColors.current.warningBg
    val Danger: Color @Composable get() = LocalApotekStatusColors.current.danger
    val DangerBg: Color @Composable get() = LocalApotekStatusColors.current.dangerBg
    val Info: Color @Composable get() = LocalApotekStatusColors.current.info
    val InfoBg: Color @Composable get() = LocalApotekStatusColors.current.infoBg
}
