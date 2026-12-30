package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Clinical Emerald & Clean Porcelain Palette (Light)
val EmeraldPrimary = Color(0xFF0A7A68)
val EmeraldOnPrimary = Color(0xFFFFFFFF)
val EmeraldPrimaryContainer = Color(0xFFD2F4EB)
val EmeraldOnPrimaryContainer = Color(0xFF002B23)

val TealSecondary = Color(0xFF3E5F58)
val TealOnSecondary = Color(0xFFFFFFFF)
val TealSecondaryContainer = Color(0xFFE0EFEC)
val TealOnSecondaryContainer = Color(0xFF0B2A24)

val AmberTertiary = Color(0xFFC96800)
val AmberOnTertiary = Color(0xFFFFFFFF)
val AmberTertiaryContainer = Color(0xFFFFE6CC)
val AmberOnTertiaryContainer = Color(0xFF3A1C00)

val ErrorCrimson = Color(0xFFE53935)
val ErrorContainerLight = Color(0xFFFFE5E5)
val OnErrorContainerLight = Color(0xFF5A0004)

val SurfaceLight = Color(0xFFF2F6F5)
val SurfaceContainerLowestLight = Color(0xFFFFFFFF)
val SurfaceContainerLowLight = Color(0xFFE8EEEC)
val SurfaceContainerLight = Color(0xFFDDE6E3)
val SurfaceContainerHighLight = Color(0xFFD0DCD8)
val OnSurfaceLight = Color(0xFF101917)
val OnSurfaceVariantLight = Color(0xFF54635F)
val OutlineLight = Color(0xFF7D8E89)
val OutlineVariantLight = Color(0xFFC9D5D1)

// Obsidian Emerald-Slate OLED Dark Palette
val EmeraldPrimaryDark = Color(0xFF4FE3C8)
val EmeraldOnPrimaryDark = Color(0xFF00342B)
val EmeraldPrimaryContainerDark = Color(0xFF0C483D)
val EmeraldOnPrimaryContainerDark = Color(0xFFC0F8EC)

val TealSecondaryDark = Color(0xFF9EC9BE)
val TealOnSecondaryDark = Color(0xFF123029)
val TealSecondaryContainerDark = Color(0xFF1E3731)
val TealOnSecondaryContainerDark = Color(0xFFD2F0E8)

val AmberTertiaryDark = Color(0xFFFFB74D)
val AmberOnTertiaryDark = Color(0xFF472500)
val AmberTertiaryContainerDark = Color(0xFF4B2D06)
val AmberOnTertiaryContainerDark = Color(0xFFFFE2B8)

val ErrorCrimsonDark = Color(0xFFFF6E67)
val ErrorContainerDark = Color(0xFF4D1518)
val OnErrorContainerDark = Color(0xFFFFDAD6)

val SurfaceDark = Color(0xFF050807)
val SurfaceContainerLowestDark = Color(0xFF0F1513)
val SurfaceContainerLowDark = Color(0xFF161E1B)
val SurfaceContainerDark = Color(0xFF1D2724)
val SurfaceContainerHighDark = Color(0xFF26332F)
val OnSurfaceDark = Color(0xFFEEF4F2)
val OnSurfaceVariantDark = Color(0xFF9EB0AA)
val OutlineDark = Color(0xFF6F827C)
val OutlineVariantDark = Color(0xFF283531)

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
    safe = Color(0xFF0E8258),
    safeBg = Color(0xFFD8FAEC),
    warning = Color(0xFFC86D00),
    warningBg = Color(0xFFFEF0CF),
    danger = Color(0xFFD91E46),
    dangerBg = Color(0xFFFFE2E6),
    info = Color(0xFF006EE6),
    infoBg = Color(0xFFE0F0FF)
)

val DarkStatusColors = StatusColorSet(
    safe = Color(0xFF34D399),
    safeBg = Color(0xFF0E2D22),
    warning = Color(0xFFFBBF24),
    warningBg = Color(0xFF332208),
    danger = Color(0xFFFF6E67),
    dangerBg = Color(0xFF381417),
    info = Color(0xFF60A5FA),
    infoBg = Color(0xFF102842)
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
