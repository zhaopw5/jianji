package com.zpw.jianji.ui

import android.content.Context
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.zpw.jianji.R

/** Classic light palettes. Keep enough contrast for body text and secondary labels. */
enum class JianjiThemeChoice(
    val label: String,
    val paper: Color,
    val ink: Color,
    val pine: Color,
    val muted: Color,
    val line: Color,
    val mist: Color
) {
    PINE("松绿", Color(0xFFFCFBF8), Color(0xFF252923), Color(0xFF688B72), Color(0xFF7B8178), Color(0xFFEDEBE5), Color(0xFFF3F7F2)),
    WARM("暖纸", Color(0xFFFEFAF3), Color(0xFF3A322A), Color(0xFFA9794D), Color(0xFF83786A), Color(0xFFF0E7D9), Color(0xFFF8F0E4)),
    MIST_BLUE("雾蓝", Color(0xFFFAFCFE), Color(0xFF263340), Color(0xFF5F7F9F), Color(0xFF748392), Color(0xFFE8EEF3), Color(0xFFF0F6FA)),
    LILAC("藕紫", Color(0xFFFCFAFD), Color(0xFF352B3D), Color(0xFF8A6C9D), Color(0xFF7E7486), Color(0xFFEEE8F2), Color(0xFFF6F1F9)),
    SAKURA("樱粉", Color(0xFFFEFBFA), Color(0xFF3D2B2B), Color(0xFFB27477), Color(0xFF877474), Color(0xFFF5E9E8), Color(0xFFFCF3F2)),
    SEA_SALT("海盐", Color(0xFFF9FCFB), Color(0xFF233633), Color(0xFF54958D), Color(0xFF6C817D), Color(0xFFE3EFEC), Color(0xFFEDF7F4)),
    NEUTRAL("灰白原色", Color(0xFFFCFCFC), Color(0xFF2B2B2B), Color(0xFF6E6E6E), Color(0xFF737373), Color(0xFFE7E7E7), Color(0xFFF2F2F2))
}

object JianjiThemeState {
    private const val PREFS = "record-ui"
    private const val KEY = "theme"

    var choice by mutableStateOf(JianjiThemeChoice.PINE)
        private set

    fun load(context: Context) {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        choice = JianjiThemeChoice.entries.firstOrNull { it.name == saved } ?: JianjiThemeChoice.PINE
    }

    fun select(context: Context, choice: JianjiThemeChoice) {
        this.choice = choice
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, choice.name).apply()
    }
}

val Paper: Color get() = JianjiThemeState.choice.paper
val Ink: Color get() = JianjiThemeState.choice.ink
val Pine: Color get() = JianjiThemeState.choice.pine
val Muted: Color get() = JianjiThemeState.choice.muted
val Line: Color get() = JianjiThemeState.choice.line
val Mist: Color get() = JianjiThemeState.choice.mist
val ReadingSerif = FontFamily(Font(R.font.reading_serif))

@Composable
fun JianjiTheme(content: @Composable () -> Unit) {
    val palette = JianjiThemeState.choice
    MaterialTheme(
        colorScheme = lightColorScheme(primary = palette.pine, onPrimary = Color.White,
            background = palette.paper, surface = palette.paper, onSurface = palette.ink, onBackground = palette.ink,
            primaryContainer = palette.mist, onPrimaryContainer = palette.ink, surfaceVariant = palette.mist,
            surfaceTint = palette.pine, surfaceBright = palette.paper, surfaceDim = palette.line,
            surfaceContainerLowest = Color.White, surfaceContainerLow = palette.paper,
            surfaceContainer = palette.paper, surfaceContainerHigh = palette.mist, surfaceContainerHighest = palette.line,
            outline = palette.muted, outlineVariant = palette.line, error = Color(0xFFA6534B), secondary = palette.pine),
        typography = Typography(
            headlineLarge = TextStyle(fontFamily = ReadingSerif, fontSize = 32.sp, lineHeight = 42.sp),
            headlineMedium = TextStyle(fontFamily = ReadingSerif, fontSize = 28.sp, lineHeight = 38.sp),
            titleLarge = TextStyle(fontFamily = ReadingSerif, fontSize = 24.sp, lineHeight = 34.sp),
            titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 27.sp),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 28.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 24.sp),
            bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 20.sp),
            labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 22.sp)
        ), content = content
    )
}
