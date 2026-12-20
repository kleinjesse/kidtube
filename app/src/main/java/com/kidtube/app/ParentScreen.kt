package com.kidtube.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun ParentScreen(vm: AppViewModel) {
    BackHandler { vm.screen = Screen.Home }
    val ctx = LocalContext.current
    var showUrl by remember { mutableStateOf(false) }
    var showPaste by remember { mutableStateOf(false) }
    var showPin by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val text = runCatching {
                ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().take(2_000_000).toByteArray().toString(Charsets.UTF_8) }
            }.getOrNull()
            if (text == null) vm.importMessage = "Couldn't read that file." else vm.startImport(text)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.screen = Screen.Home }) { Icon(Icons.Filled.ArrowBack, "Back") }
                Text("Parent settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            }
        }
        item { Text("Upload channel whitelist", style = MaterialTheme.typography.titleLarge) }
        item {
            Text("Text, CSV or a Google Doc/Sheet link. One channel per line: a channel ID (UC…), an @handle, or a youtube.com channel link.",
                color = Color(0xFFBBBBBB))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !vm.importBusy) { Text("Choose file") }
                Button(onClick = { showUrl = true }, enabled = !vm.importBusy) { Text("From link") }
                Button(onClick = { showPaste = true }, enabled = !vm.importBusy) { Text("Paste text") }
                Button(onClick = {
                    vm.startImport(ctx.assets.open("whitelist.txt").bufferedReader().use { it.readText() })
                }, enabled = !vm.importBusy) { Text("Built-in list") }
            }
        }
        if (vm.importBusy) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp)); Spacer(Modifier.width(12.dp)); Text("Looking up channels…") } }
        vm.importMessage?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.primary) } }

        item { HorizontalDivider() }
        item { Text("Allowed channels (${vm.channels.size})", style = MaterialTheme.typography.titleLarge) }
        items(vm.channels, key = { it.id }) { ch ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(ch.title, fontWeight = FontWeight.SemiBold)
                    Text(ch.id, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
                IconButton(onClick = { vm.removeChannel(ch.id) }) { Icon(Icons.Filled.Delete, "Remove ${ch.title}") }
            }
        }

        item { HorizontalDivider() }
        item { Text("Optional: YouTube Data API key", style = MaterialTheme.typography.titleLarge) }
        item {
            Text("Without a key, each channel shows its latest ~15 videos. With a free key, kids can browse the full upload history.",
                color = Color(0xFFBBBBBB))
        }
        item {
            var key by remember(vm.apiKey) { mutableStateOf(vm.apiKey) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(key, { key = it }, label = { Text("API key") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = { vm.saveApiKey(key) }) { Text("Save") }
            }
        }
        item { HorizontalDivider() }
        item { Button(onClick = { showPin = true }) { Text("Change PIN") } }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showUrl) {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showUrl = false },
            title = { Text("Whitelist link") },
            text = { OutlinedTextField(url, { url = it }, label = { Text("https://…") }, singleLine = true) },
            confirmButton = { Button(onClick = { showUrl = false; vm.startImportFromUrl(url) }, enabled = url.isNotBlank()) { Text("Import") } },
            dismissButton = { TextButton(onClick = { showUrl = false }) { Text("Cancel") } },
        )
    }
    if (showPaste) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text("Paste channel list") },
            text = { OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth().height(220.dp), label = { Text("One channel per line") }) },
            confirmButton = { Button(onClick = { showPaste = false; vm.startImport(text) }, enabled = text.isNotBlank()) { Text("Import") } },
            dismissButton = { TextButton(onClick = { showPaste = false }) { Text("Cancel") } },
        )
    }
    if (showPin) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPin = false },
            title = { Text("New PIN") },
            text = { OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("4–8 digits") }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword)) },
            confirmButton = { Button(onClick = { vm.store.setPin(pin); showPin = false }, enabled = pin.length >= 4) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showPin = false }) { Text("Cancel") } },
        )
    }
    vm.importPreview?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.importPreview = null },
            title = { Text("Found ${p.channels.size} channels") },
            text = {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(p.channels, key = { it.id }) { Text("✓ ${it.title}") }
                    items(p.problems) { Text("• $it", color = Color(0xFFFFB74D), style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.applyImport(replace = true) }, enabled = p.channels.isNotEmpty()) { Text("Replace list") }
                    Button(onClick = { vm.applyImport(replace = false) }, enabled = p.channels.isNotEmpty()) { Text("Add to list") }
                }
            },
            dismissButton = { TextButton(onClick = { vm.importPreview = null }) { Text("Cancel") } },
        )
    }
}
