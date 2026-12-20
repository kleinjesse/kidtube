package com.kidtube.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

val Bg = Color(0xFF12121A)
val CardBg = Color(0xFF1E1E2A)

@Composable
fun KidTubeApp(vm: AppViewModel) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8C84FF), background = Bg, surface = Bg)) {
        Surface(Modifier.fillMaxSize(), color = Bg) {
            when (val s = vm.screen) {
                Screen.Home -> HomeScreen(vm)
                is Screen.ChannelPage -> ChannelScreen(vm, s.id)
                is Screen.Player -> PlayerScreen(s.videos, s.index) { vm.screen = s.back }
                Screen.Parent -> ParentScreen(vm)
            }
            if (vm.pinPrompt) PinGate(vm)
        }
    }
}

@Composable
fun FocusCard(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "focusScale")
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.scale(scale).clip(shape)
            .border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, shape)
            .background(CardBg)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        content = content,
    )
}

@Composable
fun VideoCard(v: Video, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FocusCard(onClick, modifier) {
        AsyncImage(
            model = v.thumb, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF2A2A38)),
        )
        Column(Modifier.padding(10.dp)) {
            Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, minLines = 2)
            Text("${v.channelTitle} · ${v.published}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = Color(0xFFAAAAAA))
        }
    }
}

@Composable
fun HomeScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("KidTube", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (vm.loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
            IconButton(onClick = { vm.refresh() }) { Icon(Icons.Filled.Refresh, "Refresh") }
            IconButton(onClick = { vm.pinPrompt = true }) { Icon(Icons.Filled.Lock, "Parents") }
        }
        if (vm.channels.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "No channels yet.\nA grown-up needs to add some — tap the lock at the top right.",
                    style = MaterialTheme.typography.titleLarge, color = Color(0xFFBBBBBB),
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                items(vm.channels, key = { it.id }) { ch ->
                    val vids = vm.feeds[ch.id]
                    Column {
                        TextButton(onClick = { vm.openChannel(ch.id) }) {
                            Text(ch.title + "  ›", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        when {
                            vids == null && vm.loading -> Text("Loading…", Modifier.padding(start = 12.dp), color = Color.Gray)
                            vids == null -> Text("Couldn't load this channel right now.", Modifier.padding(start = 12.dp), color = Color.Gray)
                            else -> LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                items(vids, key = { it.id }) { v ->
                                    VideoCard(v, { vm.screen = Screen.Player(vids, vids.indexOf(v), Screen.Home) }, Modifier.width(280.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChannelScreen(vm: AppViewModel, id: String) {
    BackHandler { vm.screen = Screen.Home }
    val title = vm.channels.firstOrNull { it.id == id }?.title ?: ""
    val vids = vm.videosFor(id)
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.screen = Screen.Home }) { Icon(Icons.Filled.ArrowBack, "Back") }
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(260.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(8.dp),
        ) {
            items(vids, key = { it.id }) { v ->
                VideoCard(v, { vm.screen = Screen.Player(vids, vids.indexOf(v), Screen.ChannelPage(id)) })
            }
            if (id in vm.hasMore) {
                item(key = "more") {
                    Button(onClick = { vm.loadMore(id) }, Modifier.padding(8.dp)) { Text("Show more") }
                }
            }
        }
    }
}

/** Asks for the parent PIN (or creates one the first time). */
@Composable
fun PinGate(vm: AppViewModel) {
    val creating = !vm.store.hasPin
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    fun submit() {
        if (creating) {
            when {
                pin.length < 4 -> err = "Use at least 4 digits"
                pin != pin2 -> err = "PINs don't match"
                else -> { vm.store.setPin(pin); vm.pinPrompt = false; vm.screen = Screen.Parent }
            }
        } else if (vm.store.checkPin(pin)) {
            vm.pinPrompt = false; vm.screen = Screen.Parent
        } else { err = "Wrong PIN"; pin = "" }
    }
    AlertDialog(
        onDismissRequest = { vm.pinPrompt = false },
        title = { Text(if (creating) "Create a parent PIN" else "Parent PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                if (creating) OutlinedTextField(pin2, { pin2 = it.filter(Char::isDigit).take(8) }, label = { Text("Repeat PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { Button(onClick = ::submit) { Text("OK") } },
        dismissButton = { TextButton(onClick = { vm.pinPrompt = false }) { Text("Cancel") } },
    )
}
