package org.jplayer.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import org.jplayer.app.ui.theme.JpMuted
import org.jplayer.core.StreamLinks

@Composable
fun OpenLinkDialog(
    clipboardText: String?,
    recentLinks: List<String>,
    error: String?,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val pasted = StreamLinks.clipboardUrl(clipboardText).orEmpty()
    var url by remember { mutableStateOf(pasted) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open network stream") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    label = { Text("URL") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
                if (error != null) {
                    Text(error, color = androidx.compose.ui.graphics.Color(0xFFFF6B6B), modifier = Modifier.padding(top = 8.dp))
                }
                if (recentLinks.isNotEmpty()) {
                    Text("Recent", color = JpMuted, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    recentLinks.forEach { link ->
                        Text(
                            link,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { url = link }
                                .padding(vertical = 6.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onOpen(url) }) { Text("Open") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
