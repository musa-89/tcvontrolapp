package com.bluedesign.tvremote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluedesign.tvremote.ui.DevicesScreen
import com.bluedesign.tvremote.ui.PairingScreen
import com.bluedesign.tvremote.ui.RemoteScreen
import com.bluedesign.tvremote.ui.RemoteTheme

class MainActivity : ComponentActivity() {
    private val vm: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RemoteTheme { App(vm) }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onForeground()
    }

    override fun onStop() {
        super.onStop()
        vm.onBackground()
    }
}

@Composable
private fun App(vm: RemoteViewModel) {
    val screen by vm.screen.collectAsStateWithLifecycle()
    val current by vm.current.collectAsStateWithLifecycle()
    when (screen) {
        Screen.Devices -> {
            BackHandler(enabled = current != null) { vm.backToRemote() }
            DevicesScreen(vm)
        }
        Screen.Pairing -> {
            BackHandler { vm.cancelPairing() }
            PairingScreen(vm)
        }
        Screen.Remote -> RemoteScreen(vm)
    }
}
