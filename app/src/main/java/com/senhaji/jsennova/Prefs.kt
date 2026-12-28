package com.senhaji.jsennova

import android.content.Context
import org.json.JSONArray
import java.io.File

object Prefs {
    private const val NAME = "jsen_nova_prefs"
    const val THEME_CLASSIC = "classic"
    const val THEME_GRID = "grid"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun getKey(ctx: Context): String = sp(ctx).getString("activation_key", "") ?: ""
    fun setKey(ctx: Context, key: String, days: Int) {
        sp(ctx).edit()
            .putString("activation_key", key)
            .putInt("days_left", days)
            .putBoolean("is_pro", days > 0)
            .apply()
    }
    fun isPro(ctx: Context): Boolean = sp(ctx).getBoolean("is_pro", false)
    fun getDaysLeft(ctx: Context): Int = sp(ctx).getInt("days_left", 0)

    fun getCatalogVersion(ctx: Context): Int = sp(ctx).getInt("catalog_version", 0)
    fun setCatalogVersion(ctx: Context, v: Int) = sp(ctx).edit().putInt("catalog_version", v).apply()
    fun getCacheFile(ctx: Context): File = File(ctx.filesDir, "catalog_cache.json")

    fun getThemeMode(ctx: Context): String = sp(ctx).getString("theme_mode", THEME_CLASSIC) ?: THEME_CLASSIC
    fun setThemeMode(ctx: Context, mode: String) = sp(ctx).edit().putString("theme_mode", mode).apply()

    fun getFavorites(ctx: Context): MutableSet<String> {
        val raw = sp(ctx).getString("favorites_json", "[]") ?: "[]"
        val set = mutableSetOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) set.add(arr.getString(i))
        } catch (_: Exception) {}
        return set
    }

    fun toggleFavorite(ctx: Context, channelId: String): Boolean {
        val favs = getFavorites(ctx)
        val added = if (favs.contains(channelId)) {
            favs.remove(channelId); false
        } else {
            favs.add(channelId); true
        }
        val arr = JSONArray()
        favs.forEach { arr.put(it) }
        sp(ctx).edit().putString("favorites_json", arr.toString()).apply()
        return added
    }

    fun setLastSession(ctx: Context, country: String, channelId: String, serverIndex: Int = 0) {
        sp(ctx).edit()
            .putString("last_country", country)
            .putString("last_channel_id", channelId)
            .putInt("last_server_index", serverIndex.coerceAtLeast(0))
            .apply()
    }

    fun getLastCountry(ctx: Context): String = sp(ctx).getString("last_country", "") ?: ""
    fun getLastChannelId(ctx: Context): String = sp(ctx).getString("last_channel_id", "") ?: ""
    fun getLastServerIndex(ctx: Context): Int = sp(ctx).getInt("last_server_index", 0)
}
