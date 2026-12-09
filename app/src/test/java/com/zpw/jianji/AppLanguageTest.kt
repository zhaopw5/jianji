package com.zpw.jianji

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.settings.AppLanguage
import com.zpw.jianji.core.settings.AppLanguageManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppLanguageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun englishAndChineseContextsLoadDifferentResources() {
        try {
            AppLanguageManager.select(context, AppLanguage.ENGLISH)
            val english = AppLanguageManager.wrap(context)
            assertEquals("en", english.resources.configuration.locales[0].language)
            assertEquals("Jianji", english.getString(R.string.app_name))

            AppLanguageManager.select(context, AppLanguage.CHINESE)
            val chinese = AppLanguageManager.wrap(context)
            assertEquals("zh", chinese.resources.configuration.locales[0].language)
            assertEquals("简记", chinese.getString(R.string.app_name))
        } finally {
            AppLanguageManager.select(context, AppLanguage.CHINESE)
        }
    }
}
