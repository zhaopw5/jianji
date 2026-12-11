package com.zpw.jianji

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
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
class ThemeFavoritesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun favoriteColorsPersistAndCanBeSelected() {
        val prefs = context.getSharedPreferences("record-ui", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        try {
            JianjiThemeState.load(context)
            val favorite = Color(0xFF2F6F9F)
            JianjiThemeState.addFavorite(context, favorite)
            assertTrue(JianjiThemeState.favorites.contains(favorite))

            JianjiThemeState.selectFavorite(context, favorite)
            assertEquals(JianjiThemeChoice.FAVORITES, JianjiThemeState.choice)
            assertEquals(favorite, JianjiThemeState.customAccent)

            JianjiThemeState.load(context)
            assertTrue(JianjiThemeState.favorites.contains(favorite))
            assertEquals(JianjiThemeChoice.FAVORITES, JianjiThemeState.choice)
            assertEquals(favorite, JianjiThemeState.customAccent)
        } finally {
            prefs.edit().clear().commit()
            JianjiThemeState.load(context)
        }
    }

    @Test fun favoriteCanBeRemovedAndActiveFavoriteFallsBackToCustom() {
        val prefs = context.getSharedPreferences("record-ui", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        try {
            JianjiThemeState.load(context)
            val color = Color(0xFF2E7D5B)
            JianjiThemeState.addFavorite(context, color)
            JianjiThemeState.selectFavorite(context, color)
            JianjiThemeState.removeFavorite(context, color)
            assertTrue(JianjiThemeState.favorites.none { it == color })
            assertEquals(JianjiThemeChoice.CUSTOM, JianjiThemeState.choice)
            JianjiThemeState.load(context)
            assertTrue(JianjiThemeState.favorites.none { it == color })
            assertEquals(JianjiThemeChoice.CUSTOM, JianjiThemeState.choice)
        } finally {
            prefs.edit().clear().commit()
            JianjiThemeState.load(context)
        }
    }

    @Test fun dayNightModePersists() {
        val prefs = context.getSharedPreferences("record-ui", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        try {
            JianjiThemeState.load(context)
            assertEquals(com.zpw.jianji.ui.ThemeMode.DAY, JianjiThemeState.mode)
            JianjiThemeState.toggleMode(context)
            assertEquals(com.zpw.jianji.ui.ThemeMode.NIGHT, JianjiThemeState.mode)
            assertTrue(JianjiThemeState.isNight)
            JianjiThemeState.load(context)
            assertEquals(com.zpw.jianji.ui.ThemeMode.NIGHT, JianjiThemeState.mode)
        } finally {
            prefs.edit().clear().commit()
            JianjiThemeState.load(context)
        }
    }

    @Test fun themeOrderMatchesRequestedSixThemes() {
        assertEquals(
            listOf("BLACK", "NEUTRAL", "PINE", "WARM", "FAVORITES", "CUSTOM"),
            JianjiThemeChoice.entries.map { it.name }
        )
    }
}
