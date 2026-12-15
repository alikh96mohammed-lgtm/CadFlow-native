package com.cadflow.nativecad.presentation.theme

import android.os.Build
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val ProDarkScheme = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF134E4A),
    onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = Color(0xFF38BDF8),
    surface = Color(0xFF0B0E14),
    surfaceContainer = Color(0xFF141923),
    surfaceContainerHigh = Color(0xFF1C2331),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8)
)

private val SunlightHighContrastScheme = lightColorScheme(
    primary = Color(0xFF0F766E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF042F2E),
    secondary = Color(0xFF0284C7),
    surface = Color(0xFFFDFEFE),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE2E8F0),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF334155)
)

@Composable
fun CadFlowTheme(
    sunlightMode: Boolean,
    content: @Composable () -> Unit
) {
    val ctx = LocalContext.current
    val scheme = when {
        sunlightMode -> SunlightHighContrastScheme
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicDarkColorScheme(ctx).copy(
            surface = Color(0xFF0B0E14),
            primary = Color(0xFF2DD4BF)
        )
        else -> ProDarkScheme
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
