package com.bluedesign.tvremote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.bluedesign.tvremote.atv.TvKey

/**
 * Phone keyboard that types into the focused text box on the TV (search, login, etc.).
 * Every change is sent live: new letters are inserted, removed ones are deleted with backspace.
 */
@Composable
fun KeyboardPanel(
    onText: (String) -> Unit,
    onKey: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var value by remember { mutableStateOf(TextFieldValue("")) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }

    // Sends the difference between what the TV has and the new text.
    fun sync(old: String, new: String) {
        if (old == new) return
        val common = old.commonPrefixWith(new).length
        repeat(old.length - common) { onKey(TvKey.DEL) }
        if (new.length > common) onText(new.substring(common))
    }

    fun setText(newText: String) {
        sync(value.text, newText)
        value = TextFieldValue(newText, TextRange(newText.length))
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = RemoteColors.Surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        tonalElevation = 6.dp,
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Type on TV", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Select a search box on the TV, then type here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = RemoteColors.Muted,
                    )
                }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close keyboard") }
            }

            OutlinedTextField(
                value = value,
                onValueChange = { new ->
                    sync(value.text, new.text)
                    value = new
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                singleLine = true,
                placeholder = { Text("Search movies, shows, apps…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (value.text.isNotEmpty()) {
                        IconButton(onClick = { setText("") }) { Icon(Icons.Filled.Clear, "Clear text on TV") }
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onKey(TvKey.ENTER) }),
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Small arrows to move through results without closing the keyboard.
                IconKey("Left", Icons.AutoMirrored.Filled.KeyboardArrowLeft, { onKey(TvKey.DPAD_LEFT) }, size = 44.dp, repeat = true)
                IconKey("Up", Icons.Filled.KeyboardArrowUp, { onKey(TvKey.DPAD_UP) }, size = 44.dp, repeat = true)
                IconKey("Down", Icons.Filled.KeyboardArrowDown, { onKey(TvKey.DPAD_DOWN) }, size = 44.dp, repeat = true)
                IconKey("Right", Icons.AutoMirrored.Filled.KeyboardArrowRight, { onKey(TvKey.DPAD_RIGHT) }, size = 44.dp, repeat = true)
                Spacer(Modifier.weight(1f))
                IconKey(
                    "Backspace",
                    Icons.AutoMirrored.Filled.Backspace,
                    {
                        if (value.text.isNotEmpty()) setText(value.text.dropLast(1)) else onKey(TvKey.DEL)
                    },
                    size = 44.dp,
                    repeat = true,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onKey(TvKey.ENTER) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Search, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Search / Enter")
                }
                Button(onClick = { onKey(TvKey.DPAD_CENTER) }, modifier = Modifier.weight(1f)) { Text("OK") }
            }
        }
    }
}
