package app.sathi

import android.content.Context

object Prefs {
    const val DEFAULT_MODEL = "claude-haiku-5-5"

    private fun sp(c: Context) = c.getSharedPreferences("sathi", Context.MODE_PRIVATE)

    fun apiKey(c: Context): String = sp(c).getString("api_key", "") ?: ""
    fun setApiKey(c: Context, v: String) = sp(c).edit().putString("api_key", v.trim()).apply()

    fun model(c: Context): String {
        val m = sp(c).getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        return if (m.isBlank()) DEFAULT_MODEL else m
    }

    fun setModel(c: Context, v: String) = sp(c).edit().putString("model", v.trim()).apply()

    fun lang(c: Context): String = sp(c).getString("lang", "bn-BD") ?: "bn-BD"
    fun setLang(c: Context, v: String) = sp(c).edit().putString("lang", v).apply()
}
