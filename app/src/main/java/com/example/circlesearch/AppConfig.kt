package com.example.circlesearch

import android.content.Context

object AppConfig {
    private const val PREFS = "circle_search_settings"
    private const val KEY_MODE = "search_mode"
    private const val KEY_BASE_URL = "api_base_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_MODEL = "model_name"
    const val MODE_GOOGLE = "google"
    const val MODE_AI = "ai"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun mode(context: Context) = prefs(context).getString(KEY_MODE, MODE_GOOGLE) ?: MODE_GOOGLE
    fun baseUrl(context: Context) = prefs(context).getString(KEY_BASE_URL,
        "https://openrouter.ai/api/v1/chat/completions") ?: "https://openrouter.ai/api/v1/chat/completions"
    fun apiKey(context: Context) = prefs(context).getString(KEY_API_KEY, "") ?: ""
    fun model(context: Context) = prefs(context).getString(KEY_MODEL, "google/gemini-2.5-flash")
        ?: "google/gemini-2.5-flash"

    fun save(context: Context, mode: String, baseUrl: String, apiKey: String, model: String) {
        prefs(context).edit().putString(KEY_MODE, mode).putString(KEY_BASE_URL, baseUrl.trim())
            .putString(KEY_API_KEY, apiKey.trim()).putString(KEY_MODEL, model.trim()).apply()
    }
}
