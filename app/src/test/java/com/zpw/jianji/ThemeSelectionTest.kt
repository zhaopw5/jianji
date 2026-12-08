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
            assertTrue(JianjiThemeChoice.entries.map { it.paper }.distinct().size == JianjiThemeChoice.entries.size)
        } finally {
            JianjiThemeState.select(context, JianjiThemeChoice.PINE)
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
