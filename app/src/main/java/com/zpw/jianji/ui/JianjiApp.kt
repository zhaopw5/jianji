package com.zpw.jianji.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.zpw.jianji.core.images.LocalImages
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zpw.jianji.prototype.*
import com.zpw.jianji.feature.home.HomeScreen
import com.zpw.jianji.feature.editor.*
import com.zpw.jianji.feature.ai.*
import com.zpw.jianji.feature.settings.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass

@Composable
fun JianjiApp(state: RecordState = viewModel(factory = RecordState.factory(LocalContext.current))) {
    val backup: BackupViewModel = viewModel(factory = BackupViewModel.factory(LocalContext.current.applicationContext as android.app.Application, state.repository))
    LaunchedEffect(state.section, state.month, state.ready) { state.rememberNavigation() }
    LaunchedEffect(state.unlocked) {
        while (state.unlocked) { kotlinx.coroutines.delay(1000); if (System.currentTimeMillis() - state.lastInteraction > 5 * 60 * 1000) state.lockSensitive() }
    }
    val ai: AiViewModel = viewModel()
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.refreshToday()
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) state.onBackground()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    BackHandler(enabled = state.page != Page.HOME) { state.back() }
    Surface(Modifier.fillMaxSize(), color = Paper) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().pointerInput(state.unlocked) {
            if(state.unlocked) awaitPointerEventScope { while(true) { awaitPointerEvent(PointerEventPass.Initial); state.lastInteraction = System.currentTimeMillis() } }
        }) {
            when (state.page) {
                Page.HOME -> HomeScreen(state)
                Page.READ -> ReadScreen(state, backup)
                Page.EDIT -> EditorScreen(state)
                Page.AI -> AiScreen(ai, state::back, { ai.editConfig(); state.page = Page.AI_CONFIG }, { state.page = Page.AI_HISTORY })
                Page.AI_CONFIG -> AiConfigScreen(ai, state::back)
                Page.AI_HISTORY -> AiHistoryScreen(ai, state::back)
                Page.SETTINGS -> SettingsScreen(state::back, { state.page = Page.DATA }, { state.page = Page.PRIVACY })
                Page.DATA -> BackupScreen(state, backup, state::back)
                Page.PRIVACY -> PrivacyScreen(state, state::back)
            }
        }
    }
}
