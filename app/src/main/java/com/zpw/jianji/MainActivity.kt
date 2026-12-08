package com.zpw.jianji

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.zpw.jianji.ui.ColorButtonStyleState
import com.zpw.jianji.ui.JianjiApp
import com.zpw.jianji.ui.JianjiTheme
import com.zpw.jianji.ui.JianjiThemeState

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        JianjiThemeState.load(this)
        ColorButtonStyleState.load(this)
        setContent { JianjiTheme { JianjiApp() } }
    }
}
