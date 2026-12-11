package com.zpw.jianji.ui

import android.content.Context
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.zpw.jianji.R

data class JianjiPalette(
    val paper: Color,
    val ink: Color,
    val pine: Color,
    val muted: Color,
    val line: Color,
    val mist: Color
)

enum class JianjiThemeChoice(val label: String, val preset: JianjiPalette?) {
    BLACK("黑色", JianjiPalette(Color(0xFFFEFEFE), Color(0xFF171717), Color(0xFF171717), Color(0xFF666666), Color(0xFFDADADA), Color(0xFFEFEFEF))),
    NEUTRAL("灰白", JianjiPalette(Color(0xFFFCFCFC), Color(0xFF2B2B2B), Color(0xFF6E6E6E), Color(0xFF737373), Color(0xFFE7E7E7), Color(0xFFF2F2F2))),
    PINE("松绿", JianjiPalette(Color(0xFFFCFBF8), Color(0xFF252923), Color(0xFF688B72), Color(0xFF7B8178), Color(0xFFEDEBE5), Color(0xFFF3F7F2))),
    WARM("暖纸", JianjiPalette(Color(0xFFFEFAF3), Color(0xFF3A322A), Color(0xFFA9794D), Color(0xFF83786A), Color(0xFFF0E7D9), Color(0xFFF8F0E4))),
    FAVORITES("收藏", null),
    CUSTOM("调色盘", null)
}

object JianjiThemeState {
    private const val PREFS = "record-ui"
    private const val KEY = "theme"
    private const val CUSTOM_KEY = "custom_theme_color"
    private const val FAVORITES_KEY = "theme_favorites"

    var choice by mutableStateOf(JianjiThemeChoice.NEUTRAL)
        private set
    var customAccent by mutableStateOf(Color(0xFF557A60))
        private set
    val favorites = mutableStateListOf<Color>()

    val palette: JianjiPalette
        get() = paletteFor(choice)

    fun paletteFor(choice: JianjiThemeChoice): JianjiPalette = choice.preset ?: customPalette(customAccent)

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        choice = JianjiThemeChoice.entries.firstOrNull { it.name == prefs.getString(KEY, null) } ?: JianjiThemeChoice.NEUTRAL
        prefs.getInt(CUSTOM_KEY, 0).takeIf { it != 0 }?.let { customAccent = Color(it) }
        favorites.clear()
        prefs.getString(FAVORITES_KEY, null)
            ?.split(',')
            ?.mapNotNull { it.toIntOrNull() }
            ?.take(12)
            ?.forEach { favorites.add(Color(it)) }
    }

    fun select(context: Context, choice: JianjiThemeChoice) {
        this.choice = choice
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, choice.name).apply()
    }

    fun addFavorite(context: Context, color: Color) {
        val argb = color.toArgb()
        if (favorites.any { it.toArgb() == argb }) return
        favorites.add(0, color)
        while (favorites.size > 12) favorites.removeAt(favorites.lastIndex)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(FAVORITES_KEY, favorites.joinToString(",") { it.toArgb().toString() })
            .apply()
    }

    fun selectFavorite(context: Context, color: Color) {
        customAccent = color
        choice = JianjiThemeChoice.FAVORITES
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, JianjiThemeChoice.FAVORITES.name)
            .putInt(CUSTOM_KEY, color.toArgb())
            .apply()
    }

    fun selectCustom(context: Context, color: Color) {
        customAccent = color
        choice = JianjiThemeChoice.CUSTOM
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, JianjiThemeChoice.CUSTOM.name)
            .putInt(CUSTOM_KEY, color.toArgb())
            .apply()
    }
}

private fun blend(a: Color, b: Color, bWeight: Float): Color = Color(
    red = a.red * (1 - bWeight) + b.red * bWeight,
    green = a.green * (1 - bWeight) + b.green * bWeight,
    blue = a.blue * (1 - bWeight) + b.blue * bWeight,
    alpha = 1f
)

private fun customPalette(accent: Color): JianjiPalette {
    val readableAccent = if (accent.luminance() > 0.72f) blend(accent, Color(0xFF222222), 0.4f) else accent
    return JianjiPalette(
        paper = blend(accent, Color.White, 0.93f),
        ink = Color(0xFF282828),
        pine = readableAccent,
        muted = blend(accent, Color(0xFF666666), 0.5f),
        line = blend(accent, Color.White, 0.72f),
        mist = blend(accent, Color.White, 0.86f)
    )
}

val Paper: Color get() = JianjiThemeState.palette.paper
val Ink: Color get() = JianjiThemeState.palette.ink
val Pine: Color get() = JianjiThemeState.palette.pine
val Muted: Color get() = JianjiThemeState.palette.muted
val Line: Color get() = JianjiThemeState.palette.line
val Mist: Color get() = JianjiThemeState.palette.mist
val ReadingSerif = FontFamily(Font(R.font.reading_serif))

@Composable
fun JianjiTheme(content: @Composable () -> Unit) {
    val palette = JianjiThemeState.palette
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
