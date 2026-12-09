package com.zpw.jianji.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

enum class ColorButtonStyle(val label: String) {
    WHEEL("色相环"),
    BAR("彩虹条"),
    DOTS("四色点"),
    HUE_BAR("色相条")
}

object ColorButtonStyleState {
    private const val PREFS = "record-ui"
    private const val KEY = "color_button_style"

    var style by mutableStateOf(ColorButtonStyle.WHEEL)
        private set

    fun load(context: Context) {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        style = ColorButtonStyle.entries.firstOrNull { it.name == saved } ?: ColorButtonStyle.WHEEL
    }

    fun select(context: Context, choice: ColorButtonStyle) {
        style = choice
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, choice.name).apply()
    }
}

private val ColorWheelColors = listOf(
    Color(0xFFE57373), Color(0xFFFFB74D), Color(0xFF81C784),
    Color(0xFF64B5F6), Color(0xFFBA68C8), Color(0xFFE57373)
)

@Composable
fun ColorButtonIcon(style: ColorButtonStyle, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val side = size.minDimension
        val radius = side / 2f
        when (style) {
            ColorButtonStyle.WHEEL -> {
                // Square hue picker: a full sweep around the center, turning clockwise.
                drawRect(
                    brush = Brush.sweepGradient(
                        colors = ColorWheelColors,
                        center = Offset(size.width / 2f, size.height / 2f)
                    )
                )
                drawRect(Line.copy(alpha = 0.85f), style = Stroke(0.8.dp.toPx()))
            }
            ColorButtonStyle.BAR -> {
                val gap = size.width * 0.04f
                val segment = (size.width - gap * 3) / 4f
                val top = size.height * 0.28f
                val height = size.height * 0.44f
                listOf(
                    Color(0xFFE57373), Color(0xFFFFB74D), Color(0xFF81C784), Color(0xFF64B5F6)
                ).forEachIndexed { index, color ->
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(index * (segment + gap), top),
                        size = Size(segment, height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(height / 2f, height / 2f)
                    )
                }
            }
            ColorButtonStyle.DOTS -> {
                val dot = side * 0.34f
                val gap = side * 0.12f
                val start = (side - dot * 2 - gap) / 2f
                val colors = listOf(Color(0xFFE57373), Color(0xFFFFB74D), Color(0xFF81C784), Color(0xFF64B5F6))
                colors.forEachIndexed { index, color ->
                    drawCircle(
                        color = color,
                        radius = dot / 2f,
                        center = Offset(
                            start + dot / 2f + (index % 2) * (dot + gap),
                            start + dot / 2f + (index / 2) * (dot + gap)
                        )
                    )
                }
            }
            ColorButtonStyle.HUE_BAR -> {
                val top = size.height * 0.34f
                val height = size.height * 0.32f
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
                    ),
                    topLeft = Offset(0f, top),
                    size = Size(size.width, height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(height / 2f, height / 2f)
                )
            }
        }
    }
}
