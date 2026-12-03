package com.helldante.app

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.helldante.app.ui.AppViewModel
import com.helldante.app.ui.HellDanteTheme
import com.helldante.app.ui.LocalHaptics
import com.helldante.app.ui.Root

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val start = SystemClock.uptimeMillis()
        // Hold the splash until the library is ready (capped so it can never hang), then fade it out.
        splash.setKeepOnScreenCondition { !vm.ready && SystemClock.uptimeMillis() - start < 1500 }
        splash.setOnExitAnimationListener { provider ->
            provider.view.animate().alpha(0f).setDuration(220).withEndAction { provider.remove() }.start()
        }
        setContent {
            HellDanteTheme(vm.settings) {
                CompositionLocalProvider(LocalHaptics provides vm.haptics) { Root(vm) }
            }
        }
    }

    override fun onStop() {
        vm.player.snapshot()
        vm.user.touch()
        super.onStop()
    }
}
