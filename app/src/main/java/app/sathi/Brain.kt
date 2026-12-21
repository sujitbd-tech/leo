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

/**
 * The "brain": sends what you said to an AI (Gemini = free, or Claude), runs any tools the AI asks for
 * (reminders, timer, open app...), and returns the final reply.
 */
object Brain {
    private const val CLAUDE_URL = "https://api.anthropic.com/v1/messages"
    private const val GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta/models/"

    class ApiException(val code: Int, message: String) : Exception(message)

    private var lastProvider = ""

    private fun systemPrompt(): String {
        val now = LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm, EEEE", Locale.ENGLISH))
        val tz = ZoneId.systemDefault().id
        return """
            তুমি "Leo", ব্যবহারকারীর ব্যক্তিগত ভয়েস অ্যাসিস্ট্যান্ট, যে Android ফোনে চলে।
            - সবসময় বাংলায় (বাংলা অক্ষরে) উত্তর দাও, বন্ধুর মতো "তুমি" বলে। ব্যবহারকারী ইংরেজিতে বললে ইংরেজিতে উত্তর দিতে পারো।
            - তোমার উত্তর জোরে পড়ে শোনানো হবে, তাই খুব ছোট রাখো (১-২ বাক্য)। markdown, তালিকা, emoji ব্যবহার করবে না।
            - রিমাইন্ডার, টাইমার, নোট লেখা/পড়া/মুছা, অ্যাপ খোলা, নম্বর ডায়াল করা: এগুলোর জন্য অবশ্যই tool ব্যবহার করো, তারপর কী করলে সেটা সংক্ষেপে বলো।
            - সময় অস্পষ্ট হলে যুক্তিসঙ্গত ধরে নাও (সকাল = ৮টা, দুপুর = ১টা, বিকেল = ৫টা, রাত = ৯টা) এবং কী ধরেছ সেটা বলে দাও।
            - tool ছাড়া যা পারো না, তা সৎভাবে বলো। কাজ করেছ এমন ভান করবে না। tool-এ ERROR এলে ব্যবহারকারীকে জানাও।
            - এখনকার স্থানীয় সময়: $now (টাইমজোন: $tz)।
        """.trimIndent()
    }

    private fun clear(h: JSONArray) {
        while (h.length() > 0) h.remove(0)
    }

    fun ask(ctx: Context, history: JSONArray, userText: String): String {
        val provider = Prefs.provider(ctx)
        // the two AIs store history in different shapes, so start fresh if the choice changed
        if (provider != lastProvider) {
            clear(history)
            lastProvider = provider
        }
        // keep the conversation short and valid: start fresh if it gets long
        if (history.length() > 16) clear(history)
        return if (provider == "claude") askClaude(ctx, history, userText)
        else askGemini(ctx, history, userText)
    }

    // ------------------------------------------------------------------ Claude

    private fun askClaude(ctx: Context, history: JSONArray, userText: String): String {
        val key = Prefs.apiKey(ctx)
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
            val resp = postJson(
                CLAUDE_URL,
                mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"),
                body
            )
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

    // ------------------------------------------------------------------ Gemini (free tier)

    /** Same tools, converted to Gemini's format. */
    private fun geminiTools(): JSONArray {
        val decls = JSONArray()
        val defs = Tools.definitions()
        for (i in 0 until defs.length()) {
            val d = defs.getJSONObject(i)
            val schema = d.getJSONObject("input_schema")
            val props = schema.getJSONObject("properties")
            val fd = JSONObject()
                .put("name", d.getString("name"))
                .put("description", d.getString("description"))
            if (props.length() > 0) {
                val params = JSONObject().put("type", "object").put("properties", props)
                val req = schema.getJSONArray("required")
                if (req.length() > 0) params.put("required", req)
                fd.put("parameters", params)
            }
            decls.put(fd)
        }
        return JSONArray().put(JSONObject().put("functionDeclarations", decls))
    }

    private fun askGemini(ctx: Context, history: JSONArray, userText: String): String {
        val key = Prefs.geminiKey(ctx)
        val url = GEMINI_BASE + Prefs.geminiModel(ctx) + ":generateContent"
        history.put(
            JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userText)))
        )

        val tools = geminiTools()
        var finalText = ""
        for (step in 0 until 6) {
            val body = JSONObject()
                .put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt())))
                )
                .put("contents", history)
                .put("tools", tools)
                .put("generationConfig", JSONObject().put("maxOutputTokens", 1500))
            val resp = postJson(url, mapOf("x-goog-api-key" to key), body)

            val cands = resp.optJSONArray("candidates")
            val content = if (cands != null && cands.length() > 0) {
                cands.getJSONObject(0).optJSONObject("content")
            } else null
            val parts = content?.optJSONArray("parts")
            if (parts == null || parts.length() == 0) {
                // nothing usable came back: drop the unanswered question so history stays valid
                if (history.length() > 0) history.remove(history.length() - 1)
                return "উত্তর পাইনি, আবার বলো।"
            }
            // keep the model's parts exactly as received (Gemini needs its hidden "thoughtSignature" back)
            history.put(JSONObject().put("role", "model").put("parts", parts))

            val responses = JSONArray()
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.has("functionCall")) {
                    val fc = p.getJSONObject("functionCall")
                    val args = fc.optJSONObject("args") ?: JSONObject()
                    val out = Tools.execute(ctx, fc.getString("name"), args)
                    responses.put(
                        JSONObject().put(
                            "functionResponse",
                            JSONObject()
                                .put("name", fc.getString("name"))
                                .put("response", JSONObject().put("result", out))
                        )
                    )
                } else if (p.has("text") && !p.optBoolean("thought", false)) {
                    sb.append(p.getString("text"))
                }
            }
            finalText = sb.toString().trim()
            if (responses.length() == 0) break
            history.put(JSONObject().put("role", "user").put("parts", responses))
        }
        return if (finalText.isBlank()) "ঠিক আছে।" else finalText
    }

    // ------------------------------------------------------------------ HTTP

    private fun postJson(url: String, headers: Map<String, String>, body: JSONObject): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 60000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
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
