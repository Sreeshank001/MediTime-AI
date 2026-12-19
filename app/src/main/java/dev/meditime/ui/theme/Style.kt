package dev.meditime.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import dev.meditime.settings.Options

val Teal = Color(0xFF0F766E)
val Mint = Color(0xFF14B8A6)
val Ink = Color(0xFF102A2A)
val DeepTeal = Color(0xFF084C49)
val SeaGlass = Color(0xFF96F3D7)
private val typeScale=Typography(
    headlineMedium=TextStyle(fontWeight=FontWeight.Bold,fontSize=30.sp,lineHeight=36.sp,letterSpacing=(-0.8).sp),
    titleMedium=TextStyle(fontWeight=FontWeight.SemiBold,fontSize=18.sp,lineHeight=24.sp,letterSpacing=(-0.25).sp),
    bodyLarge=TextStyle(fontSize=16.sp,lineHeight=24.sp),
    labelLarge=TextStyle(fontWeight=FontWeight.SemiBold,fontSize=15.sp,lineHeight=20.sp)
)
val LocalOptions = staticCompositionLocalOf { Options() }
@Composable fun Style(p: Options, content: @Composable () -> Unit) {
    val dark = when (p.get("Theme")) { "Dark" -> true; "Light" -> false; else -> isSystemInDarkTheme() }
    val colors = if (dark) darkColorScheme(primary=Color(0xFF77E5D3),onPrimary=Ink,
        background=Color(0xFF0C1919), surface=Color(0xFF13292B), onSurface=Color.White,
        onBackground=Color.White, primaryContainer=Color(0xFF164842), onPrimaryContainer=Color.White,
        secondaryContainer=Color(0xFF22534E), onSecondaryContainer=Color.White,
        surfaceVariant=Color(0xFF1D393A),onSurfaceVariant=Color(0xFFC0D8D5),
        outlineVariant=Color(0xFF335D59),outline=Color(0xFF8AA9A5))
    else lightColorScheme(primary=if(p.large) Color(0xFF005049) else Teal, secondary=Mint,
        background=Color(0xFFF6FAFA),surface=Color.White,onSurface=if(p.large) Color.Black else Ink,
        onBackground=Ink,primaryContainer=Color(0xFFDCF5F0),onPrimaryContainer=Ink,
        secondaryContainer=Color(0xFFC7F1E9),onSecondaryContainer=Ink,error=Color(0xFFBD2020),
        surfaceVariant=Color(0xFFE7F2F0),onSurfaceVariant=Color(0xFF405E5C),
        outlineVariant=Color(0xFFD6E7E4),outline=Color(0xFF65817E))
    val density = LocalDensity.current
    CompositionLocalProvider(LocalOptions provides p, LocalDensity provides Density(density.density,
        density.fontScale * if(p.large) 1.22f else 1f)) {
        MaterialTheme(colorScheme=colors,typography=typeScale,content=content)
    }
}
