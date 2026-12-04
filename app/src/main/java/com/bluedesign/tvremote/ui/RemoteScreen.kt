package com.bluedesign.tvremote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Input
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluedesign.tvremote.ConnState
import com.bluedesign.tvremote.RemoteViewModel
import com.bluedesign.tvremote.Volume
import com.bluedesign.tvremote.atv.TvKey
import kotlin.math.min

/** App shortcuts opened through links the TV apps handle. Add your own here. */
private val APP_SHORTCUTS = listOf(
    "YouTube" to "https://www.youtube.com",
    "Netflix" to "https://www.netflix.com/title",
    "Prime" to "https://app.primevideo.com",
    "Disney+" to "https://www.disneyplus.com",
)

/** Height (dp) the remote is designed for; smaller screens scale everything down to fit. */
private const val DESIGN_HEIGHT = 700f
private const val DESIGN_WIDTH = 360f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(vm: RemoteViewModel) {
    val tv by vm.current.collectAsStateWithLifecycle()
    val conn by vm.connection.collectAsStateWithLifecycle()
    val power by vm.power.collectAsStateWithLifecycle()
    val volume by vm.volume.collectAsStateWithLifecycle()
    val keyboardRequests by vm.keyboardRequests.collectAsStateWithLifecycle()

    var showKeyboard by rememberSaveable { mutableStateOf(false) }
    var showNumbers by rememberSaveable { mutableStateOf(false) }

    // Open the phone keyboard automatically when the TV focuses a text box.
    val requestsAtStart = remember { keyboardRequests }
    LaunchedEffect(keyboardRequests) {
        if (keyboardRequests > requestsAtStart) {
            showNumbers = false
            showKeyboard = true
        }
    }
    BackHandler(enabled = showKeyboard || showNumbers) {
        showKeyboard = false
        showNumbers = false
    }

    Box(Modifier.fillMaxSize().background(RemoteColors.Background)) {
        Scaffold(
            containerColor = RemoteColors.Background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(tv?.name ?: "TV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            StatusLine(conn, power, volume)
                        }
                    },
                    actions = {
                        IconButton(onClick = vm::showDevices) { Icon(Icons.Filled.Tv, "Choose TV") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = RemoteColors.Background),
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ConnectionBanner(conn, onRetry = vm::connect, onPair = vm::pairCurrentTvAgain)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val s = min(maxWidth.value / DESIGN_WIDTH, maxHeight.value / DESIGN_HEIGHT).coerceIn(0.5f, 1.2f)
                    RemoteBody(
                        vm = vm,
                        s = s,
                        muted = volume?.muted == true,
                        numbersOpen = showNumbers,
                        onNumbers = { showKeyboard = false; showNumbers = !showNumbers },
                        onKeyboard = { showNumbers = false; showKeyboard = true },
                    )
                }
            }
        }

        if (showKeyboard) {
            Scrim { showKeyboard = false }
            KeyboardPanel(
                onText = vm::text,
                onKey = vm::key,
                onClose = { showKeyboard = false },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding(),
            )
        }
        if (showNumbers) {
            Scrim { showNumbers = false }
            NumbersPanel(vm, onClose = { showNumbers = false }, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        }
    }
}

/** All remote buttons, sized by [s] so they fill the screen without scrolling. */
@Composable
private fun RemoteBody(
    vm: RemoteViewModel,
    s: Float,
    muted: Boolean,
    numbersOpen: Boolean,
    onNumbers: () -> Unit,
    onKeyboard: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        // Power (hold for the TV's power-off menu), input, settings, numbers
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconKey(
                "Power. Hold for power menu", Icons.Filled.PowerSettingsNew, vm::powerTap,
                size = (56 * s).dp, color = RemoteColors.Power,
                onHoldStart = vm::powerHoldStart, onHoldEnd = vm::powerHoldEnd,
            )
            Row(horizontalArrangement = Arrangement.spacedBy((12 * s).dp)) {
                IconKey("Input source", Icons.Filled.Input, vm::input, size = (50 * s).dp)
                IconKey("Settings", Icons.Filled.Settings, vm::settings, size = (50 * s).dp)
                IconKey(
                    "Number pad", Icons.Filled.Dialpad, onNumbers, size = (50 * s).dp,
                    color = if (numbersOpen) RemoteColors.Accent else RemoteColors.Key,
                )
            }
        }

        DPad(onKey = vm::key, size = (228 * s).dp)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            LabeledKey("Back") { IconKey("Back", Icons.AutoMirrored.Filled.ArrowBack, { vm.key(TvKey.BACK) }, size = (54 * s).dp) }
            LabeledKey("Home") {
                IconKey(
                    "Home. Hold for dashboard", Icons.Filled.Home, { vm.key(TvKey.HOME) }, size = (54 * s).dp,
                    onHoldStart = { vm.holdStart(TvKey.HOME) }, onHoldEnd = { vm.holdEnd(TvKey.HOME) },
                )
            }
            LabeledKey("Menu") { IconKey("Menu", Icons.Filled.Menu, vm::menu, size = (54 * s).dp) }
        }

        // Volume, keyboard + mute, channel
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Rocker(
                title = "VOL", upLabel = "Volume up", downLabel = "Volume down",
                upIcon = Icons.Filled.Add, downIcon = Icons.Filled.Remove,
                onUp = { vm.key(TvKey.VOLUME_UP) }, onDown = { vm.key(TvKey.VOLUME_DOWN) },
                width = (70 * s).dp, keyHeight = (58 * s).dp,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy((10 * s).dp)) {
                RemoteKey("Keyboard", onKeyboard, Modifier.size((70 * s).dp), color = RemoteColors.Accent) {
                    Icon(Icons.Filled.Keyboard, null, Modifier.size((30 * s).dp))
                }
                IconKey(
                    "Mute", Icons.AutoMirrored.Filled.VolumeOff, { vm.key(TvKey.VOLUME_MUTE) }, size = (46 * s).dp,
                    color = if (muted) RemoteColors.Power else RemoteColors.Key,
                )
            }
            Rocker(
                title = "CH", upLabel = "Channel up", downLabel = "Channel down",
                upIcon = Icons.Filled.KeyboardArrowUp, downIcon = Icons.Filled.KeyboardArrowDown,
                onUp = { vm.key(TvKey.CHANNEL_UP) }, onDown = { vm.key(TvKey.CHANNEL_DOWN) },
                width = (70 * s).dp, keyHeight = (58 * s).dp,
            )
        }

        // Playback
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconKey("Previous", Icons.Filled.SkipPrevious, { vm.key(TvKey.MEDIA_PREVIOUS) }, size = (48 * s).dp)
            IconKey("Rewind", Icons.Filled.FastRewind, { vm.key(TvKey.MEDIA_REWIND) }, size = (48 * s).dp, repeat = true)
            IconKey("Play or pause", Icons.Filled.PlayArrow, { vm.key(TvKey.MEDIA_PLAY_PAUSE) }, size = (56 * s).dp)
            IconKey("Fast forward", Icons.Filled.FastForward, { vm.key(TvKey.MEDIA_FAST_FORWARD) }, size = (48 * s).dp, repeat = true)
            IconKey("Next", Icons.Filled.SkipNext, { vm.key(TvKey.MEDIA_NEXT) }, size = (48 * s).dp)
        }

        // Extras
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            LabeledKey("Search") { IconKey("TV search", Icons.Filled.Search, { vm.key(TvKey.SEARCH) }, size = (44 * s).dp) }
            LabeledKey("Guide") { IconKey("Guide", Icons.AutoMirrored.Filled.List, { vm.key(TvKey.GUIDE) }, size = (44 * s).dp) }
            LabeledKey("Info") { IconKey("Info", Icons.Filled.Info, { vm.key(TvKey.INFO) }, size = (44 * s).dp) }
            LabeledKey("Subtitles") { IconKey("Subtitles", Icons.Filled.ClosedCaption, { vm.key(TvKey.CAPTIONS) }, size = (44 * s).dp) }
        }

        // App shortcuts
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            APP_SHORTCUTS.forEach { (name, link) ->
                RemoteKey(
                    "Open $name", { vm.launchApp(link) },
                    Modifier.weight(1f).height((40 * s).dp),
                    shape = RoundedCornerShape(14.dp), color = RemoteColors.Surface,
                ) {
                    Text(name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.Scrim(onDismiss: () -> Unit) {
    Box(
        Modifier
            .matchParentSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
    )
}

@Composable
private fun NumbersPanel(vm: RemoteViewModel, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = RemoteColors.Surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Numbers", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close number pad") }
            }
            NumberPad(
                onDigit = vm::digit,
                bottomLeft = { TextKey("Guide", "Guide", { vm.key(TvKey.GUIDE) }, Modifier.fillMaxSize()) },
                bottomRight = {
                    RemoteKey("Enter", { vm.key(TvKey.ENTER) }, Modifier.fillMaxSize(), shape = RoundedCornerShape(16.dp)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardReturn, null)
                    }
                },
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun LabeledKey(label: String, key: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        key()
        Text(label, fontSize = 11.sp, color = RemoteColors.Muted, maxLines = 1)
    }
}

@Composable
private fun StatusLine(conn: ConnState, power: Boolean?, volume: Volume?) {
    val (color, text) = when (conn) {
        ConnState.Connected -> RemoteColors.Ok to buildString {
            append("Connected")
            if (power == false) append(" · TV is off")
            if (volume != null && volume.max > 0) append(" · Vol ${volume.level}")
        }
        ConnState.Connecting -> RemoteColors.Accent to "Connecting…"
        is ConnState.Failed -> RemoteColors.Power to "Not connected"
        ConnState.Idle -> RemoteColors.Muted to "Not connected"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = RemoteColors.Muted)
    }
}

@Composable
private fun ConnectionBanner(conn: ConnState, onRetry: () -> Unit, onPair: () -> Unit) {
    when (conn) {
        ConnState.Connecting -> LinearProgressIndicator(Modifier.fillMaxWidth())
        is ConnState.Failed -> Surface(color = RemoteColors.Surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(conn.message, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (conn.needsPairing) {
                        Button(onClick = onPair) { Text("Pair again") }
                        OutlinedButton(onClick = onRetry) { Text("Retry") }
                    } else {
                        Button(onClick = onRetry) { Text("Reconnect") }
                    }
                }
            }
        }
        else -> Unit
    }
}
