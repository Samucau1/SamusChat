package com.samuschat.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

enum class AppTheme(val key: String, val title: String, val accent: Color, val end: Color,
    val panel: Color, val chat: Color, val raised: Color, val muted: Color, val outline: Color,
    val onAccent: Color = Color(0xFF140B20), val text: Color = Color(0xFFF6EFFA)) {
    PURPLE("purple", "Preto e roxo", Color(0xFFA969CF), Color(0xFFBD85DD), Color(0xFF100C14), Color(0xFF0B090E), Color(0xFF2D1D39), Color(0xFFC9B8D5), Color(0xFF705182)),
    GREEN("black-green", "Preto absoluto e verde", Color(0xFF4CDB8B), Color(0xFF8CF0AE), Color(0xFF050806), Color.Black, Color(0xFF112A1B), Color(0xFFB2CCBA), Color(0xFF3E6950)),
    BLUE("blue", "Azul clássico", Color(0xFF5562FF), Color(0xFF8293FF), Color(0xFF101116), Color.Black, Color(0xFF242631), Color(0xFFC4C8D4), Color(0xFF666B7E), Color.White),
    ORANGE("black-orange", "Preto e laranja", Color(0xFFFF6B45), Color(0xFFFF9A62), Color(0xFF0C0807), Color.Black, Color(0xFF361A12), Color(0xFFD7BEB0), Color(0xFF805440)),
    PINK("pink-eclipse", "Rosa Eclipse", Color(0xFFF779BB), Color(0xFFFFACD4), Color(0xFF130910), Color(0xFF080407), Color(0xFF43192F), Color(0xFFD9B7C9), Color(0xFF99506F)),
    MIDNIGHT("midnight", "Azul Meia-noite", Color(0xFF76A9FF), Color(0xFFA3C6FF), Color(0xFF070E1D), Color(0xFF030710), Color(0xFF1B3358), Color(0xFFB7C9E3), Color(0xFF526F99)),
    BLACK("absolute-black", "Preto Absoluto", Color(0xFFD0D4DF), Color(0xFFEEEEF4), Color.Black, Color.Black, Color(0xFF26262E), Color(0xFFC2C2CC), Color(0xFF6C6C78)),
    ULTRAVIOLET("ultraviolet", "Ultravioleta", Color(0xFFC69AFF), Color(0xFFE0B5FF), Color(0xFF10071E), Color(0xFF080410), Color(0xFF3A195A), Color(0xFFCCBAE2), Color(0xFF855AA8)),
    AURORA("aurora", "Aurora", Color(0xFF66E0CF), Color(0xFFB3F4DB), Color(0xFF0C191B), Color(0xFF071012), Color(0xFF173A3B), Color(0xFFB4D4CF), Color(0xFF547B77), Color(0xFF0B1014), Color(0xFFF4F7FA)),
    OCEAN("ocean", "Oceano", Color(0xFF64CAFF), Color(0xFFA1DDFF), Color(0xFF0B1724), Color(0xFF060E18), Color(0xFF183B55), Color(0xFFB8CCDF), Color(0xFF587C99), Color(0xFF0B1014), Color(0xFFF4F7FA)),
    FOREST("forest", "Floresta", Color(0xFFB3DF83), Color(0xFFD1EFAE), Color(0xFF111B10), Color(0xFF090F08), Color(0xFF293E20), Color(0xFFC3D2B7), Color(0xFF6B815B), Color(0xFF0B1014), Color(0xFFF4F7FA)),
    AMBER("amber", "Âmbar", Color(0xFFFFD078), Color(0xFFFFE3A9), Color(0xFF20170D), Color(0xFF120D07), Color(0xFF4A351A), Color(0xFFDDCDB2), Color(0xFF92784F), Color(0xFF0B1014), Color(0xFFF4F7FA)),
    GRAPHITE("graphite", "Grafite", Color(0xFFC6CED9), Color(0xFFE9EDF3), Color(0xFF171A20), Color(0xFF0D0F13), Color(0xFF343B48), Color(0xFFC1C8D3), Color(0xFF747E90), Color(0xFF0B1014), Color(0xFFF4F7FA));
    companion object { fun fromKey(key: String?) = values().firstOrNull { it.key == key } ?: BLUE }
}

@Composable fun appAccentGradient(): Brush = Brush.linearGradient(listOf(LocalAppTheme.current.accent, LocalAppTheme.current.end))
@Composable fun appBackgroundGradient(): Brush = LocalAppTheme.current.let {
    Brush.verticalGradient(if (it == AppTheme.BLACK) listOf(Color.Black, Color.Black) else listOf(it.panel, it.chat, Color.Black))
}
private const val THEME_KEY = "app_theme"
@Composable fun rememberAppTheme(): AppTheme {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("samuschat_appearance", Context.MODE_PRIVATE) }
    var theme by remember { mutableStateOf(AppTheme.fromKey(preferences.getString(THEME_KEY, null))) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == THEME_KEY) theme = AppTheme.fromKey(prefs.getString(THEME_KEY, null))
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return theme
}
fun saveAppTheme(context: Context, theme: AppTheme) {
    context.getSharedPreferences("samuschat_appearance", Context.MODE_PRIVATE).edit().putString(THEME_KEY, theme.key).apply()
}
