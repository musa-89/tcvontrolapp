package com.bluedesign.tvremote.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bluedesign.tvremote.atv.TvKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A remote button: vibrates on touch, and with [repeat] keeps sending while held
 * (for volume, channels and arrows), like a real remote.
 */
@Composable
fun RemoteKey(
    label: String,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    repeat: Boolean = false,
    shape: Shape = CircleShape,
    color: Color = RemoteColors.Key,
    onHoldStart: (() -> Unit)? = null,
    onHoldEnd: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val press by rememberUpdatedState(onPress)
    val holdStart by rememberUpdatedState(onHoldStart)
    val holdEnd by rememberUpdatedState(onHoldEnd)
    val holdable = onHoldStart != null
    var pressed by remember { mutableStateOf(false) }
    val background = if (pressed) lerp(color, Color.White, 0.18f) else color

    Box(
        modifier = modifier
            .clip(shape)
            .background(background)
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick(label = label) { press(); true }
            }
            .pointerInput(repeat, holdable) {
                detectTapGestures(onPress = {
                    pressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    when {
                        holdable -> {
                            // Tap fires on release; holding past 600 ms becomes a long press.
                            var held = false
                            val job = scope.launch {
                                delay(600)
                                held = true
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                holdStart?.invoke()
                            }
                            val released = tryAwaitRelease()
                            job.cancel()
                            if (held) holdEnd?.invoke() else if (released) press()
                        }
                        repeat -> {
                            press()
                            val job = scope.launch {
                                delay(400)
                                while (true) {
                                    press()
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    delay(110)
                                }
                            }
                            tryAwaitRelease()
                            job.cancel()
                        }
                        else -> {
                            press()
                            tryAwaitRelease()
                        }
                    }
                    pressed = false
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides RemoteColors.OnKey) { content() }
    }
}

@Composable
fun IconKey(
    label: String,
    icon: ImageVector,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    color: Color = RemoteColors.Key,
    repeat: Boolean = false,
    onHoldStart: (() -> Unit)? = null,
    onHoldEnd: (() -> Unit)? = null,
) {
    RemoteKey(
        label, onPress, modifier.size(size), repeat = repeat, color = color,
        onHoldStart = onHoldStart, onHoldEnd = onHoldEnd,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(size * 0.45f))
    }
}

@Composable
fun TextKey(
    label: String,
    text: String,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = RemoteColors.Key,
) {
    RemoteKey(label, onPress, modifier, shape = RoundedCornerShape(16.dp), color = color) {
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

/** Circular arrow pad with OK in the middle. */
@Composable
fun DPad(onKey: (Int) -> Unit, modifier: Modifier = Modifier, size: Dp = 240.dp) {
    val long = size * 0.42f
    val short = size * 0.29f
    val r = size * 0.17f
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(RemoteColors.Surface)
            .border(1.dp, Color(0x22FFFFFF), CircleShape)
    ) {
        val arrow = Modifier.size(size * 0.15f)
        RemoteKey("Up", { onKey(TvKey.DPAD_UP) }, Modifier.align(Alignment.TopCenter).size(long, short),
            repeat = true, shape = RoundedCornerShape(bottomStart = r, bottomEnd = r), color = Color.Transparent) {
            Icon(Icons.Filled.KeyboardArrowUp, null, arrow)
        }
        RemoteKey("Down", { onKey(TvKey.DPAD_DOWN) }, Modifier.align(Alignment.BottomCenter).size(long, short),
            repeat = true, shape = RoundedCornerShape(topStart = r, topEnd = r), color = Color.Transparent) {
            Icon(Icons.Filled.KeyboardArrowDown, null, arrow)
        }
        RemoteKey("Left", { onKey(TvKey.DPAD_LEFT) }, Modifier.align(Alignment.CenterStart).size(short, long),
            repeat = true, shape = RoundedCornerShape(topEnd = r, bottomEnd = r), color = Color.Transparent) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, arrow)
        }
        RemoteKey("Right", { onKey(TvKey.DPAD_RIGHT) }, Modifier.align(Alignment.CenterEnd).size(short, long),
            repeat = true, shape = RoundedCornerShape(topStart = r, bottomStart = r), color = Color.Transparent) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, arrow)
        }
        RemoteKey("OK", { onKey(TvKey.DPAD_CENTER) }, Modifier.align(Alignment.Center).size(size * 0.4f), color = RemoteColors.Key) {
            Text("OK", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
    }
}

/** Tall up/down button pair, like the volume and channel keys on a remote. */
@Composable
fun Rocker(
    title: String,
    upLabel: String,
    downLabel: String,
    upIcon: ImageVector,
    downIcon: ImageVector,
    onUp: () -> Unit,
    onDown: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 76.dp,
    keyHeight: Dp = 68.dp,
) {
    Column(
        modifier
            .width(width)
            .clip(RoundedCornerShape(width / 2))
            .background(RemoteColors.Key),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RemoteKey(upLabel, onUp, Modifier.fillMaxWidth().height(keyHeight), repeat = true, shape = RectangleShape) {
            Icon(upIcon, null, Modifier.size(28.dp))
        }
        Text(title, style = MaterialTheme.typography.labelMedium, color = RemoteColors.Muted, modifier = Modifier.height(20.dp))
        RemoteKey(downLabel, onDown, Modifier.fillMaxWidth().height(keyHeight), repeat = true, shape = RectangleShape) {
            Icon(downIcon, null, Modifier.size(28.dp))
        }
    }
}

@Composable
fun NumberPad(onDigit: (Int) -> Unit, bottomLeft: @Composable () -> Unit, bottomRight: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (row in 0 until 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (col in 1..3) {
                    val n = row * 3 + col
                    TextKey("Number $n", "$n", { onDigit(n) }, Modifier.size(84.dp, 52.dp))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(84.dp, 52.dp)) { bottomLeft() }
            TextKey("Number 0", "0", { onDigit(0) }, Modifier.size(84.dp, 52.dp))
            Box(Modifier.size(84.dp, 52.dp)) { bottomRight() }
        }
    }
}
