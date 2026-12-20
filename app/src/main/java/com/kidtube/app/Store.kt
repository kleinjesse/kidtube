package com.kidtube.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Everything is stored on-device only. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("kidtube", Context.MODE_PRIVATE)

    var channels: List<Channel>
        get() = runCatching {
            val a = JSONArray(p.getString("channels", "[]"))
            (0 until a.length()).map { a.getJSONObject(it).let { o -> Channel(o.getString("id"), o.getString("title")) } }
        }.getOrDefault(emptyList())
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("id", it.id).put("title", it.title)) }
            p.edit().putString("channels", a.toString()).apply()
        }

    var apiKey: String
        get() = p.getString("apiKey", "") ?: ""
        set(v) = p.edit().putString("apiKey", v.trim()).apply()

    val hasPin get() = p.contains("pin")

    fun setPin(pin: String) = p.edit().putString("pin", hash(pin)).apply()
    fun checkPin(pin: String) = p.getString("pin", null) == hash(pin)

    private fun hash(pin: String) =
        MessageDigest.getInstance("SHA-256").digest("kidtube:$pin".toByteArray())
            .joinToString("") { "%02x".format(it) }
}
