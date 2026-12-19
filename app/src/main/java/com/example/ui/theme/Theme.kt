package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CyanAccentDark,
    onPrimary = Color(0xFF041C2B),
    primaryContainer = CyanContainerDark,
    onPrimaryContainer = Color(0xFFB8E8FF),
    secondary = AmberFolderDark,
    onSecondary = Color(0xFF281A00),
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = Color(0xFFFFE0A3),
    tertiary = EmeraldApkDark,
    onTertiary = Color(0xFF022619),
    tertiaryContainer = EmeraldContainerDark,
    onTertiaryContainer = Color(0xFFA7F3D0),
    error = RoseDangerDark,
    onError = Color.White,
    errorContainer = RoseContainerDark,
    onErrorContainer = Color(0xFFFFCCD5),
    background = SlateBgDark,
    onBackground = SlateTextPrimaryDark,
    surface = SlateSurfaceDark,
    onSurface = SlateTextPrimaryDark,
    surfaceVariant = SlateSurfaceVariantDark,
    onSurfaceVariant = SlateTextSecondaryDark,
    outline = SlateBorderDark,
    outlineVariant = Color(0xFF1F2A38),
    surfaceContainerLowest = Color(0xFF080C10),
    surfaceContainerLow = SlateSurfaceDark,
    surfaceContainer = SlateSurfaceVariantDark,
    surfaceContainerHigh = SlateSurfaceHighDark,
    surfaceContainerHighest = Color(0xFF2B384A)
)

private val LightColorScheme = lightColorScheme(
    primary = CobaltAccentLight,
    onPrimary = Color.White,
    primaryContainer = CobaltContainerLight,
    onPrimaryContainer = Color(0xFF082F49),
    secondary = AmberFolderLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF451A03),
    tertiary = EmeraldApkLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    error = RoseDangerLight,
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF881337),
    background = PaperBgLight,
    onBackground = PaperTextPrimaryLight,
    surface = PaperSurfaceLight,
    onSurface = PaperTextPrimaryLight,
    surfaceVariant = PaperSurfaceVariantLight,
    onSurfaceVariant = PaperTextSecondaryLight,
    outline = PaperBorderLight,
    outlineVariant = Color(0xFFE2E8F0),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = PaperSurfaceVariantLight,
    surfaceContainerHigh = PaperSurfaceHighLight,
    surfaceContainerHighest = Color(0xFFD5DCE6)
)

private val DarkExtendedColors = DualDexColors(
    activePaneBorder = CyanAccentDark,
    activePaneHeader = Color(0xFF102536),
    inactivePaneHeader = SlateSurfaceDark,
    folderColor = AmberFolderDark,
    archiveColor = Color(0xFFFB923C),
    apkColor = EmeraldApkDark,
    codeColor = VioletCodeDark,
    imageColor = Color(0xFFF472B6),
    hexColor = Color(0xFF2DD4BF),
    diffAddedBg = Color(0xFF0D2E22),
    diffAddedText = Color(0xFF6EE7B7),
    diffRemovedBg = Color(0xFF3A131C),
    diffRemovedText = Color(0xFFFDA4AF),
    borderSubtle = Color(0xFF212B38),
    selectionBg = Color(0xFF153852),
    syntaxKeyword = Color(0xFFFF7B72),
    syntaxString = Color(0xFFA5D6FF),
    syntaxNumber = Color(0xFFF2CC60),
    syntaxComment = Color(0xFF6E7681),
    syntaxTag = Color(0xFF7EE787),
    syntaxAttr = Color(0xFF79C0FF),
    syntaxPunctuation = Color(0xFF9EAAB8),
    gutterBg = Color(0xFF0F141B),
    hexModifiedBg = Color(0xFF4F2810)
)

private val LightExtendedColors = DualDexColors(
    activePaneBorder = CobaltAccentLight,
    activePaneHeader = Color(0xFFE0F2FE),
    inactivePaneHeader = Color(0xFFF1F5F9),
    folderColor = AmberFolderLight,
    archiveColor = Color(0xFFEA580C),
    apkColor = EmeraldApkLight,
    codeColor = VioletCodeLight,
    imageColor = Color(0xFFDB2777),
    hexColor = Color(0xFF0D9488),
    diffAddedBg = Color(0xFFDCFCE7),
    diffAddedText = Color(0xFF166534),
    diffRemovedBg = Color(0xFFFFE4E6),
    diffRemovedText = Color(0xFF9F1239),
    borderSubtle = Color(0xFFE2E8F0),
    selectionBg = Color(0xFFBAE6FD),
    syntaxKeyword = Color(0xFFCF222E),
    syntaxString = Color(0xFF0A3069),
    syntaxNumber = Color(0xFF953800),
    syntaxComment = Color(0xFF6E7781),
    syntaxTag = Color(0xFF116329),
    syntaxAttr = Color(0xFF0550AE),
    syntaxPunctuation = Color(0xFF57606A),
    gutterBg = Color(0xFFF1F5F9),
    hexModifiedBg = Color(0xFFFFEDD5)
)

val LocalDualDexColors = staticCompositionLocalOf { DarkExtendedColors }

val DualDexShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

enum class ThemeMode { DARK, LIGHT, SYSTEM }

@Composable
fun DualDexTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = if (isDark) DarkColorScheme else LightColorScheme
    val extended = if (isDark) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalDualDexColors provides extended) {
        MaterialTheme(
            colorScheme = colors,
            typography = DualDexTypography,
            shapes = DualDexShapes,
            content = content
        )
    }
}
