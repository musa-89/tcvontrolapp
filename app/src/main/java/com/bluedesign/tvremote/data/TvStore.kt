package com.bluedesign.tvremote.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A TV found on the network (or typed by IP). */
data class TvDevice(val name: String, val host: String)

/** A TV this phone has paired with. [certSha256] is remembered on the first connection. */
data class SavedTv(val host: String, val name: String, val certSha256: String? = null)

/** Paired TVs and the last one used, kept in SharedPreferences. */
class TvStore(context: Context) {
    private val prefs = context.getSharedPreferences("tvs", Context.MODE_PRIVATE)

    fun load(): List<SavedTv> {
        val raw = prefs.getString(KEY_TVS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                SavedTv(
                    host = o.getString("host"),
                    name = o.optString("name", o.getString("host")),
                    certSha256 = o.optString("cert").ifEmpty { null },
                )
            }
        }.getOrDefault(emptyList())
    }

    fun upsert(tv: SavedTv) {
        val list = load().filterNot { it.host == tv.host } + tv
        save(list)
    }

    fun remove(host: String) {
        save(load().filterNot { it.host == host })
        if (lastHost() == host) prefs.edit().remove(KEY_LAST).apply()
    }

    fun lastHost(): String? = prefs.getString(KEY_LAST, null)

    fun setLast(host: String) = prefs.edit().putString(KEY_LAST, host).apply()

    private fun save(list: List<SavedTv>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("host", it.host).put("name", it.name).put("cert", it.certSha256 ?: ""))
        }
        prefs.edit().putString(KEY_TVS, arr.toString()).apply()
    }

    private companion object {
        const val KEY_TVS = "tvs"
        const val KEY_LAST = "last"
    }
}
