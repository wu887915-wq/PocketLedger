package com.example.pocketledger.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// --- Light Palette (Slate Blue-Grey & Muted Sage) ---
private val LightPrimary = Color(0xFF3B5B63)
private val LightOnPrimary = Color(0xFFFFFFFF)
private val LightPrimaryContainer = Color(0xFFDCE8EB)
private val LightOnPrimaryContainer = Color(0xFF183138)

private val LightSecondary = Color(0xFF566B62)
private val LightOnSecondary = Color(0xFFFFFFFF)
private val LightSecondaryContainer = Color(0xFFDFEAE4)
private val LightOnSecondaryContainer = Color(0xFF1D3028)

private val LightTertiary = Color(0xFF6C7A96)
private val LightOnTertiary = Color(0xFFFFFFFF)
private val LightTertiaryContainer = Color(0xFFE3E8F2)
private val LightOnTertiaryContainer = Color(0xFF212B3D)

private val LightBackground = Color(0xFFF7F8F7)
private val LightOnBackground = Color(0xFF1A1D1E)
private val LightSurface = Color(0xFFFFFFFF)
private val LightOnSurface = Color(0xFF1A1D1E)
private val LightSurfaceVariant = Color(0xFFECEFED)
private val LightOnSurfaceVariant = Color(0xFF5F6769)
private val LightOutline = Color(0xFFB8C0C2)
private val LightOutlineVariant = Color(0xFFE1E6E4)
private val LightError = Color(0xFFB84A44)
private val LightOnError = Color(0xFFFFFFFF)
private val LightErrorContainer = Color(0xFFF6E6E5)
private val LightOnErrorContainer = Color(0xFF5C1E1B)

// --- Dark Palette (Deep Charcoal Slate & Soft Sage) ---
private val DarkPrimary = Color(0xFF9EC3CC)
private val DarkOnPrimary = Color(0xFF102930)
private val DarkPrimaryContainer = Color(0xFF253F47)
private val DarkOnPrimaryContainer = Color(0xFFDCE8EB)

private val DarkSecondary = Color(0xFFA7C1B5)
private val DarkOnSecondary = Color(0xFF172B22)
private val DarkSecondaryContainer = Color(0xFF2B3E35)
private val DarkOnSecondaryContainer = Color(0xFFDFEAE4)

private val DarkTertiary = Color(0xFF99A8C4)
private val DarkOnTertiary = Color(0xFF182233)
private val DarkTertiaryContainer = Color(0xFF2A3548)
private val DarkOnTertiaryContainer = Color(0xFFE3E8F2)

private val DarkBackground = Color(0xFF111415)
private val DarkOnBackground = Color(0xFFE6E9EA)
private val DarkSurface = Color(0xFF191D1F)
private val DarkOnSurface = Color(0xFFE6E9EA)
private val DarkSurfaceVariant = Color(0xFF24292C)
private val DarkOnSurfaceVariant = Color(0xFF96A0A3)
private val DarkOutline = Color(0xFF4A5356)
private val DarkOutlineVariant = Color(0xFF2B3235)
private val DarkError = Color(0xFFDF807A)
private val DarkOnError = Color(0xFF4A1815)
private val DarkErrorContainer = Color(0xFF3A2322)
private val DarkOnErrorContainer = Color(0xFFF6D4D2)

val PocketLedgerLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = Color(0xFFF3F5F4),
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFE4E9E6),
    surfaceContainerHighest = Color(0xFFDCE2DF),
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer
)

val PocketLedgerDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = Color(0xFF1F2426),
    surfaceContainerHigh = DarkSurfaceVariant,
    surfaceContainerHighest = Color(0xFF2C3336),
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer
)

@Immutable
data class LedgerSemanticColors(
    val expense: Color,
    val expenseContainer: Color,
    val income: Color,
    val incomeContainer: Color,
    val estimated: Color,
    val estimatedContainer: Color,
    val chartPalette: List<Color>
)

val LightLedgerSemanticColors = LedgerSemanticColors(
    expense = Color(0xFFB84A44),
    expenseContainer = Color(0xFFF6E6E5),
    income = Color(0xFF3D7A5E),
    incomeContainer = Color(0xFFE3EFE9),
    estimated = Color(0xFF8C6A2E),
    estimatedContainer = Color(0xFFF4EDE0),
    chartPalette = listOf(
        Color(0xFF3B5B63),
        Color(0xFF5B7F71),
        Color(0xFFB86B52),
        Color(0xFF6C7A96),
        Color(0xFF9C7E4C),
        Color(0xFF7A6A8C),
        Color(0xFF4D808A),
        Color(0xFF8A7968)
    )
)

val DarkLedgerSemanticColors = LedgerSemanticColors(
    expense = Color(0xFFDF807A),
    expenseContainer = Color(0xFF3A2322),
    income = Color(0xFF74B596),
    incomeContainer = Color(0xFF1E3329),
    estimated = Color(0xFFD4B06A),
    estimatedContainer = Color(0xFF352D1E),
    chartPalette = listOf(
        Color(0xFF8EB4BE),
        Color(0xFF8AB5A3),
        Color(0xFFD4927B),
        Color(0xFF99A8C4),
        Color(0xFFC7AA73),
        Color(0xFFA999BC),
        Color(0xFF7EB0BA),
        Color(0xFFB5A492)
    )
)
