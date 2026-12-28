package com.senhaji.jsennova

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object FirebaseRepo {
    private const val PROJECT_ID = "jsen-tv"
    private const val API_KEY = "AIzaSyCyY4MjrlyiPIgwGd4f2gc9chPJN3dV9ts"
    private const val BASE_URL = "https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/(default)/documents"
    const val SUBSCRIBE_URL = "https://senhajiijawad.github.io/jsen-tv-web/subscribe.html"

    @Volatile
    var cachedChannels: List<JsenChannel> = emptyList()

    private fun getJson(urlStr: String): JSONObject? = try {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 10000
        conn.readTimeout = 15000
        if (conn.responseCode in 200..299) {
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } else null
    } catch (_: Exception) { null }

    private fun docUrl(col: String, doc: String) = "$BASE_URL/$col/$doc?key=$API_KEY"
    private fun fsString(obj: JSONObject?, field: String): String =
        obj?.optJSONObject(field)?.optString("stringValue", "") ?: ""
    private fun fsInt(obj: JSONObject?, field: String): Int {
        val f = obj?.optJSONObject(field) ?: return 0
        return f.optString("integerValue", "0").toIntOrNull() ?: f.optDouble("doubleValue", 0.0).toInt()
    }
    private fun fsStringArray(obj: JSONObject?, field: String): List<String> {
        val arr = obj?.optJSONObject(field)?.optJSONObject("arrayValue")?.optJSONArray("values") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("stringValue", "")?.takeIf { s -> s.isNotBlank() } }
    }

    private fun parseChannelFromFs(mapFields: JSONObject): JsenChannel? {
        val name = fsString(mapFields, "name")
        if (name.isBlank()) return null
        val id = fsString(mapFields, "id").ifBlank { name }
        return JsenChannel(
            id = id,
            name = name,
            group = fsString(mapFields, "group").ifBlank { "Other" },
            logo = fsString(mapFields, "logo"),
            flag = fsString(mapFields, "flag"),
            tier = fsString(mapFields, "tier").ifBlank { "free" },
            sdServers = fsStringArray(mapFields, "sdServers"),
            hdServers = fsStringArray(mapFields, "hdServers")
        )
    }

    private fun saveLocalCache(ctx: Context, list: List<JsenChannel>) {
        try {
            val arr = JSONArray()
            for (ch in list) {
                arr.put(JSONObject().apply {
                    put("id", ch.id)
                    put("name", ch.name)
                    put("group", ch.group)
                    put("logo", ch.logo)
                    put("flag", ch.flag)
                    put("tier", ch.tier)
                    put("sd", JSONArray(ch.sdServers))
                    put("hd", JSONArray(ch.hdServers))
                })
            }
            Prefs.getCacheFile(ctx).writeText(arr.toString())
        } catch (_: Exception) {}
    }

    private fun loadLocalCache(ctx: Context): List<JsenChannel> = try {
        val file = Prefs.getCacheFile(ctx)
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val sdArr = o.optJSONArray("sd") ?: JSONArray()
                val hdArr = o.optJSONArray("hd") ?: JSONArray()
                JsenChannel(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    group = o.optString("group", "Other"),
                    logo = o.optString("logo"),
                    flag = o.optString("flag"),
                    tier = o.optString("tier", "free"),
                    sdServers = (0 until sdArr.length()).mapNotNull { sdArr.optString(it).takeIf { s -> s.isNotBlank() } },
                    hdServers = (0 until hdArr.length()).mapNotNull { hdArr.optString(it).takeIf { s -> s.isNotBlank() } }
                )
            }
        }
    } catch (_: Exception) { emptyList() }

    suspend fun loadCatalog(ctx: Context, forceRefresh: Boolean = false): List<JsenChannel> = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedChannels.isNotEmpty()) return@withContext cachedChannels
        val localList = loadLocalCache(ctx)
        val localVer = Prefs.getCatalogVersion(ctx)
        val settingsDoc = getJson(docUrl("public_data", "settings"))
        val remoteVer = fsInt(settingsDoc?.optJSONObject("fields"), "catalogVersion")

        if (!forceRefresh && localList.isNotEmpty() && (remoteVer == 0 || remoteVer == localVer)) {
            cachedChannels = localList
            return@withContext localList
        }

        val list = ArrayList<JsenChannel>()
        val metaDoc = getJson(docUrl("public_data", "catalog_free_meta"))
        val chunkCount = fsInt(metaDoc?.optJSONObject("fields"), "chunkCount")

        if (chunkCount > 0) {
            for (i in 0 until chunkCount) {
                val chunkDoc = getJson(docUrl("public_data", "catalog_free_$i")) ?: continue
                val vals = chunkDoc.optJSONObject("fields")
                    ?.optJSONObject("channels")
                    ?.optJSONObject("arrayValue")
                    ?.optJSONArray("values") ?: continue
                for (j in 0 until vals.length()) {
                    val m = vals.optJSONObject(j)?.optJSONObject("mapValue")?.optJSONObject("fields") ?: continue
                    parseChannelFromFs(m)?.let { list.add(it) }
                }
            }
        }

        if (list.isNotEmpty()) {
            saveLocalCache(ctx, list)
            if (remoteVer > 0) Prefs.setCatalogVersion(ctx, remoteVer)
            cachedChannels = list
            list
        } else {
            cachedChannels = localList
            localList
        }
    }
}
