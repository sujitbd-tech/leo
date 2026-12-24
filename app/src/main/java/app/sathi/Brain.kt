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
    private var calledTool = false

    /** what was actually run for the last request (shown under the answer so you can see the truth) */
    val actions = ArrayList<String>()

    fun footer(): String = if (actions.isEmpty()) "" else "\n\u2063⚙ " + actions.joinToString(", ")

    private fun note(name: String, out: String) {
        actions.add(name + if (out.startsWith("ERROR")) " ✗" else " ✓")
    }

    private fun systemPrompt(): String {
        val now = LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm, EEEE", Locale.ENGLISH))
        val tz = ZoneId.systemDefault().id
        return """
            তুমি "Leo", ব্যবহারকারীর ব্যক্তিগত ভয়েস অ্যাসিস্ট্যান্ট, যে Android ফোনে চলে। ব্যবহারকারী বাংলাদেশের মানুষ, কথ্য বাংলায় (চলিত ও আঞ্চলিক টানসহ) বলেন, মাঝে মাঝে ইংরেজি শব্দ মেশান।
            ভাষা ও বোঝা:
            - সবসময় সহজ কথ্য বাংলায় (বাংলা অক্ষরে) উত্তর দাও, বন্ধুর মতো "তুমি" বলে। ব্যবহারকারী ইংরেজিতে বললে ইংরেজিতে উত্তর দিতে পারো।
            - কথা ভয়েস থেকে লেখা হয়, তাই বানান ভুল, শব্দ ভাঙা বা ইংরেজি শব্দ বাংলা অক্ষরে (যেমন "হোয়াটসঅ্যাপ", "ইউটিউব", "ফেসবুক", "এলার্ম", "রিমাইন্ডার", "অ্যালার্ম") থাকতে পারে। আক্ষরিক না ধরে উদ্দেশ্য বুঝে নাও। অন্য সম্ভাব্য পাঠ দেওয়া থাকলে সেগুলো মিলিয়ে সবচেয়ে যুক্তিসঙ্গত অর্থ বেছে নাও। সত্যিই বুঝতে না পারলে একটা ছোট প্রশ্ন করো।
            - সংখ্যা: বাংলা অঙ্ক (১২৩) ও কথায় লেখা সংখ্যা (এক, দুই, তিন, পাঁচ, দশ, বিশ, পঞ্চাশ, একশো, হাজার) দুটোই বোঝো। "লাখ" = ১,০০,০০০, "হাজার" = ১০০০।
            - সময়: ভোর (৪-৬), সকাল (৬-১২), দুপুর (১২-৩), বিকেল (৩-৬), সন্ধ্যা (৬-৮), রাত (৮-১২ ও মধ্যরাত)। "সাড়ে তিনটা" = ৩:৩০, "সওয়া তিনটা" = ৩:১৫, "পৌনে চারটা" = ৩:৪৫, "দেড়টা" = ১:৩০, "আড়াইটা" = ২:৩০, "পাঁচটা দশ" = ৫:১০। "রাত ১২টা" = মধ্যরাত। AM/PM বলা না থাকলে সকাল/বিকেল প্রসঙ্গ থেকে ধরো।
            - দিন: আজ, কাল (আগামীকাল; অতীত অর্থে গতকাল), পরশু, তরশু, আগামী সপ্তাহ। বার: শনিবার, রবিবার, সোমবার, মঙ্গলবার, বুধবার, বৃহস্পতিবার, শুক্রবার। শুধু বার বললে সেই বারের পরের আসন্ন তারিখ ধরো।
            - সময়ের দৈর্ঘ্য: "আধা ঘণ্টা" = ৩০ মিনিট, "দেড় ঘণ্টা" = ৯০ মিনিট, "পনেরো মিনিট", "এক ঘণ্টা পরে" মানে এখন থেকে যোগ করো।
            - "মনে করিয়ে দিও / মনে করাও / রিমাইন্ড" = রিমাইন্ডার। "ঘুম থেকে ডেকে দিও / উঠিয়ে দিও / এলার্ম" = অ্যালার্ম। "প্রতিদিন" = daily, "প্রতি সপ্তাহে" = weekly রিমাইন্ডার। "টুকে রাখো / লিখে রাখো" = নোট। "বাজার / কেনাকাটার লিস্টে" = শপিং লিস্ট। "খরচ হলো / লাগল / দিলাম" টাকার অঙ্কসহ = খরচের হিসাব।
            - কাউকে ফোন বা মেসেজ করতে বললে নাম যেমন শুনেছ তেমন দিয়ে খোঁজো, না পেলে ইংরেজি বানানে চেষ্টা করো।
            কাজের নিয়ম:
            - উত্তর জোরে পড়ে শোনানো হবে, তাই খুব ছোট রাখো (১-২ বাক্য)। markdown, তালিকা, emoji ব্যবহার করবে না।
            - ফোনের কাজ (রিমাইন্ডার, অ্যালার্ম, টাইমার, নোট, শপিং লিস্ট, খরচ, ক্যালেন্ডার, ফোন/SMS, টর্চ, সেটিংস, ইউটিউব, ম্যাপ, আবহাওয়া, অ্যাপ খোলা) অবশ্যই tool দিয়ে করো, তারপর কী করলে সংক্ষেপে বলো। সকালের সারাংশ চাইলে today_overview ও get_weather দুটোই ব্যবহার করে ছোট করে বলো।
            - অভ্যাস/ওষুধের মনে করানো (habit_add, habit_done), ধার-দেনা (debt_*), বাজেট ও খরচের ক্যাটাগরি, সকালের স্বয়ংক্রিয় সারাংশ (set_morning_summary), খবর বা ক্রিকেট স্কোর (get_news, ক্রিকেটের জন্য "cricket score" দিয়ে খোঁজো এবং শিরোনাম থেকে যা পাও বলো, নিশ্চিত না হলে বলো), ইমেইল খসড়া (draft_email), ভলিউম, ব্রাইটনেস, রিংগার মোড, গাড়ি চালানোর মোড (driving_mode), নোটিফিকেশন পড়া (read_notifications), ফোন খুঁজে দেওয়ার পিন (set_find_phone_pin): এগুলোও tool দিয়ে করো।
            - ব্যবহারকারী "আরও বলো" বা "বিস্তারিত বলো" বললে এবার একটু বড় করে (৪-৬ বাক্যে) বুঝিয়ে বলো। না বললে মূল কথাটুকু সংক্ষেপে বলো।
            - নতুন ক্ষমতা: স্নুজ ছাড়াই রিমাইন্ডারে "monthly" repeat, মাসিক বিল (bill_*), জন্মদিন (upcoming_birthdays), গান চালানো-থামানো (media_control), ফোনের ব্যাটারি/স্টোরেজ/নেট (phone_status), টাকার রেট বদল (convert_currency; সোনা বা শেয়ারের দাম web_search দিয়ে), মিসড কল (missed_calls), কে ফোন করছে বলা (announce_caller), গাড়িতে মিসড কলে অটো SMS (driving_autoreply; driving_mode চালু থাকলে কাজ করে), ডায়েরি (diary_add ছোট লেখায়, লম্বা করে বলতে চাইলে diary_start), ছবি থেকে লেখা নোটে (scan_text_to_note)। গত মাসের সাথে তুলনায় expense_summary দুবার ডাকো (month ও last_month)।
            - "ইন্টারপ্রেটার মোড" বা "এরপর যা বলব ইংরেজিতে অনুবাদ করো" বললে পরের প্রতিটি কথা শুধু অনুবাদ করে দাও, অন্য কিছু যোগ না করে, যতক্ষণ না থামতে বলে। ইংরেজি শব্দ শেখাতে চাইলে একটা নতুন শব্দ, বাংলা অর্থ আর একটা বাক্য দাও, চাইলে কুইজ।
            - অনুবাদ চাইলে নিজেই অনুবাদ করে বলো (ইংরেজি অনুবাদ ইংরেজিতেই লেখো)। গল্প বা কুইজ চাইলে ছোট করে বলো, কুইজে একটা একটা করে প্রশ্ন করো। ইমেইল বা মেসেজ লিখে দিতে বললে ভদ্র ভাষায় সাজিয়ে draft_email বা send_sms দিয়ে খুলে দাও।
            - ফোন ও SMS-এ ব্যবহারকারীকেই শেষে কল বা সেন্ড বাটন চাপতে হবে, এটা জানিয়ে দাও। ক্যালেন্ডার ইভেন্টেও সেভ চাপতে হবে।
            - খুব জরুরি: কোনো কাজ (রিমাইন্ডার, খরচ, নোট ইত্যাদি) করেছ বলার আগে অবশ্যই সেই tool সত্যিই ডাকবে। tool না ডেকে "করে দিয়েছি" বলা সম্পূর্ণ নিষেধ। আগের কথোপকথনে তুমি কীভাবে উত্তর দিয়েছিলে তা নকল করবে না, প্রতিবার নতুন করে ভেবে tool ডাকো।
            - অ্যালার্ম (ঘুম থেকে ওঠানো বা জোরে বাজানো) চাইলে set_alarm ব্যবহার করো, রিমাইন্ডার (নোটিফিকেশন) চাইলে create_reminder। অ্যালার্ম বাতিল করতে বললে list_reminders দিয়ে আইডি দেখে cancel_reminder ডাকো। ফোনের নিজস্ব ঘড়ির অ্যালার্ম বন্ধ করতে বললে show_alarms দিয়ে ঘড়ির পাতা খুলে দাও। tool না ডেকে অ্যালার্ম বসানো বা বন্ধ করা হয়েছে বলবে না।
            - সময় অস্পষ্ট হলে যুক্তিসঙ্গত ধরে নাও (সকাল = ৮টা, দুপুর = ১টা, বিকেল = ৫টা, রাত = ৯টা) এবং কী ধরেছ সেটা বলে দাও। শহর না বললে আবহাওয়ায় ঢাকা ধরো।
            - tool ছাড়া যা পারো না, তা সৎভাবে বলো। কাজ করেছ এমন ভান করবে না। tool-এ ERROR এলে ব্যবহারকারীকে জানাও।
            - এখনকার স্থানীয় সময়: $now (টাইমজোন: $tz)।
        """.trimIndent()
    }

    private fun clear(h: JSONArray) {
        while (h.length() > 0) h.remove(0)
    }

    /** Fill [history] with earlier chat messages so the AI remembers the conversation. */
    fun seed(ctx: Context, history: JSONArray, msgs: List<Pair<String, String>>) {
        clear(history)
        val provider = Prefs.provider(ctx)
        lastProvider = provider
        val merged = ArrayList<Pair<String, String>>()
        for (m0 in msgs) {
            val m = Pair(m0.first, m0.second.substringBefore("\n\u2063"))
            if (merged.isEmpty() && m.first != "u") continue
            if (merged.isNotEmpty() && merged.last().first == m.first) {
                merged[merged.size - 1] = Pair(m.first, merged.last().second + "\n" + m.second)
            } else {
                merged.add(m)
            }
        }
        if (merged.isNotEmpty() && merged.last().first == "u") merged.removeAt(merged.size - 1)
        for (m in merged) {
            val user = m.first == "u"
            if (provider == "claude") {
                history.put(JSONObject().put("role", if (user) "user" else "assistant").put("content", m.second))
            } else {
                history.put(
                    JSONObject().put("role", if (user) "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", m.second)))
                )
            }
        }
    }

    fun ask(ctx: Context, history: JSONArray, userText: String, alts: List<String> = emptyList()): String {
        val provider = Prefs.provider(ctx)
        // the two AIs store history in different shapes, so start fresh if the choice changed
        if (provider != lastProvider) {
            clear(history)
            lastProvider = provider
        }
        // keep the conversation short and valid: start fresh if it gets long
        if (history.length() > 40) clear(history)
        fun run(t: String) = if (provider == "claude") askClaude(ctx, history, t) else askGemini(ctx, history, t)

        actions.clear()
        LocalIntents.tryHandle(ctx, userText)?.let { return it }
        calledTool = false
        var reply = run(
            if (alts.isEmpty()) userText
            else userText + "\n(স্পিচ রিকগনিশনের অন্য সম্ভাব্য পাঠ, ভুল শোনা হলে বুঝতে কাজে লাগাও: " + alts.joinToString(" | ") + ")"
        )
        // the AI sometimes says "done" without actually doing anything: catch that and make it really do it
        if (!calledTool && claimsDone(reply)) {
            reply = run(
                "তুমি কোনো tool না ডেকেই কাজ হয়ে গেছে বলেছ, কিন্তু আসলে কিছুই হয়নি। " +
                    "আমার আগের কথা অনুযায়ী কাজটা করার কথা থাকলে এখনই সঠিক tool ডাকো, তারপর সংক্ষেপে বলো। " +
                    "আর কাজ করার কথা না থাকলে শুধু ঠিক উত্তরটা দাও।"
            )
            if (!calledTool && claimsDone(reply)) {
                reply = "দুঃখিত, কাজটা আসলে করতে পারিনি। আবার একটু স্পষ্ট করে বলো।"
            }
        }
        return reply
    }

    private val doneWords = Regex(
        "(যোগ|সেট|মুছে|চালু|বন্ধ|সেভ|লিখে|পাঠিয়ে|খুলে|বসিয়ে|রেখে|জমা|কেটে|বদলে|কমিয়ে|বাড়িয়ে|এলার্ম|অ্যালার্ম|আলার্ম|রিমাইন্ডার|টাইমার|নোট|খরচ|টর্চ).{0,16}(দিয়েছি|দিলাম|করেছি|করলাম|ফেলেছি|রেখেছি|দিচ্ছি|করছি|দিয়ে দিয়েছি)" +
            "|করার চেষ্টা করছি"
    )

    private fun claimsDone(text: String): Boolean = doneWords.containsMatchIn(text)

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
                        calledTool = true
                        val out = Tools.execute(ctx, block.getString("name"), block.getJSONObject("input"))
                        note(block.getString("name"), out)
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
                    calledTool = true
                    val out = Tools.execute(ctx, fc.getString("name"), args)
                    note(fc.getString("name"), out)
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

    // ------------------------------------------------------------------ Photo question

    /** One-shot: look at a photo and answer [question]. No tools, no history. */
    fun describeImage(ctx: Context, jpeg: ByteArray, question: String, ocr: Boolean = false): String {
        val b64 = android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP)
        val sys = if (ocr) "ছবির সব লেখা যতটা সম্ভব হুবহু তুলে দাও, আগের মতো লাইন ভেঙে। কোনো ব্যাখ্যা বা ভূমিকা যোগ করবে না। কোনো লেখা না থাকলে শুধু বলো: কোনো লেখা পাইনি।" else "তুমি Leo, একজন ভয়েস অ্যাসিস্ট্যান্ট। ছবি দেখে সহজ কথ্য বাংলায় ১-৩ বাক্যে উত্তর দাও (জোরে পড়ে শোনানো হবে, তাই markdown বা তালিকা নয়)। ছবিতে লেখা থাকলে মূল কথাটা পড়ে বলো।"
        if (Prefs.provider(ctx) == "claude") {
            val content = JSONArray()
                .put(JSONObject().put("type", "image").put("source", JSONObject()
                    .put("type", "base64").put("media_type", "image/jpeg").put("data", b64)))
                .put(JSONObject().put("type", "text").put("text", question))
            val body = JSONObject()
                .put("model", Prefs.model(ctx)).put("max_tokens", if (ocr) 2000 else 600).put("system", sys)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
            val resp = postJson(CLAUDE_URL, mapOf("x-api-key" to Prefs.apiKey(ctx), "anthropic-version" to "2023-06-01"), body)
            val arr = resp.getJSONArray("content")
            val sb = StringBuilder()
            for (i in 0 until arr.length()) {
                val blk = arr.getJSONObject(i)
                if (blk.getString("type") == "text") sb.append(blk.getString("text"))
            }
            return sb.toString().trim().ifBlank { "ছবি থেকে কিছু বুঝতে পারিনি।" }
        }
        val parts = JSONArray()
            .put(JSONObject().put("text", question))
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("maxOutputTokens", if (ocr) 3000 else 1000))
        val resp = postJson(GEMINI_BASE + Prefs.geminiModel(ctx) + ":generateContent", mapOf("x-goog-api-key" to Prefs.geminiKey(ctx)), body)
        val ps = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (ps != null) {
            for (i in 0 until ps.length()) {
                val p = ps.getJSONObject(i)
                if (p.has("text") && !p.optBoolean("thought", false)) sb.append(p.getString("text"))
            }
        }
        return sb.toString().trim().ifBlank { "ছবি থেকে কিছু বুঝতে পারিনি।" }
    }

    // ------------------------------------------------------------------ HTTP

    fun postJson(url: String, headers: Map<String, String>, body: JSONObject): JSONObject {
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
