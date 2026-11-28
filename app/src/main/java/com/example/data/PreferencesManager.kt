package com.example.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("crossboard_prefs", Context.MODE_PRIVATE)
    private val tokenStore = SecureTokenStore(prefs)

    companion object {
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_RECENT_URLS = "recent_urls"
        private const val KEY_SENSITIVITY = "sensitivity"
        private const val KEY_SCALE = "scale"
        private const val KEY_REVERSE_SCROLL = "reverse_scroll"
        private const val KEY_GESTURES = "gestures_json"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_CAST_SCREEN_OFF = "cast_screen_off"
        private const val KEY_DEVICE_PORT = "device_port"
        private const val KEY_POPUP_PERMISSION_ASKED = "popup_permission_asked"
        private const val KEY_USE_MONET_DYNAMIC_COLOR = "use_monet_dynamic_color"
        private const val KEY_ACCENT_COLOR_SCHEME = "accent_color_scheme"
        private const val KEY_PAIR_TOKEN_VERSION = "pair_token_version"
        private const val KEY_PAIR_ID = "pair_id"

        val DEFAULT_GESTURES = mapOf(
            "3-left" to "alt+shift+tab",
            "3-right" to "alt+tab",
            "3-up" to "ctrl+up",
            "3-down" to "ctrl+down",
            "3-tap" to "win+s",
            "4-left" to "alt+left",
            "4-right" to "alt+right",
            "4-up" to "ctrl+alt+up",
            "4-down" to "ctrl+alt+down",
            "4-tap" to "win+a"
        )
    }

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER_URL, "http://10.0.2.2:8080") ?: "http://10.0.2.2:8080"
        set(value) {
            val trimmed = value.trim()
            prefs.edit().putString(KEY_SERVER_URL, trimmed).apply()
            addRecentUrl(trimmed)
        }

    fun getRecentUrls(): List<String> {
        val raw = prefs.getString(KEY_RECENT_URLS, null) ?: return listOf(
            "http://10.0.2.2:8080",
            "http://localhost:8080"
        )
        return try {
            val jsonArray = JSONArray(raw)
            val list = mutableListOf<String>()
            for (i in 0 until jsonArray.length()) {
                list.add(jsonArray.getString(i))
            }
            if (list.isEmpty()) listOf("http://10.0.2.2:8080") else list
        } catch (e: Exception) {
            listOf("http://10.0.2.2:8080")
        }
    }

    fun addRecentUrl(url: String) {
        if (url.isBlank()) return
        val current = getRecentUrls().toMutableList()
        current.remove(url)
        current.add(0, url)
        val trimmed = current.take(5)
        val jsonArray = JSONArray()
        trimmed.forEach { jsonArray.put(it) }
        prefs.edit().putString(KEY_RECENT_URLS, jsonArray.toString()).apply()
    }

    var sensitivity: Float
        get() = prefs.getFloat(KEY_SENSITIVITY, 4.0f)
        set(value) = prefs.edit().putFloat(KEY_SENSITIVITY, value).apply()

    var scale: Float
        get() = prefs.getFloat(KEY_SCALE, 1.0f)
        set(value) = prefs.edit().putFloat(KEY_SCALE, value).apply()

    var reverseScroll: Boolean
        get() = prefs.getBoolean(KEY_REVERSE_SCROLL, false)
        set(value) = prefs.edit().putBoolean(KEY_REVERSE_SCROLL, value).apply()

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTICS, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTICS, value).apply()

    var castScreenOff: Boolean
        get() = prefs.getBoolean(KEY_CAST_SCREEN_OFF, false)
        set(value) = prefs.edit().putBoolean(KEY_CAST_SCREEN_OFF, value).apply()

    fun getGestures(): Map<String, String> {
        val raw = prefs.getString(KEY_GESTURES, null) ?: return DEFAULT_GESTURES
        return try {
            val json = JSONObject(raw)
            val map = DEFAULT_GESTURES.toMutableMap()
            DEFAULT_GESTURES.keys.forEach { key ->
                if (json.has(key)) {
                    val value = json.optString(key, "").trim()
                    if (value.isNotEmpty()) {
                        map[key] = value
                    }
                }
            }
            map
        } catch (e: Exception) {
            DEFAULT_GESTURES
        }
    }

    fun saveGesture(gestureKey: String, combo: String) {
        val current = getGestures().toMutableMap()
        current[gestureKey] = combo.trim()
        val json = JSONObject()
        current.forEach { (k, v) -> json.put(k, v) }
        prefs.edit().putString(KEY_GESTURES, json.toString()).apply()
    }

    var devicePort: Int
        get() = prefs.getInt(KEY_DEVICE_PORT, 80)
        set(value) = prefs.edit().putInt(KEY_DEVICE_PORT, value).apply()

    var popupPermissionAsked: Boolean
        get() = prefs.getBoolean(KEY_POPUP_PERMISSION_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_POPUP_PERMISSION_ASKED, value).apply()

    var useMonetDynamicColor: Boolean
        get() = prefs.getBoolean(KEY_USE_MONET_DYNAMIC_COLOR, true)
        set(value) = prefs.edit().putBoolean(KEY_USE_MONET_DYNAMIC_COLOR, value).apply()

    var accentColorScheme: String
        get() = prefs.getString(KEY_ACCENT_COLOR_SCHEME, "CHOCOLATE") ?: "CHOCOLATE"
        set(value) = prefs.edit().putString(KEY_ACCENT_COLOR_SCHEME, value).apply()

    // ── JWT Pairing Session ────────────────────────────────────────────

    fun getAuthToken(): String? = tokenStore.getToken()

    fun isPaired(): Boolean = !getAuthToken().isNullOrBlank()

    fun getTokenVersion(): Int? {
        return if (prefs.contains(KEY_PAIR_TOKEN_VERSION)) {
            prefs.getInt(KEY_PAIR_TOKEN_VERSION, -1).takeIf { it >= 0 }
        } else {
            null
        }
    }

    fun getPairId(): String? = prefs.getString(KEY_PAIR_ID, null)?.takeIf { it.isNotBlank() }

    fun savePairingSession(token: String, version: Int?, pairId: String?) {
        tokenStore.saveToken(token)
        prefs.edit().apply {
            if (version != null && version >= 0) {
                putInt(KEY_PAIR_TOKEN_VERSION, version)
            } else {
                remove(KEY_PAIR_TOKEN_VERSION)
            }
            if (!pairId.isNullOrBlank()) {
                putString(KEY_PAIR_ID, pairId.trim())
            } else {
                remove(KEY_PAIR_ID)
            }
        }.apply()
    }

    fun clearPairingSession() {
        tokenStore.clearToken()
        prefs.edit()
            .remove(KEY_PAIR_TOKEN_VERSION)
            .remove(KEY_PAIR_ID)
            .apply()
    }
}
