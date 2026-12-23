package com.samuschat.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LocalAppTheme = staticCompositionLocalOf { AppTheme.BLUE }
val RailBackground: Color @Composable get() = Color.Black
val PanelBackground: Color @Composable get() = LocalAppTheme.current.panel
val ChatBackground: Color @Composable get() = LocalAppTheme.current.chat
val Blurple: Color @Composable get() = LocalAppTheme.current.accent
val ControlBackground: Color @Composable get() = LocalAppTheme.current.raised
val LiveGreen = Color(0xFF20C66B)
val DangerRed = Color(0xFFE02F44)

@Composable
fun SamusChatTheme(theme: AppTheme = AppTheme.BLUE, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppTheme provides theme) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = theme.accent, onPrimary = theme.onAccent,
        primaryContainer = theme.raised, onPrimaryContainer = theme.text,
        secondary = theme.muted, onSecondary = Color.Black,
        background = theme.chat, onBackground = theme.text,
        surface = theme.panel, onSurface = theme.text,
        surfaceVariant = theme.raised, onSurfaceVariant = theme.muted,
        outline = theme.outline, error = Color(0xFFFFA6B3),
        errorContainer = Color(0xFF410E1A), onErrorContainer = Color(0xFFFFDFE4)),
        typography = Typography(
            headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp),
            headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
            titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 27.sp),
            titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
            labelSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 16.sp)
        ),
        shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(20.dp)),
        content = content)
    }
}
