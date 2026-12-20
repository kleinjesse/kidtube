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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF12121A)
val CardBg = Color(0xFF1E1E2A)

@Composable
fun KidTubeApp(vm: AppViewModel) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8C84FF), background = Bg, surface = Bg)) {
        Surface(Modifier.fillMaxSize(), color = Bg) {
            Box(Modifier.fillMaxSize().systemBarsPadding()) {
            when (vm.screen) {
                Screen.Home -> HomeScreen(vm)
                Screen.Parent -> ParentScreen(vm)
            }
            }
            if (vm.pinPrompt) PinGate(vm)
        }
    }
}

private val AvatarColors = listOf(0xFFE57373, 0xFFBA68C8, 0xFF7986CB, 0xFF4FC3F7, 0xFF4DB6AC, 0xFF81C784, 0xFFFFB74D, 0xFFA1887F).map { Color(it) }

@Composable
fun Avatar(name: String, id: String, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(AvatarColors[(id.hashCode() and 0x7fffffff) % AvatarColors.size]),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?", color = Color.White,
            fontWeight = FontWeight.Bold, fontSize = (size.value * 0.45f).sp)
    }
}

@Composable
fun VideoTile(v: Video, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.clip(shape).clickable(interactionSource = src, indication = null, onClick = onClick).padding(4.dp)) {
        AsyncImage(
            model = v.thumb, contentDescription = v.title, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape)
                .border(if (focused) 4.dp else 0.dp, if (focused) Color.White else Color.Transparent, shape)
                .background(Color(0xFF2A2A38)),
        )
        Row(Modifier.padding(top = 10.dp, start = 2.dp, end = 2.dp, bottom = 6.dp)) {
            Avatar(v.channelTitle, v.channelId, 38.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyLarge, minLines = 2)
                Text("${v.channelTitle} · ${v.published}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = Color(0xFFAAAAAA))
            }
        }
    }
}

@Composable
fun HomeScreen(vm: AppViewModel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var searching by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    val sel = vm.selected

    BackHandler(enabled = sel != null || searching) {
        if (searching) { searching = false; q = "" } else vm.selectChannel(null)
    }

    val base = remember(vm.feeds, vm.more, sel) {
        (if (sel == null) vm.feeds.values.flatten().sortedByDescending { it.published }.take(150) else vm.videosFor(sel))
            .distinctBy { it.id }
    }
    val list = remember(base, q) {
        if (q.isBlank()) base else base.filter { it.title.contains(q, true) || it.channelTitle.contains(q, true) }
    }

    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 40.dp, height = 28.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFFF3D3D)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
            }
            Spacer(Modifier.width(10.dp))
            Text("KidTube", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (vm.loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp)
            IconButton(onClick = { searching = !searching; if (!searching) q = "" }) { Icon(Icons.Filled.Search, "Search") }
            IconButton(onClick = { vm.refresh() }) { Icon(Icons.Filled.Refresh, "Refresh") }
            IconButton(onClick = { vm.pinPrompt = true }) { Icon(Icons.Filled.Lock, "Parents") }
        }
        if (searching) {
            OutlinedTextField(q, { q = it }, singleLine = true, label = { Text("Search your videos") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))
        }
        if (vm.channels.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No channels yet.\nA grown-up needs to add some - tap the lock at the top right.",
                    style = MaterialTheme.typography.titleLarge, color = Color(0xFFBBBBBB))
            }
            return@Column
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        ) {
            item(key = "all") { FilterChip(selected = sel == null, onClick = { vm.selectChannel(null) }, label = { Text("All") }) }
            items(vm.channels, key = { it.id }) { ch ->
                FilterChip(
                    selected = sel == ch.id, onClick = { vm.selectChannel(ch.id) },
                    label = { Text(ch.title, maxLines = 1) },
                    leadingIcon = { Avatar(ch.title, ch.id, 22.dp) },
                )
            }
        }
        if (vm.failedChannels > 0 && !vm.loading) {
            Text("${vm.failedChannels} channel(s) couldn't load: ${vm.lastError?.take(300) ?: "unknown error"}",
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = Color(0xFFFFB74D), style = MaterialTheme.typography.bodySmall)
        }
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (vm.loading) CircularProgressIndicator()
                else Text(if (q.isNotBlank()) "Nothing matches that search." else "No videos to show yet.",
                    style = MaterialTheme.typography.titleMedium, color = Color(0xFFBBBBBB))
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(300.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            ) {
                items(list, key = { it.id }) { v ->
                    VideoTile(v, { ctx.startActivity(PlayerActivity.intent(ctx, list.map { it.id }, list.indexOf(v))) })
                }
                if (sel != null && sel in vm.hasMore && q.isBlank()) {
                    item(key = "more", span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            Button(onClick = { vm.loadMore(sel) }) { Text("Show more") }
                        }
                    }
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
