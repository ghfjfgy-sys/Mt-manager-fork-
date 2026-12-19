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

// ---- 1. Default DualDex Theme ----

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

// ---- 2. MT Manager Classic Theme ----

private val MtDarkColorScheme = darkColorScheme(
    primary = Color(0xFF3A8EE6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1E3A58),
    onPrimaryContainer = Color(0xFFD0E6FF),
    secondary = Color(0xFF26A69A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF163834),
    onSecondaryContainer = Color(0xFFB2DFDB),
    tertiary = Color(0xFFF3B73F),
    onTertiary = Color(0xFF261C00),
    error = Color(0xFFEF5350),
    onError = Color.White,
    background = Color(0xFF1E1E20),
    onBackground = Color(0xFFE5E5E7),
    surface = Color(0xFF29292C),
    onSurface = Color(0xFFE5E5E7),
    surfaceVariant = Color(0xFF333337),
    onSurfaceVariant = Color(0xFFA0A0A8),
    outline = Color(0xFF424247),
    outlineVariant = Color(0xFF2C2C30),
    surfaceContainerLowest = Color(0xFF18181A),
    surfaceContainerLow = Color(0xFF222225),
    surfaceContainer = Color(0xFF29292C),
    surfaceContainerHigh = Color(0xFF323236),
    surfaceContainerHighest = Color(0xFF3C3C42)
)

private val MtLightColorScheme = lightColorScheme(
    primary = Color(0xFF35688B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E8F5),
    onPrimaryContainer = Color(0xFF123752),
    secondary = Color(0xFF00897B),
    onSecondary = Color.White,
    tertiary = Color(0xFFF2A922),
    onTertiary = Color.White,
    error = Color(0xFFD32F2F),
    onError = Color.White,
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF212121),
    surface = Color(0xFFF5F6F8),
    onSurface = Color(0xFF212121),
    surfaceVariant = Color(0xFFECEEF1),
    onSurfaceVariant = Color(0xFF616161),
    outline = Color(0xFFC8CDD4),
    outlineVariant = Color(0xFFE4E7EB),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFC),
    surfaceContainer = Color(0xFFF5F6F8),
    surfaceContainerHigh = Color(0xFFEDEFF2),
    surfaceContainerHighest = Color(0xFFE2E5E9)
)

private val MtDarkExtended = DarkExtendedColors.copy(
    activePaneBorder = Color(0xFF3A8EE6),
    activePaneHeader = Color(0xFF243547),
    inactivePaneHeader = Color(0xFF252528),
    folderColor = Color(0xFFF3B73F),
    apkColor = Color(0xFF52B765),
    archiveColor = Color(0xFFE58E3C),
    codeColor = Color(0xFF4FC3F7),
    hexColor = Color(0xFF26A69A),
    borderSubtle = Color(0xFF313135),
    selectionBg = Color(0xFF1D3E5E),
    gutterBg = Color(0xFF19191B)
)

private val MtLightExtended = LightExtendedColors.copy(
    activePaneBorder = Color(0xFF35688B),
    activePaneHeader = Color(0xFFE3EEF6),
    inactivePaneHeader = Color(0xFFF0F2F5),
    folderColor = Color(0xFFF2A922),
    apkColor = Color(0xFF388E3C),
    archiveColor = Color(0xFFEF6C00),
    codeColor = Color(0xFF1976D2),
    hexColor = Color(0xFF00897B),
    borderSubtle = Color(0xFFDDE1E6),
    selectionBg = Color(0xFFCFE4F5),
    gutterBg = Color(0xFFF5F6F8)
)

// ---- 3. iPhone Glass (iOS Frosted) Theme ----

private val IosDarkColorScheme = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color.White,
    primaryContainer = Color(0x380A84FF),
    onPrimaryContainer = Color(0xFFB5DAFF),
    secondary = Color(0xFF64D2FF),
    onSecondary = Color(0xFF001F2E),
    tertiary = Color(0xFF30D158),
    onTertiary = Color(0xFF00260B),
    error = Color(0xFFFF453A),
    onError = Color.White,
    background = Color(0xFF090D18),
    onBackground = Color(0xFFF5F7FC),
    surface = Color(0xB8181F33),
    onSurface = Color(0xFFF5F7FC),
    surfaceVariant = Color(0x8826314F),
    onSurfaceVariant = Color(0xFFB8C4DC),
    outline = Color(0x33FFFFFF),
    outlineVariant = Color(0x1EFFFFFF),
    surfaceContainerLowest = Color(0xFF060911),
    surfaceContainerLow = Color(0xAA141B2D),
    surfaceContainer = Color(0xB81D2640),
    surfaceContainerHigh = Color(0xCC263150),
    surfaceContainerHighest = Color(0xDD303E63)
)

private val IosLightColorScheme = lightColorScheme(
    primary = Color(0xFF007AFF),
    onPrimary = Color.White,
    primaryContainer = Color(0x28007AFF),
    onPrimaryContainer = Color(0xFF00408F),
    secondary = Color(0xFF32ADE6),
    onSecondary = Color.White,
    tertiary = Color(0xFF34C759),
    onTertiary = Color.White,
    error = Color(0xFFFF3B30),
    onError = Color.White,
    background = Color(0xFFECF2FA),
    onBackground = Color(0xFF0E1525),
    surface = Color(0xB8FFFFFF),
    onSurface = Color(0xFF0E1525),
    surfaceVariant = Color(0x99EBF1FA),
    onSurfaceVariant = Color(0xFF4F5D75),
    outline = Color(0x80FFFFFF),
    outlineVariant = Color(0x260E1525),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xCCF7FAFE),
    surfaceContainer = Color(0xB8FFFFFF),
    surfaceContainerHigh = Color(0xD8FFFFFF),
    surfaceContainerHighest = Color(0xEEFFFFFF)
)

private val IosDarkExtended = DarkExtendedColors.copy(
    activePaneBorder = Color(0xFF64D2FF),
    activePaneHeader = Color(0x330A84FF),
    inactivePaneHeader = Color(0x1EFFFFFF),
    folderColor = Color(0xFFFFD60A),
    apkColor = Color(0xFF30D158),
    archiveColor = Color(0xFFFF9F0A),
    codeColor = Color(0xFFBF5AF2),
    hexColor = Color(0xFF64D2FF),
    borderSubtle = Color(0x28FFFFFF),
    selectionBg = Color(0x440A84FF),
    gutterBg = Color(0x66101728)
)

private val IosLightExtended = LightExtendedColors.copy(
    activePaneBorder = Color(0xFF007AFF),
    activePaneHeader = Color(0x24007AFF),
    inactivePaneHeader = Color(0x70FFFFFF),
    folderColor = Color(0xFFFF9F0A),
    apkColor = Color(0xFF34C759),
    archiveColor = Color(0xFFFF9500),
    codeColor = Color(0xFFAF52DE),
    hexColor = Color(0xFF32ADE6),
    borderSubtle = Color(0x220E1525),
    selectionBg = Color(0x33007AFF),
    gutterBg = Color(0x88EBF1FA)
)

val LocalDualDexColors = staticCompositionLocalOf { DarkExtendedColors }
val LocalThemeStyle = staticCompositionLocalOf { ThemeStyle.DUALDEX }
val LocalIsDarkTheme = staticCompositionLocalOf { true }

val DualDexShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

private val MtShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(3.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(8.dp)
)

private val IosGlassShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

// ---- 4. Samsung One UI 9 Theme ----

private val OneUiDarkColorScheme = darkColorScheme(
    primary = Color(0xFF3E91FF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF163259),
    onPrimaryContainer = Color(0xFFCCE3FF),
    secondary = Color(0xFF56CCF2),
    onSecondary = Color(0xFF001D2A),
    tertiary = Color(0xFF34C759),
    onTertiary = Color(0xFF00240A),
    error = Color(0xFFFF5C5C),
    onError = Color.White,
    background = Color(0xFF010101),
    onBackground = Color(0xFFFAFAFA),
    surface = Color(0xFF17171A),
    onSurface = Color(0xFFFAFAFA),
    surfaceVariant = Color(0xFF242429),
    onSurfaceVariant = Color(0xFF9C9CA6),
    outline = Color(0xFF32323A),
    outlineVariant = Color(0xFF222228),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF121215),
    surfaceContainer = Color(0xFF17171A),
    surfaceContainerHigh = Color(0xFF202026),
    surfaceContainerHighest = Color(0xFF2C2C33)
)

private val OneUiLightColorScheme = lightColorScheme(
    primary = Color(0xFF0381FE),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E9FF),
    onPrimaryContainer = Color(0xFF003B78),
    secondary = Color(0xFF00B4D8),
    onSecondary = Color.White,
    tertiary = Color(0xFF24B456),
    onTertiary = Color.White,
    error = Color(0xFFE53935),
    onError = Color.White,
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF121216),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF121216),
    surfaceVariant = Color(0xFFEAEAF0),
    onSurfaceVariant = Color(0xFF63636D),
    outline = Color(0xFFD5D5DC),
    outlineVariant = Color(0xFFE5E5EC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F8FB),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF0F0F5),
    surfaceContainerHighest = Color(0xFFE5E5EB)
)

private val OneUiDarkExtended = DarkExtendedColors.copy(
    activePaneBorder = Color(0xFF3E91FF),
    activePaneHeader = Color(0xFF162742),
    inactivePaneHeader = Color(0xFF1C1C21),
    folderColor = Color(0xFFFFB74D),
    apkColor = Color(0xFF34C759),
    archiveColor = Color(0xFFFF8A50),
    codeColor = Color(0xFF7C9CFF),
    hexColor = Color(0xFF56CCF2),
    borderSubtle = Color(0xFF282830),
    selectionBg = Color(0xFF17365E),
    gutterBg = Color(0xFF111114)
)

private val OneUiLightExtended = LightExtendedColors.copy(
    activePaneBorder = Color(0xFF0381FE),
    activePaneHeader = Color(0xFFE2F0FF),
    inactivePaneHeader = Color(0xFFF4F4F8),
    folderColor = Color(0xFFF59E0B),
    apkColor = Color(0xFF24B456),
    archiveColor = Color(0xFFEA580C),
    codeColor = Color(0xFF4F46E5),
    hexColor = Color(0xFF00A8C8),
    borderSubtle = Color(0xFFE4E4EC),
    selectionBg = Color(0xFFD4E8FF),
    gutterBg = Color(0xFFF3F3F7)
)

private val OneUiShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

enum class ThemeMode { DARK, LIGHT, SYSTEM }

enum class ThemeStyle(val label: String, val subtitle: String) {
    DUALDEX("DualDex", "Modern studio"),
    MT_MANAGER("MT Classic", "Flat high-density"),
    IPHONE_GLASS("iOS Glass", "Frosted pill dock"),
    SAMSUNG_ONEUI9("One UI 9", "AMOLED squircle")
}

@Composable
fun DualDexTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    themeStyle: ThemeStyle = ThemeStyle.DUALDEX,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = when (themeStyle) {
        ThemeStyle.DUALDEX -> if (isDark) DarkColorScheme else LightColorScheme
        ThemeStyle.MT_MANAGER -> if (isDark) MtDarkColorScheme else MtLightColorScheme
        ThemeStyle.IPHONE_GLASS -> if (isDark) IosDarkColorScheme else IosLightColorScheme
        ThemeStyle.SAMSUNG_ONEUI9 -> if (isDark) OneUiDarkColorScheme else OneUiLightColorScheme
    }
    val extended = when (themeStyle) {
        ThemeStyle.DUALDEX -> if (isDark) DarkExtendedColors else LightExtendedColors
        ThemeStyle.MT_MANAGER -> if (isDark) MtDarkExtended else MtLightExtended
        ThemeStyle.IPHONE_GLASS -> if (isDark) IosDarkExtended else IosLightExtended
        ThemeStyle.SAMSUNG_ONEUI9 -> if (isDark) OneUiDarkExtended else OneUiLightExtended
    }
    val shapes = when (themeStyle) {
        ThemeStyle.DUALDEX -> DualDexShapes
        ThemeStyle.MT_MANAGER -> MtShapes
        ThemeStyle.IPHONE_GLASS -> IosGlassShapes
        ThemeStyle.SAMSUNG_ONEUI9 -> OneUiShapes
    }

    CompositionLocalProvider(
        LocalDualDexColors provides extended,
        LocalThemeStyle provides themeStyle,
        LocalIsDarkTheme provides isDark
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = DualDexTypography,
            shapes = shapes,
            content = content
        )
    }
}
