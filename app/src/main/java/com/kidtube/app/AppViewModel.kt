package com.kidtube.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val store = Store(app)

    var channels by mutableStateOf(store.channels)
    var feeds by mutableStateOf<Map<String, List<Video>>>(emptyMap())
    var loading by mutableStateOf(false)
    var failedChannels by mutableStateOf(0)
    var lastError by mutableStateOf<String?>(null)
    var selected by mutableStateOf<String?>(null)
    var screen by mutableStateOf<Screen>(Screen.Home)

    // Parent area
    var pinPrompt by mutableStateOf(false)
    var importBusy by mutableStateOf(false)
    var importMessage by mutableStateOf<String?>(null)
    var importPreview by mutableStateOf<ImportPreview?>(null)
    var apiKey by mutableStateOf(store.apiKey)

    // Full upload lists (only when an API key is set)
    var more by mutableStateOf<Map<String, List<Video>>>(emptyMap())
    private var nextTokens = mutableMapOf<String, String?>()
    var hasMore by mutableStateOf<Set<String>>(emptySet())

    init { refresh() }

    fun refresh() {
        val list = channels
        if (list.isEmpty()) { feeds = emptyMap(); return }
        viewModelScope.launch {
            loading = true
            val results = list.map { ch ->
                async(Dispatchers.IO) { ch to runCatching { YouTube.feedAny(ch.id, apiKey).videos } }
            }.awaitAll()
            val merged = feeds.toMutableMap()
            results.forEach { (ch, r) -> r.getOrNull()?.let { merged[ch.id] = it } }
            feeds = merged
            failedChannels = results.count { it.second.isFailure }
            lastError = results.filter { it.second.isFailure }.joinToString(" | ") { "${it.first.title}: ${it.second.exceptionOrNull()?.message}" }.ifBlank { null }
            loading = false
        }
    }

    fun selectChannel(id: String?) {
        selected = id
        if (id != null && apiKey.isNotBlank() && more[id] == null) loadMore(id)
    }

    fun videosFor(id: String): List<Video> = more[id] ?: feeds[id] ?: emptyList()

    fun loadMore(id: String) {
        val ch = channels.firstOrNull { it.id == id } ?: return
        if (apiKey.isBlank()) return
        viewModelScope.launch {
            val page = runCatching {
                withContext(Dispatchers.IO) { YouTube.uploads(id, ch.title, apiKey, nextTokens[id]) }
            }.getOrNull() ?: return@launch
            more = more + (id to ((more[id] ?: emptyList()) + page.videos))
            nextTokens[id] = page.next
            hasMore = if (page.next != null) hasMore + id else hasMore - id
        }
    }

    fun saveApiKey(k: String) {
        store.apiKey = k
        apiKey = store.apiKey
        more = emptyMap(); nextTokens.clear(); hasMore = emptySet()
    }

    // ---- Whitelist import ----
    fun startImport(text: String) {
        viewModelScope.launch {
            importBusy = true; importMessage = null
            // Optional line in the document:  apikey: AIza...   (saved on this device)
            val keyMatch = Regex("(?i)api[ _-]?key\\s*[:=]\\s*[\"'\\u201c\\u201d]?([A-Za-z0-9_.-]{25,})").find(text)
            keyMatch?.let { saveApiKey(it.groupValues[1]) }
            val parsed = WhitelistParser.parse(text)
            if (parsed.refs.isEmpty()) {
                if (keyMatch != null) importMessage = "API key saved on this device, but no channels were found in that document." else importMessage = "No channels found in that document. Use channel IDs (UC…), @handles or youtube.com channel links, one per line."
            } else {
                val r = YouTube.resolve(parsed.refs, apiKey)
                importPreview = ImportPreview(r.channels, r.failed + parsed.unrecognized.map { "Ignored line: $it" })
                if (keyMatch != null) importMessage = "API key saved on this device."
            }
            importBusy = false
        }
    }

    fun startImportFromUrl(input: String) {
        viewModelScope.launch {
            importBusy = true; importMessage = null
            var url = input.trim()
            if (!url.startsWith("http", ignoreCase = true)) url = "https://$url"
            // github.com/<user>/<repo>/blob/<branch>/<file>  ->  raw file
            Regex("^https://github\\.com/([^/]+)/([^/]+)/blob/(.+)$").find(url)?.let {
                url = "https://raw.githubusercontent.com/${it.groupValues[1]}/${it.groupValues[2]}/${it.groupValues[3]}"
            }
            val result = runCatching {
                withContext(Dispatchers.IO) { YouTube.httpGet(WhitelistParser.exportUrl(url)) }
            }
            importBusy = false
            val text = result.getOrNull()
            if (text == null) importMessage = "Couldn't download that link (${result.exceptionOrNull()?.message}). Check the spelling - web addresses are case-sensitive - or use \"Built-in list\"."
            else startImport(text)
        }
    }

    fun applyImport(replace: Boolean) {
        val p = importPreview ?: return
        val list = if (replace) p.channels else (channels + p.channels).distinctBy { it.id }
        updateChannels(list)
        importPreview = null
        importMessage = "Whitelist now has ${list.size} channels."
    }

    fun updateChannels(list: List<Channel>) {
        store.channels = list
        channels = list
        if (selected != null && list.none { it.id == selected }) selected = null
        feeds = feeds.filterKeys { k -> list.any { it.id == k } }
        refresh()
    }

    fun removeChannel(id: String) = updateChannels(channels.filter { it.id != id })
}
