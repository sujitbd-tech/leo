package app.sathi

import android.content.Context

object Prefs {
    const val DEFAULT_MODEL = "claude-haiku-5-5"
    const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"

    private fun sp(c: Context) = c.getSharedPreferences("sathi", Context.MODE_PRIVATE)

    /** "gemini" (free) or "claude" */
    fun provider(c: Context): String = sp(c).getString("provider", "gemini") ?: "gemini"
    fun setProvider(c: Context, v: String) = sp(c).edit().putString("provider", v).apply()

    // Claude
    fun apiKey(c: Context): String = sp(c).getString("api_key", "") ?: ""
    fun setApiKey(c: Context, v: String) = sp(c).edit().putString("api_key", v.trim()).apply()

    fun model(c: Context): String {
        val m = sp(c).getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        return if (m.isBlank()) DEFAULT_MODEL else m
    }

    fun setModel(c: Context, v: String) = sp(c).edit().putString("model", v.trim()).apply()

    // Gemini
    fun geminiKey(c: Context): String = sp(c).getString("gemini_key", "") ?: ""
    fun setGeminiKey(c: Context, v: String) = sp(c).edit().putString("gemini_key", v.trim()).apply()

    fun geminiModel(c: Context): String {
        val m = sp(c).getString("gemini_model", DEFAULT_GEMINI_MODEL) ?: DEFAULT_GEMINI_MODEL
        return if (m.isBlank()) DEFAULT_GEMINI_MODEL else m
    }

    fun setGeminiModel(c: Context, v: String) = sp(c).edit().putString("gemini_model", v.trim()).apply()

    /** The key for whichever brain is selected. */
    fun activeKey(c: Context): String =
        if (provider(c) == "claude") apiKey(c) else geminiKey(c)

    /** "system" (follow the phone), "light" or "dark" */
    fun themeMode(c: Context): String = sp(c).getString("theme", "system") ?: "system"
    fun setThemeMode(c: Context, v: String) = sp(c).edit().putString("theme", v).apply()

    fun lang(c: Context): String = sp(c).getString("lang", "bn-BD") ?: "bn-BD"
    fun setLang(c: Context, v: String) = sp(c).edit().putString("lang", v).apply()
}
