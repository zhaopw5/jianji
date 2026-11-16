package com.zpw.jianji.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.zpw.jianji.R

val Paper = Color(0xFFF7F6F2)
val Ink = Color(0xFF252923)
val Pine = Color(0xFF557A60)
val Muted = Color(0xFF73786F)
val Line = Color(0xFFE7E5DE)
val Mist = Color(0xFFEDF2EC)
val ReadingSerif = FontFamily(Font(R.font.reading_serif))

@Composable
fun JianjiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Pine, onPrimary = Color.White,
            background = Paper, surface = Paper, onSurface = Ink, onBackground = Ink,
            primaryContainer = Mist, onPrimaryContainer = Ink, surfaceVariant = Mist,
            surfaceTint = Pine, surfaceBright = Paper, surfaceDim = Line,
            surfaceContainerLowest = Color.White, surfaceContainerLow = Paper,
            surfaceContainer = Paper, surfaceContainerHigh = Mist, surfaceContainerHighest = Line,
            outline = Muted, outlineVariant = Line, error = Color(0xFFA6534B), secondary = Pine),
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
