package com.crate.liquidglass.data

import android.content.Context

class PrefsStore(context: Context) {
    private val prefs = context.getSharedPreferences("crate_prefs", Context.MODE_PRIVATE)

    var windowsUrl: String
        get() = prefs.getString("windows_url", "") ?: ""
        set(v) = prefs.edit().putString("windows_url", normalizeUrl(v)).apply()

    var macUrl: String
        get() = prefs.getString("mac_url", "") ?: ""
        set(v) = prefs.edit().putString("mac_url", normalizeUrl(v)).apply()

    var manualReviewMode: Boolean
        get() = prefs.getBoolean("manual_review_mode", false)
        set(v) = prefs.edit().putBoolean("manual_review_mode", v).apply()

    private fun normalizeUrl(raw: String): String {
        val s = raw.trim().trimEnd('/')
        if (s.isBlank()) return ""
        val clean = s.removeSuffix("/mobile")
        return if (clean.startsWith("http://") || clean.startsWith("https://")) clean else "http://$clean:9740"
    }
}
