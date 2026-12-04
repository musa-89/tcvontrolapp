package com.bluedesign.tvremote.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluedesign.tvremote.RemoteViewModel
import com.bluedesign.tvremote.data.SavedTv

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(vm: RemoteViewModel) {
    val found by vm.discovered.collectAsStateWithLifecycle()
    val searching by vm.searching.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val current by vm.current.collectAsStateWithLifecycle()
    var ip by rememberSaveable { mutableStateOf("") }
    var forgetTarget by remember { mutableStateOf<SavedTv?>(null) }

    DisposableEffect(Unit) {
        vm.startDiscovery()
        onDispose { vm.stopDiscovery() }
    }

    Scaffold(
        containerColor = RemoteColors.Background,
        topBar = {
            TopAppBar(
                title = { Text("Choose your TV") },
                navigationIcon = {
                    if (current != null) {
                        IconButton(onClick = vm::backToRemote) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to remote") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = RemoteColors.Background),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (saved.isNotEmpty()) {
                item { SectionTitle("Paired TVs") }
                items(saved, key = { "saved-" + it.host }) { tv ->
                    DeviceRow(tv.name, tv.host, onClick = { vm.chooseSaved(tv) }) {
                        IconButton(onClick = { forgetTarget = tv }) { Icon(Icons.Filled.Delete, "Forget ${tv.name}") }
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    SectionTitle("On this Wi-Fi")
                    if (searching) {
                        Spacer(Modifier.width(10.dp))
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                }
            }
            val newTvs = found.filterNot { f -> saved.any { it.host == f.host } }
            if (newTvs.isEmpty()) {
                item {
                    Text(
                        if (searching) "Looking for Google TV / Android TV devices…" else "No TVs found yet.",
                        color = RemoteColors.Muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(newTvs, key = { "found-" + it.host }) { tv ->
                DeviceRow(tv.name, "${tv.host} · tap to pair", onClick = { vm.choose(tv) })
            }

            item { Column {
                SectionTitle("Or enter the TV's IP address", Modifier.padding(top = 12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = ip,
                        onValueChange = { v -> ip = v.filter { it.isDigit() || it == '.' } },
                        placeholder = { Text("192.168.1.50") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { vm.chooseManual(ip) }),
                    )
                    Button(onClick = { vm.chooseManual(ip) }, enabled = ip.count { it == '.' } == 3) { Text("Connect") }
                }
                Text(
                    "On the TV: Settings › Network & Internet › your Wi-Fi network shows the IP address.",
                    color = RemoteColors.Muted,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } }

            item {
                Surface(color = RemoteColors.Surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(top = 12.dp)) {
                    Text(
                        "The phone and the TV must be on the same Wi-Fi. This app works with Hisense TVs that run " +
                            "Google TV or Android TV. The first time, the TV shows a code to type here.",
                        color = RemoteColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }
    }

    forgetTarget?.let { tv ->
        AlertDialog(
            onDismissRequest = { forgetTarget = null },
            title = { Text("Forget ${tv.name}?") },
            text = { Text("You'll need to pair again to control this TV.") },
            confirmButton = {
                TextButton(onClick = { vm.forget(tv); forgetTarget = null }) { Text("Forget") }
            },
            dismissButton = { TextButton(onClick = { forgetTarget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = RemoteColors.Accent, modifier = modifier.padding(bottom = 4.dp))
}

@Composable
private fun DeviceRow(
    name: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Surface(color = RemoteColors.Surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Tv, null, tint = RemoteColors.Accent)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = RemoteColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            trailing()
        }
    }
}
