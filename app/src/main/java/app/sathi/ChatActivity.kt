package app.sathi

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors

/** Text chat with Leo. Spoken messages from the voice screen show up here too. */
class ChatActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var p: Pal
    private lateinit var list: LinearLayout
    private lateinit var sv: ScrollView
    private lateinit var input: EditText
    private lateinit var actionBtn: FrameLayout
    private lateinit var actionIcon: ImageView
    private var thinking: TextView? = null
    private var busy = false
    private var known = -1
    private val history = JSONArray()
    private val executor = Executors.newSingleThreadExecutor()
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.pal(this)
        Ui.styleWindow(this, p)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.background = Ui.screenBg(p)

        // top bar
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(20), dp(16), dp(20), dp(8))
        bar.addView(Ui.roundIconButton(this, p, R.drawable.ic_back, "পেছনে") { finish() })
        val title = Ui.tv(this, "Leo চ্যাট", 22f, p.text, true)
        title.setPadding(dp(14), 0, 0, 0)
        bar.addView(title)
        val ver = try {
            "v" + packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) {
            ""
        }
        val verView = Ui.tv(this, ver, 12f, p.muted)
        verView.setPadding(dp(8), 0, 0, 0)
        bar.addView(verView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val clear = Ui.tv(this, "মুছো", 14f, p.errFg, true)
        clear.setPadding(dp(14), dp(8), dp(14), dp(8))
        clear.background = Ui.rounded(this, p.surface, 20f, p.border)
        clear.setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("পুরো চ্যাট মুছে ফেলবে?")
                .setPositiveButton("মুছো") { _, _ ->
                    ChatStore.clear(this)
                    Brain.seed(this, history, emptyList())
                    renderAll()
                }
                .setNegativeButton("থাক", null)
                .show()
        }
        bar.addView(clear)
        root.addView(bar)

        // messages
        sv = ScrollView(this)
        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(16), dp(8), dp(16), dp(8))
        sv.addView(list)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // input bar
        val inputBar = LinearLayout(this)
        inputBar.orientation = LinearLayout.HORIZONTAL
        inputBar.gravity = Gravity.CENTER_VERTICAL
        inputBar.setPadding(dp(12), dp(8), dp(12), dp(12))

        val cam = FrameLayout(this)
        cam.background = Ui.rounded(this, p.surface, 23f, p.border)
        cam.isClickable = true
        cam.contentDescription = "ছবি দেখে বলো"
        cam.addView(Ui.icon(this, R.drawable.ic_camera, p.accent, 22), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        cam.setOnClickListener { startActivity(Intent(this, AssistantActivity::class.java).putExtra("camera", true)) }
        inputBar.addView(cam, LinearLayout.LayoutParams(dp(46), dp(46)))

        input = EditText(this)
        input.hint = "Leo-কে লেখো…"
        input.setHintTextColor(p.muted)
        input.setTextColor(p.text)
        input.textSize = 16f
        input.maxLines = 4
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        input.setPadding(dp(16), dp(10), dp(16), dp(10))
        input.background = Ui.rounded(this, p.surface, 24f, p.border)
        val ilp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        ilp.leftMargin = dp(8)
        ilp.rightMargin = dp(8)
        inputBar.addView(input, ilp)

        actionBtn = FrameLayout(this)
        actionBtn.background = Ui.oval(p.accent)
        actionBtn.isClickable = true
        actionIcon = Ui.icon(this, R.drawable.ic_mic, p.onAccent, 22)
        actionBtn.addView(actionIcon, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        actionBtn.setOnClickListener {
            if (input.text.isNullOrBlank()) {
                startActivity(Intent(this, AssistantActivity::class.java))
            } else {
                send()
            }
        }
        inputBar.addView(actionBtn, LinearLayout.LayoutParams(dp(46), dp(46)))
        root.addView(inputBar)

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                actionIcon.setImageResource(if (s.isNullOrBlank()) R.drawable.ic_mic else R.drawable.ic_send)
                actionIcon.setColorFilter(p.onAccent, android.graphics.PorterDuff.Mode.SRC_IN)
            }
        })

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (Ui.pal(this).dark != p.dark) {
            recreate()
            return
        }
        if (known != ChatStore.count(this)) {
            renderAll()
            if (!busy) Brain.seed(this, history, ChatStore.recent(this, 6))
        }
    }

    private fun renderAll() {
        list.removeAllViews()
        val msgs = ChatStore.all(this)
        known = msgs.size
        if (msgs.isEmpty()) {
            val hint = Ui.tv(
                this,
                "Leo-কে লিখে বা মাইকে বলে কিছু জিজ্ঞেস করো।\nLeo-র উত্তরে ট্যাপ করলে পড়ে শোনাবে।",
                15f, p.muted
            )
            hint.gravity = Gravity.CENTER
            list.addView(hint, Ui.lp(80, this))
        }
        for (m in msgs) addBubble(m.role == "u", m.text.replace("\u2063", ""))
        scrollDown()
    }

    private fun addBubble(user: Boolean, text: String): TextView {
        val t = Ui.tv(this, text, 16f, if (user) p.onAccent else p.text)
        t.setPadding(dp(14), dp(10), dp(14), dp(10))
        t.maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        t.background = if (user) Ui.rounded(this, p.accent, 20f) else Ui.rounded(this, p.surface, 20f, p.border)
        if (!user) t.setOnClickListener { speak(text.substringBefore("\n⚙")) }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.gravity = if (user) Gravity.END else Gravity.START
        lp.topMargin = dp(8)
        list.addView(t, lp)
        return t
    }

    private fun scrollDown() {
        sv.post { sv.fullScroll(View.FOCUS_DOWN) }
    }

    private fun send() {
        val text = input.text.toString().trim()
        if (text.isEmpty() || busy) return
        if (Prefs.activeKey(this).isBlank()) {
            Toast.makeText(this, "আগে সেটিংসে API key বসাও।", Toast.LENGTH_SHORT).show()
            return
        }
        input.setText("")
        if (known == 0) list.removeAllViews()
        ChatStore.add(this, "u", text)
        known = ChatStore.count(this)
        addBubble(true, text)
        thinking = addBubble(false, "ভাবছি…")
        thinking?.setTextColor(p.muted)
        scrollDown()
        busy = true
        executor.execute {
            var reply = try {
                Brain.ask(this@ChatActivity, history, text)
            } catch (e: Exception) {
                friendly(e)
            }
            reply += Brain.footer()
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy = false
                thinking?.let { list.removeView(it) }
                thinking = null
                ChatStore.add(this@ChatActivity, "l", reply)
                known = ChatStore.count(this@ChatActivity)
                addBubble(false, reply.replace("\u2063", ""))
                scrollDown()
            }
        }
    }

    private fun friendly(e: Exception): String = when {
        e is Brain.ApiException && (e.code == 401 ||
            (e.code in 400..403 && (e.message ?: "").contains("API key", ignoreCase = true))) ->
            "API key ভুল। সেটিংসে ঠিক করে দাও।"
        e is Brain.ApiException && e.code == 429 -> "ফ্রি সীমা শেষ। একটু পরে আবার চেষ্টা করো।"
        e is Brain.ApiException && e.code == 404 -> "মডেলের নাম ঠিক নেই। সেটিংসে মডেল ঠিক করো।"
        e is Brain.ApiException -> "API সমস্যা (${e.code}): ${e.message}"
        e is IOException -> "ইন্টারনেটে সমস্যা হয়েছে।"
        else -> "সমস্যা: ${e.message ?: "অজানা"}"
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
    }

    private fun speak(text: String) {
        if (!ttsReady) return
        val loc = if (Extra.isLatin(text)) Locale.US else Locale("bn", "BD")
        val r = tts?.setLanguage(loc)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            Toast.makeText(this, "এই ভাষার ভয়েস নেই।", Toast.LENGTH_SHORT).show()
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "chat")
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        executor.shutdownNow()
        super.onDestroy()
    }
}
