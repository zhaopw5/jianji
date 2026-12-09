package com.zpw.jianji

import android.app.Application
import android.content.Context
import com.zpw.jianji.core.settings.AppLanguageManager

class JianjiApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguageManager.wrap(base))
    }
}
