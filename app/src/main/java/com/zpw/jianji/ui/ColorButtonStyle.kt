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
    WHEEL("彩色环"),
    BAR("彩虹条"),
    DOTS("四色点"),
    PALETTE("调色盘")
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
                drawCircle(
                    brush = Brush.sweepGradient(ColorWheelColors),
                    radius = radius
                )
                drawCircle(Paper, radius = radius * 0.22f)
                drawCircle(Line.copy(alpha = 0.85f), radius = radius, style = Stroke(0.8.dp.toPx()))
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
            ColorButtonStyle.PALETTE -> {
                drawCircle(Paper, radius = radius)
                val colors = listOf(
                    Color(0xFFE57373), Color(0xFFFFB74D), Color(0xFF81C784), Color(0xFF64B5F6), Color(0xFFBA68C8)
                )
                val dot = side * 0.18f
                val points = listOf(
                    Offset(radius * 0.9f, radius * 0.55f),
                    Offset(radius * 1.35f, radius * 0.9f),
                    Offset(radius * 1.25f, radius * 1.45f),
                    Offset(radius * 0.65f, radius * 1.35f),
                    Offset(radius * 0.65f, radius * 0.9f)
                )
                colors.forEachIndexed { index, color ->
                    drawCircle(color, radius = dot / 2f, center = points[index])
                }
                drawCircle(Line.copy(alpha = 0.85f), radius = radius, style = Stroke(0.8.dp.toPx()))
            }
        }
    }
}
