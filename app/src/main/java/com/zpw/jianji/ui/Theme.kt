package com.zpw.jianji.ui

import android.content.Context
import androidx.compose.material3.*
import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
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
    val mist: Color,
    val card: Color
)

enum class ThemeMode { DAY, NIGHT }

enum class JianjiThemeChoice(val label: String, val preset: JianjiPalette?) {
    BLACK("黑色", JianjiPalette(Color(0xFFFEFEFE), Color(0xFF171717), Color(0xFF171717), Color(0xFF666666), Color(0xFFDADADA), Color(0xFFEFEFEF), Color(0xFFFFFFFF))),
    NEUTRAL("灰白", JianjiPalette(Color(0xFFFCFCFC), Color(0xFF2B2B2B), Color(0xFF6E6E6E), Color(0xFF737373), Color(0xFFE7E7E7), Color(0xFFF2F2F2), Color(0xFFFFFFFF))),
    PINE("松绿", JianjiPalette(Color(0xFFFCFBF8), Color(0xFF252923), Color(0xFF688B72), Color(0xFF7B8178), Color(0xFFEDEBE5), Color(0xFFF3F7F2), Color(0xFFFFFFFF))),
    WARM("暖纸", JianjiPalette(Color(0xFFFEFAF3), Color(0xFF3A322A), Color(0xFFA9794D), Color(0xFF83786A), Color(0xFFF0E7D9), Color(0xFFF8F0E4), Color(0xFFFFFDF9))),
    FAVORITES("收藏", null),
    CUSTOM("调色盘", null)
}

object JianjiThemeState {
    private const val PREFS = "record-ui"
    private const val KEY = "theme"
    private const val CUSTOM_KEY = "custom_theme_color"
    private const val FAVORITES_KEY = "theme_favorites"
    private const val MODE_KEY = "theme_mode"

    var choice by mutableStateOf(JianjiThemeChoice.NEUTRAL)
        private set
    var mode by mutableStateOf(ThemeMode.DAY)
        private set
    var customAccent by mutableStateOf(Color(0xFF557A60))
        private set
    val favorites = mutableStateListOf<Color>()

    val isNight: Boolean get() = mode == ThemeMode.NIGHT

    val palette: JianjiPalette
        get() = if (isNight) nightPalette(dayPalette) else dayPalette

    val dayPalette: JianjiPalette
        get() = dayPaletteFor(choice)

    fun dayPaletteFor(choice: JianjiThemeChoice): JianjiPalette = choice.preset ?: customPalette(customAccent)

    fun groupColor(base: Color): Color =
        if (isNight) blend(base, Color(0xFF202020), 0.82f) else base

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
        mode = runCatching { ThemeMode.valueOf(prefs.getString(MODE_KEY, null).orEmpty()) }.getOrDefault(ThemeMode.DAY)
    }

    fun toggleMode(context: Context) {
        mode = if (mode == ThemeMode.NIGHT) ThemeMode.DAY else ThemeMode.NIGHT
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(MODE_KEY, mode.name).apply()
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

    fun removeFavorite(context: Context, color: Color) {
        val argb = color.toArgb()
        favorites.removeAll { it.toArgb() == argb }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(FAVORITES_KEY, favorites.joinToString(",") { it.toArgb().toString() })
            .apply()
        if (choice == JianjiThemeChoice.FAVORITES && customAccent.toArgb() == argb) {
            choice = JianjiThemeChoice.CUSTOM
            prefs.edit()
                .putString(KEY, JianjiThemeChoice.CUSTOM.name)
                .putInt(CUSTOM_KEY, argb)
                .apply()
        }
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
        mist = blend(accent, Color.White, 0.86f),
        card = blend(accent, Color.White, 0.96f)
    )
}

private fun nightPalette(day: JianjiPalette): JianjiPalette {
    val accent = if (day.pine.luminance() < 0.42f) blend(day.pine, Color.White, 0.55f) else day.pine
    return JianjiPalette(
        paper = blend(accent, Color(0xFF0E0E0E), 0.92f),
        ink = blend(accent, Color.White, 0.9f),
        pine = accent,
        muted = blend(accent, Color(0xFFA5A5A5), 0.72f),
        line = blend(accent, Color(0xFF3B3B3B), 0.8f),
        mist = blend(accent, Color(0xFF242424), 0.88f),
        card = blend(accent, Color(0xFF1B1B1B), 0.9f)
    )
}

val HighlightColor: Color get() = if (JianjiThemeState.isNight) Color(0xFF665A24) else Color(0xFFFFF3B0)
val OnPine: Color get() = if (Pine.luminance() > 0.55f) Color(0xFF111111) else Color.White

val Paper: Color get() = JianjiThemeState.palette.paper
val Ink: Color get() = JianjiThemeState.palette.ink
val Pine: Color get() = JianjiThemeState.palette.pine
val Muted: Color get() = JianjiThemeState.palette.muted
val Line: Color get() = JianjiThemeState.palette.line
val Mist: Color get() = JianjiThemeState.palette.mist
val CardSurface: Color get() = JianjiThemeState.palette.card
val ReadingSerif = FontFamily(Font(R.font.reading_serif))

@Composable
fun JianjiTheme(content: @Composable () -> Unit) {
    val palette = JianjiThemeState.palette
    val night = JianjiThemeState.isNight
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !night
                    isAppearanceLightNavigationBars = !night
                }
            }
        }
    }
    MaterialTheme(
        colorScheme = if (night) darkColorScheme(
            primary = palette.pine, onPrimary = OnPine, background = palette.paper,
            surface = palette.paper, onSurface = palette.ink, onBackground = palette.ink,
            primaryContainer = palette.mist, onPrimaryContainer = palette.ink,
            surfaceVariant = palette.mist, surfaceTint = palette.pine,
            surfaceBright = palette.card, surfaceDim = palette.paper,
            surfaceContainerLowest = palette.card, surfaceContainerLow = palette.paper,
            surfaceContainer = palette.paper, surfaceContainerHigh = palette.mist,
            surfaceContainerHighest = palette.line, outline = palette.muted,
            outlineVariant = palette.line, error = Color(0xFFE6A19A), secondary = palette.pine
        ) else lightColorScheme(
            primary = palette.pine, onPrimary = OnPine,
            background = palette.paper, surface = palette.paper, onSurface = palette.ink, onBackground = palette.ink,
            primaryContainer = palette.mist, onPrimaryContainer = palette.ink, surfaceVariant = palette.mist,
            surfaceTint = palette.pine, surfaceBright = palette.card, surfaceDim = palette.line,
            surfaceContainerLowest = palette.card, surfaceContainerLow = palette.paper,
            surfaceContainer = palette.paper, surfaceContainerHigh = palette.mist, surfaceContainerHighest = palette.line,
            outline = palette.muted, outlineVariant = palette.line, error = Color(0xFFA6534B), secondary = palette.pine
        ),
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
