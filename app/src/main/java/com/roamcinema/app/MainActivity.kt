package com.roamcinema.app

import android.graphics.Color as AndroidColor
import android.view.WindowManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roamcinema.app.domain.AppPhase
import com.roamcinema.app.domain.ErrorKind
import com.roamcinema.app.ui.ErrorScreen
import com.roamcinema.app.ui.Ink
import com.roamcinema.app.ui.NoticeOverlay
import com.roamcinema.app.ui.PlayerScreen
import com.roamcinema.app.ui.RoamTheme
import com.roamcinema.app.ui.SearchScreen
import com.roamcinema.app.ui.SettingsScreen
import com.roamcinema.app.ui.StartupScreen

class MainActivity : ComponentActivity() {
    private val viewModel: RoamViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            RoamTheme { RoamApp(viewModel) }
        }
    }
}

/** 顶层界面只做状态分派；播放器、随机袋和按需取流由同一个 ViewModel 持有。 */
@Composable
internal fun RoamApp(vm: RoamViewModel) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> vm.onForeground()
                Lifecycle.Event.ON_STOP -> vm.onBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(state.playIntent) {
        view.keepScreenOn = state.playIntent
        onDispose { view.keepScreenOn = false }
    }

    // 亮度只覆写当前 Activity 的窗口，不改系统设置；离开放映、打开设置或搜索时交还系统亮度。
    val windowBrightness = if (state.phase == AppPhase.READY && !state.settingsOpen && !state.searchOpen) state.brightness else null
    LaunchedEffect(windowBrightness) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        val attributes = window.attributes
        attributes.screenBrightness = windowBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = attributes
    }

    // 播放隐藏状态栏和导航栏；设置与搜索需要键盘和返回键，恢复系统栏。
    val hideSystemBars = state.phase == AppPhase.READY && !state.settingsOpen && !state.searchOpen
    DisposableEffect(hideSystemBars) {
        val window = (view.context as? android.app.Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hideSystemBars) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        when {
            state.phase == AppPhase.SETUP || state.settingsOpen -> SettingsScreen(
                state = state,
                onSave = vm::saveSettings,
                onCancel = vm::closeSettings,
                onRefreshCatalog = vm::refreshCatalog,
            )
            state.phase == AppPhase.STARTUP -> StartupScreen(state)
            state.phase == AppPhase.ERROR -> ErrorScreen(
                state = state,
                onRetry = if (state.errorKind == ErrorKind.STARTUP) vm::retryStartup else vm::retryPlayback,
                onSettings = vm::openSettings,
            )
            state.phase == AppPhase.READY && state.searchOpen -> SearchScreen(state = state, vm = vm, modifier = Modifier.fillMaxSize())
            state.phase == AppPhase.READY -> PlayerScreen(state = state, vm = vm, modifier = Modifier.fillMaxSize())
        }
        NoticeOverlay(
            notice = state.notice,
            onDismiss = vm::dismissNotice,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 64.dp),
        )
    }
}