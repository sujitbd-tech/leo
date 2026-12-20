package app.sathi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Talks to the Claude API. Sends what you said, runs any tools Claude asks for, returns the final reply. */
object Brain {
    private const val API_URL = "https://api.anthropic.com/v1/messages"

    class ApiException(val code: Int, message: String) : Exception(message)

    private fun systemPrompt(): String {
        val now = LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm, EEEE", Locale.ENGLISH))
        val tz = ZoneId.systemDefault().id
        return """
            তুমি "Leo", ব্যবহারকারীর ব্যক্তিগত ভয়েস অ্যাসিস্ট্যান্ট, যে Android ফোনে চলে।
            - সবসময় বাংলায় (বাংলা অক্ষরে) উত্তর দাও, বন্ধুর মতো "তুমি" বলে। ব্যবহারকারী ইংরেজিতে বললে ইংরেজিতে উত্তর দিতে পারো।
            - তোমার উত্তর জোরে পড়ে শোনানো হবে, তাই খুব ছোট রাখো (১-২ বাক্য)। markdown, তালিকা, emoji ব্যবহার করবে না।
            - রিমাইন্ডার, টাইমার, অ্যাপ খোলা, নম্বর ডায়াল করা: এগুলোর জন্য অবশ্যই tool ব্যবহার করো, তারপর কী করলে সেটা সংক্ষেপে বলো।
            - সময় অস্পষ্ট হলে যুক্তিসঙ্গত ধরে নাও (সকাল = ৮টা, দুপুর = ১টা, বিকেল = ৫টা, রাত = ৯টা) এবং কী ধরেছ সেটা বলে দাও।
            - tool ছাড়া যা পারো না, তা সৎভাবে বলো। কাজ করেছ এমন ভান করবে না। tool-এ ERROR এলে ব্যবহারকারীকে জানাও।
            - এখনকার স্থানীয় সময়: $now (টাইমজোন: $tz)।
        """.trimIndent()
    }

    fun ask(ctx: Context, history: JSONArray, userText: String): String {
        val key = Prefs.apiKey(ctx)
        // keep the conversation short and valid: start fresh if it gets long
        if (history.length() > 16) {
            while (history.length() > 0) history.remove(0)
        }
        history.put(JSONObject().put("role", "user").put("content", userText))

        val tools = Tools.definitions()
        var finalText = ""
        for (step in 0 until 6) {
            val body = JSONObject()
                .put("model", Prefs.model(ctx))
                .put("max_tokens", 600)
                .put("system", systemPrompt())
                .put("tools", tools)
                .put("messages", history)
            val resp = post(key, body)
            val content = resp.getJSONArray("content")
            history.put(JSONObject().put("role", "assistant").put("content", content))

            val results = JSONArray()
            val sb = StringBuilder()
            for (i in 0 until content.length()) {
                val block = content.getJSONObject(i)
                when (block.getString("type")) {
                    "text" -> sb.append(block.getString("text"))
                    "tool_use" -> {
                        val out = Tools.execute(ctx, block.getString("name"), block.getJSONObject("input"))
                        results.put(
                            JSONObject()
                                .put("type", "tool_result")
                                .put("tool_use_id", block.getString("id"))
                                .put("content", out)
                        )
                    }
                }
            }
            finalText = sb.toString().trim()
            if (results.length() == 0) break
            history.put(JSONObject().put("role", "user").put("content", results))
        }
        return if (finalText.isBlank()) "ঠিক আছে।" else finalText
    }

    private fun post(key: String, body: JSONObject): JSONObject {
        val conn = URL(API_URL).openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 60000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("x-api-key", key)
            conn.setRequestProperty("anthropic-version", "2023-06-01")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(text).getJSONObject("error").getString("message")
                } catch (e: Exception) {
                    text.take(200)
                }
                throw ApiException(code, msg)
            }
            JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }
}
