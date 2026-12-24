package com.forgemesh.studio.core

import android.content.Context

object GeminiConfig {

    // =========================================================================
    // GEMINI API KEY BURAYA EKLENECEK
    // Google AI Studio (aistudio.google.com) ucretsiz anahtarini asagiya yaz.
    // =========================================================================
    const val GEMINI_API_KEY: String = "BURAYA_GEMINI_API_KEY_YAZ"

    const val MODEL_NAME: String = "gemini-2.5-flash"
    const val ENDPOINT_BASE: String = "https://generativelanguage.googleapis.com/v1beta/models"

    private const val PREFS_NAME = "forgemesh_prefs"
    private const val KEY_OVERRIDE = "gemini_api_key_override"

    fun resolveApiKey(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_OVERRIDE, null)?.trim().orEmpty()
        if (saved.isNotEmpty()) {
            return saved
        }
        return GEMINI_API_KEY.trim()
    }

    fun saveApiKeyOverride(context: Context, key: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_OVERRIDE, key.trim()).apply()
    }

    fun isConfigured(apiKey: String): Boolean {
        return apiKey.isNotBlank() && apiKey != "BURAYA_GEMINI_API_KEY_YAZ"
    }
}
