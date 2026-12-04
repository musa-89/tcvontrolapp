package com.bluedesign.tvremote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluedesign.tvremote.PairState
import com.bluedesign.tvremote.RemoteViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingScreen(vm: RemoteViewModel) {
    val state by vm.pairing.collectAsStateWithLifecycle()
    val target by vm.pairingTarget.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = RemoteColors.Background,
        topBar = {
            TopAppBar(
                title = { Text("Pair with ${target?.name ?: "TV"}") },
                navigationIcon = {
                    IconButton(onClick = vm::cancelPairing) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cancel") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = RemoteColors.Background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Icon(Icons.Filled.Tv, null, Modifier.size(72.dp).padding(top = 12.dp), tint = RemoteColors.Accent)
            when (val s = state) {
                PairState.Starting -> Busy("Connecting to the TV…")
                PairState.Checking -> Busy("Checking the code…")
                is PairState.WaitingForCode -> CodeEntry(error = s.error, onSubmit = vm::submitCode)
                is PairState.Failed -> {
                    Text(s.message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
                    Button(onClick = vm::retryPairing) { Text("Try again") }
                    TextButton(onClick = vm::cancelPairing) { Text("Back") }
                }
            }
        }
    }
}

@Composable
private fun Busy(text: String) {
    CircularProgressIndicator()
    Text(text, color = RemoteColors.Muted)
}

@Composable
private fun CodeEntry(error: String?, onSubmit: (String) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Text("Enter the code shown on your TV", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Text(
        "It has 6 characters, numbers and letters A–F.",
        color = RemoteColors.Muted,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
    OutlinedTextField(
        value = code,
        onValueChange = { v -> code = v.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6) },
        singleLine = true,
        isError = error != null,
        textStyle = TextStyle(
            fontSize = 32.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 8.sp,
            textAlign = TextAlign.Center,
            color = RemoteColors.OnKey,
        ),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { if (code.length == 6) onSubmit(code) }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
    if (error != null) {
        Text(error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
    }
    Button(onClick = { onSubmit(code) }, enabled = code.length == 6, modifier = Modifier.fillMaxWidth()) {
        Text("Pair")
    }
}
