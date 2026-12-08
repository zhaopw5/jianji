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
    PINE("松绿", Color(0xFFF7F6F2), Color(0xFF252923), Color(0xFF557A60), Color(0xFF73786F), Color(0xFFE7E5DE), Color(0xFFEDF2EC)),
    WARM("暖纸", Color(0xFFFBF6EC), Color(0xFF3A322A), Color(0xFF9A6B3F), Color(0xFF7B6F60), Color(0xFFE8DDCB), Color(0xFFF3E8D8)),
    MIST_BLUE("雾蓝", Color(0xFFF4F7FA), Color(0xFF263340), Color(0xFF4F7090), Color(0xFF6B7B8A), Color(0xFFDDE5EC), Color(0xFFE6EFF5)),
    LILAC("藕紫", Color(0xFFF8F5FA), Color(0xFF352B3D), Color(0xFF7A5C8E), Color(0xFF756B7D), Color(0xFFE6DDEB), Color(0xFFF0E8F4)),
    SAKURA("樱粉", Color(0xFFFDF6F5), Color(0xFF3D2B2B), Color(0xFFA45F62), Color(0xFF7D6A6A), Color(0xFFF0DDDB), Color(0xFFF9E9E7)),
    SEA_SALT("海盐", Color(0xFFF3F9F8), Color(0xFF233633), Color(0xFF3F8078), Color(0xFF647A76), Color(0xFFD8E7E4), Color(0xFFE3F2EF))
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
