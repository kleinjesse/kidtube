package com.kidtube.app

import android.util.Xml
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Feed(val title: String, val videos: List<Video>)
data class UploadsPage(val videos: List<Video>, val next: String?, val title: String = "")
data class Resolved(val channels: List<Channel>, val failed: List<String>)

/**
 * Channel data without needing an API key: each channel's public RSS feed (latest ~15 videos).
 * If the parent adds a YouTube Data API key, the full uploads list is available too.
 */
object YouTube {
    private const val UA =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

    fun httpGet(url: String, maxBytes: Int = 2_000_000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        c.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes().take(maxBytes).toByteArray().toString(Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
    }

    fun feed(channelId: String): Feed {
        val xml = httpGet("https://www.youtube.com/feeds/videos.xml?channel_id=$channelId")
        val p = Xml.newPullParser()
        p.setInput(StringReader(xml))
        var channelTitle: String? = null
        var inEntry = false
        var id = ""; var title = ""; var pub = ""
        val raw = mutableListOf<Triple<String, String, String>>()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "entry" -> { inEntry = true; id = ""; title = ""; pub = "" }
                    "title" -> { val t = p.nextText(); if (inEntry) title = t else if (channelTitle == null) channelTitle = t }
                    "yt:videoId" -> id = p.nextText()
                    "published" -> if (inEntry) pub = p.nextText()
                }
            } else if (ev == XmlPullParser.END_TAG && p.name == "entry") {
                inEntry = false
                if (id.isNotEmpty()) raw += Triple(id, title, pub.take(10))
            }
            ev = p.next()
        }
        val ct = channelTitle ?: channelId
        return Feed(ct, raw.map { Video(it.first, it.second, channelId, ct, it.third) })
    }

    /** Full upload history, 50 per page. Needs a YouTube Data API v3 key. */
    fun uploads(channelId: String, channelTitle: String, apiKey: String, pageToken: String?): UploadsPage {
        val playlist = "UU" + channelId.substring(2)
        var url = "https://www.googleapis.com/youtube/v3/playlistItems?part=snippet&maxResults=50" +
            "&playlistId=$playlist&key=${URLEncoder.encode(apiKey, "UTF-8")}"
        if (pageToken != null) url += "&pageToken=$pageToken"
        val j = JSONObject(httpGet(url))
        val items = j.getJSONArray("items")
        val out = mutableListOf<Video>()
        var owner = channelTitle
        for (i in 0 until items.length()) {
            val s = items.getJSONObject(i).getJSONObject("snippet")
            if (owner.isBlank()) owner = s.optString("videoOwnerChannelTitle")
            val title = s.getString("title")
            if (title == "Private video" || title == "Deleted video") continue
            out += Video(
                s.getJSONObject("resourceId").getString("videoId"), title, channelId, owner,
                s.optString("publishedAt").take(10),
            )
        }
        val fixed = if (channelTitle.isBlank()) out.map { it.copy(channelTitle = owner) } else out
        return UploadsPage(fixed, j.optString("nextPageToken").ifEmpty { null }, owner)
    }

    private fun httpPost(url: String, body: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI")
        try {
            c.outputStream.use { it.write(body.toByteArray()) }
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
    }

    /** YouTube's own URL resolver (what the website uses). */
    private fun idViaResolver(url: String): String {
        val body = JSONObject().put(
            "context",
            JSONObject().put("client", JSONObject().put("clientName", "WEB").put("clientVersion", "2.20240101.00.00").put("hl", "en").put("gl", "US")),
        ).put("url", url).toString()
        val j = JSONObject(httpPost("https://www.youtube.com/youtubei/v1/navigation/resolve_url?prettyPrint=false", body))
        val id = j.getJSONObject("endpoint").getJSONObject("browseEndpoint").getString("browseId")
        if (!id.startsWith("UC")) error("unexpected id")
        return id
    }

    private fun idViaApi(handle: String, key: String): String {
        val url = "https://www.googleapis.com/youtube/v3/channels?part=id&forHandle=%40$handle&key=${URLEncoder.encode(key, "UTF-8")}"
        return JSONObject(httpGet(url)).getJSONArray("items").getJSONObject(0).getString("id")
    }

    private fun idViaPage(url: String): String {
        val html = httpGet(url, 1_500_000)
        Regex("rel=\"canonical\" href=\"https://www\\.youtube\\.com/channel/(UC[\\w-]{22})").find(html)?.let { return it.groupValues[1] }
        Regex("\"externalId\":\"(UC[\\w-]{22})\"").find(html)?.let { return it.groupValues[1] }
        Regex("\"channelId\":\"(UC[\\w-]{22})\"").find(html)?.let { return it.groupValues[1] }
        error("no channel id in page")
    }

    /** Feed from RSS; if that fails and an API key exists, fall back to the API. */
    fun feedAny(channelId: String, apiKey: String): Feed =
        try {
            feed(channelId)
        } catch (e: Exception) {
            if (apiKey.isBlank()) throw e
            val p = uploads(channelId, "", apiKey, null)
            Feed(p.title.ifBlank { channelId }, p.videos.take(20))
        }

    private fun resolveOne(r: Ref, key: String): Channel {
        val errs = mutableListOf<String>()
        fun <T> attempt(name: String, f: () -> T): T? =
            try { f() } catch (e: Exception) { errs += "$name: ${e.message?.take(40)}"; null }

        val id: String? = when (r) {
            is Ref.Id -> r.id
            is Ref.Handle -> {
                val url = "https://www.youtube.com/@${r.handle}"
                (if (key.isNotBlank()) attempt("api") { idViaApi(r.handle, key) } else null)
                    ?: attempt("lookup") { idViaResolver(url) }
                    ?: attempt("page") { idViaPage(url) }
            }
            is Ref.Legacy -> attempt("lookup") { idViaResolver(r.url) } ?: attempt("page") { idViaPage(r.url) }
        }
        if (id == null) error(errs.joinToString("; "))
        val title = attempt("feed") { feedAny(id, key).title }
            ?: throw IllegalStateException("found $id but couldn't load videos (${errs.lastOrNull()})")
        return Channel(id, title)
    }

    private fun label(r: Ref) = when (r) {
        is Ref.Id -> r.id
        is Ref.Handle -> "@${r.handle}"
        is Ref.Legacy -> r.url
    }

    suspend fun resolve(refs: List<Ref>, apiKey: String): Resolved = coroutineScope {
        val gate = Semaphore(4)
        val results = refs.map { r ->
            async(kotlinx.coroutines.Dispatchers.IO) {
                gate.withPermit {
                    try { Triple(r, resolveOne(r, apiKey), null as String?) }
                    catch (e: Exception) { Triple(r, null as Channel?, e.message ?: "error") }
                }
            }
        }.awaitAll()
        Resolved(
            results.mapNotNull { it.second }.distinctBy { it.id },
            results.filter { it.second == null }.map { "${label(it.first)} - ${it.third}" },
        )
    }
}
