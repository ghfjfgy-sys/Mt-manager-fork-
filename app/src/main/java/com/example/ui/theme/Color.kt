package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Dark Cyber-Slate Palette (Default MT-inspired precision theme)
val SlateBgDark = Color(0xFF0B0F14)
val SlateSurfaceDark = Color(0xFF131922)
val SlateSurfaceVariantDark = Color(0xFF1B2430)
val SlateSurfaceHighDark = Color(0xFF232E3D)
val SlateBorderDark = Color(0xFF2B3748)
val SlateTextPrimaryDark = Color(0xFFE6EDF3)
val SlateTextSecondaryDark = Color(0xFF8B9AB0)

val CyanAccentDark = Color(0xFF38BDF8)
val CyanContainerDark = Color(0xFF0C354D)
val AmberFolderDark = Color(0xFFF59E0B)
val AmberContainerDark = Color(0xFF3D2A09)
val EmeraldApkDark = Color(0xFF34D399)
val EmeraldContainerDark = Color(0xFF0C3626)
val RoseDangerDark = Color(0xFFF43F5E)
val RoseContainerDark = Color(0xFF43131E)
val VioletCodeDark = Color(0xFFA78BFA)
val VioletContainerDark = Color(0xFF291C4A)

// Light Crisp Paper Palette
val PaperBgLight = Color(0xFFF4F6F9)
val PaperSurfaceLight = Color(0xFFFFFFFF)
val PaperSurfaceVariantLight = Color(0xFFEAEEF4)
val PaperSurfaceHighLight = Color(0xFFDFE5EE)
val PaperBorderLight = Color(0xFFCBD5E1)
val PaperTextPrimaryLight = Color(0xFF0F172A)
val PaperTextSecondaryLight = Color(0xFF475569)

val CobaltAccentLight = Color(0xFF0284C7)
val CobaltContainerLight = Color(0xFFE0F2FE)
val AmberFolderLight = Color(0xFFD97706)
val EmeraldApkLight = Color(0xFF059669)
val RoseDangerLight = Color(0xFFE11D48)
val VioletCodeLight = Color(0xFF7C3AED)

// Semantic DualDex Extended Colors
data class DualDexColors(
    val activePaneBorder: Color,
    val activePaneHeader: Color,
    val inactivePaneHeader: Color,
    val folderColor: Color,
    val archiveColor: Color,
    val apkColor: Color,
    val codeColor: Color,
    val imageColor: Color,
    val hexColor: Color,
    val diffAddedBg: Color,
    val diffAddedText: Color,
    val diffRemovedBg: Color,
    val diffRemovedText: Color,
    val borderSubtle: Color,
    val selectionBg: Color,
    val syntaxKeyword: Color,
    val syntaxString: Color,
    val syntaxNumber: Color,
    val syntaxComment: Color,
    val syntaxTag: Color,
    val syntaxAttr: Color,
    val syntaxPunctuation: Color,
    val gutterBg: Color,
    val hexModifiedBg: Color
)
