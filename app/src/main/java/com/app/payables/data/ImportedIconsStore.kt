package com.app.payables.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

object ImportedIconsStore {
    private const val PREF_NAME = "custom_icons_prefs"
    private const val KEY_URIS = "uris_json"
    private const val KEY_BRAND_COLORS = "brand_colors_json"

    fun getIcons(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_URIS, "[]") ?: "[]"
        return try {
            val array = JSONArray(json)
            buildList(array.length()) {
                for (i in 0 until array.length()) add(array.optString(i))
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun addIcon(
        context: Context,
        uriString: String,
        brandColorHexes: List<String> = emptyList(),
    ) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val current = getIcons(context).toMutableList()
        if (!current.contains(uriString)) current.add(uriString)
        val array = JSONArray()
        current.forEach { array.put(it) }
        prefs.edit { putString(KEY_URIS, array.toString()) }

        val cleanedHexes = brandColorHexes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanedHexes.isNotEmpty()) {
            setBrandColors(context, uriString, cleanedHexes)
        }
    }

    fun setBrandColors(context: Context, uriString: String, brandColorHexes: List<String>) {
        val cleaned = brandColorHexes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (uriString.isBlank() || cleaned.isEmpty()) return
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val mapObj = try {
            JSONObject(prefs.getString(KEY_BRAND_COLORS, "{}") ?: "{}")
        } catch (_: Throwable) {
            JSONObject()
        }
        mapObj.put(uriString, cleaned.joinToString(","))
        prefs.edit { putString(KEY_BRAND_COLORS, mapObj.toString()) }
    }

    fun getBrandColors(context: Context, uriString: String): List<String> {
        if (uriString.isBlank()) return emptyList()
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return try {
            val mapObj = JSONObject(prefs.getString(KEY_BRAND_COLORS, "{}") ?: "{}")
            val csv = mapObj.optString(uriString, "")
            if (csv.isBlank()) emptyList() else csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun removeIcon(context: Context, uriString: String) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val current = getIcons(context).toMutableList()
        current.remove(uriString)
        val array = JSONArray()
        current.forEach { array.put(it) }
        val mapObj = try {
            JSONObject(prefs.getString(KEY_BRAND_COLORS, "{}") ?: "{}")
        } catch (_: Throwable) {
            JSONObject()
        }
        mapObj.remove(uriString)
        prefs.edit {
            putString(KEY_URIS, array.toString())
            putString(KEY_BRAND_COLORS, mapObj.toString())
        }
    }

    fun clearAllIcons(context: Context) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit { clear() }
    }
}
