package com.zpw.jianji

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.ui.ColorButtonStyle
import com.zpw.jianji.ui.ColorButtonStyleState
import com.zpw.jianji.ui.JianjiThemeChoice
import com.zpw.jianji.ui.JianjiThemeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThemeSelectionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun selectionPersistsAndCanBeReloaded() {
        try {
            JianjiThemeState.select(context, JianjiThemeChoice.WARM)
            assertEquals(JianjiThemeChoice.WARM, JianjiThemeState.choice)
            JianjiThemeState.load(context)
            assertEquals(JianjiThemeChoice.WARM, JianjiThemeState.choice)
            assertTrue(JianjiThemeChoice.entries.filter { it.preset != null }.map { it.preset!!.paper }.distinct().size == 4)
            assertEquals(6, JianjiThemeChoice.entries.size)
        } finally {
            JianjiThemeState.select(context, JianjiThemeChoice.PINE)
        }
    }

    @Test fun customThemePersistsAndBuildsPalette() {
        try {
            JianjiThemeState.selectCustom(context, androidx.compose.ui.graphics.Color(0xFFB06A8A))
            assertEquals(JianjiThemeChoice.CUSTOM, JianjiThemeState.choice)
            JianjiThemeState.load(context)
            assertEquals(JianjiThemeChoice.CUSTOM, JianjiThemeState.choice)
            assertEquals(androidx.compose.ui.graphics.Color(0xFFB06A8A), JianjiThemeState.customAccent)
            assertTrue(JianjiThemeState.palette.paper != JianjiThemeState.customAccent)
        } finally {
            JianjiThemeState.select(context, JianjiThemeChoice.NEUTRAL)
        }
    }

    @Test fun colorButtonStylePersistsAndCanBeReloaded() {
        try {
            ColorButtonStyleState.select(context, ColorButtonStyle.BAR)
            assertEquals(ColorButtonStyle.BAR, ColorButtonStyleState.style)
            ColorButtonStyleState.load(context)
            assertEquals(ColorButtonStyle.BAR, ColorButtonStyleState.style)
        } finally {
            ColorButtonStyleState.select(context, ColorButtonStyle.WHEEL)
        }
    }
}
