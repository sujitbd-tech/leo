package app.sathi

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors

/** The pop-up voice screen: listen -> think -> do -> speak. */
class AssistantActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var statusView: TextView
    private lateinit var youView: TextView
    private lateinit var replyView: TextView
    private lateinit var actionBtn: FrameLayout
    private lateinit var actionIcon: ImageView
    private lateinit var p: Pal
    private var wave: WaveView? = null
    private var listening = false

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var voiceMissing = false
    private var busy = false
    private var gotResult = false
    private var retries = 0
    private val handler = Handler(Looper.getMainLooper())

    private val history = JSONArray()
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        tts = TextToSpeech(this, this)
        startFlow()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!busy) startFlow()
    }

    private fun startFlow() {
        retries = 0
        if (Prefs.activeKey(this).isBlank()) {
            setStatus("আগে Leo অ্যাপ খুলে API key বসাও।")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        } else {
            startListening()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 1) {
            // contacts / calendar permission asked by a tool: wait for the user to repeat the request
            setStatus(if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) "অনুমতি পেয়েছি। আবার বলো।" else "অনুমতি ছাড়া এটা পারব না।")
            return
        }
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            setStatus("মাইকের অনুমতি ছাড়া শুনতে পারব না।")
        }
    }

    // ---------- UI ----------

    private fun dp(v: Int) = Ui.dp(this, v)

    private fun buildUi() {
        p = Ui.pal(this)
        val root = FrameLayout(this)

        statusView = Ui.tv(this, "শুরু হচ্ছে…", if (p.dark) 18f else 20f, p.accent, true)
        youView = Ui.tv(this, "", if (p.dark) 26f else 16f, if (p.dark) p.text else p.muted, p.dark)
        replyView = Ui.tv(this, "", 18f, p.text)

        actionBtn = FrameLayout(this)
        actionBtn.isClickable = true
        actionBtn.isFocusable = true
        actionIcon = Ui.icon(this, R.drawable.ic_mic, p.onAccent, 26)
        actionBtn.addView(actionIcon, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
        actionBtn.background = Ui.oval(p.accent)
        actionBtn.setOnClickListener {
            if (listening) {
                recognizer?.stopListening()
            } else if (!busy) {
                startFlow()
            }
        }

        if (!p.dark) {
            // light: white bottom sheet over the dimmed screen
            root.setOnClickListener { finish() }
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(20), dp(10), dp(20), dp(24))
            card.isClickable = true
            val r = dp(28).toFloat()
            card.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(p.sheet)
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            val handle = android.view.View(this)
            handle.background = Ui.rounded(this, p.border, 3f)
            val hlp = LinearLayout.LayoutParams(dp(40), dp(5))
            hlp.gravity = Gravity.CENTER_HORIZONTAL
            card.addView(handle, hlp)

            statusView.gravity = Gravity.CENTER
            card.addView(statusView, Ui.lp(14, this))

            wave = WaveView(this, p.accent)
            card.addView(wave, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)).also { it.topMargin = dp(10) })

            val box = Ui.card(this, p)
            box.background = Ui.rounded(this, p.field, 18f, p.border)
            box.addView(youView)
            box.addView(replyView)
            card.addView(box, Ui.lp(12, this))

            val alp = LinearLayout.LayoutParams(dp(64), dp(64))
            alp.gravity = Gravity.CENTER_HORIZONTAL
            alp.topMargin = dp(16)
            card.addView(actionBtn, alp)

            root.addView(
                card,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                )
            )
        } else {
            // dark: full screen with the glowing orb
            Ui.styleWindow(this, p)
            root.background = Ui.screenBg(p)
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.gravity = Gravity.CENTER_HORIZONTAL
            col.setPadding(dp(24), dp(56), dp(24), dp(40))

            statusView.gravity = Gravity.CENTER
            col.addView(statusView)

            val orb = MicView(this, true, p.accent)
            col.addView(orb, LinearLayout.LayoutParams(dp(240), dp(240)).also {
                it.gravity = Gravity.CENTER_HORIZONTAL
                it.topMargin = dp(20)
            })

            youView.gravity = Gravity.CENTER
            col.addView(youView, Ui.lp(20, this))
            replyView.gravity = Gravity.CENTER
            replyView.setTextColor(p.muted)
            col.addView(replyView, Ui.lp(12, this))

            val spacer = android.view.View(this)
            col.addView(spacer, LinearLayout.LayoutParams(0, 0, 1f))

            val alp = LinearLayout.LayoutParams(dp(68), dp(68))
            alp.gravity = Gravity.CENTER_HORIZONTAL
            col.addView(actionBtn, alp)

            root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        setContentView(root)
        setListening(false)
    }

    private fun setListening(on: Boolean) {
        listening = on
        runOnUiThread {
            actionIcon.setImageResource(if (on) R.drawable.ic_stop else R.drawable.ic_mic)
            actionIcon.setColorFilter(p.onAccent, android.graphics.PorterDuff.Mode.SRC_IN)
            wave?.visibility = if (on) android.view.View.VISIBLE else android.view.View.INVISIBLE
        }
    }

    private fun setStatus(s: String) {
        runOnUiThread { statusView.text = s }
    }

    // ---------- Listening ----------

    private fun startListening() {
        if (busy) return
        gotResult = false
        tts?.stop()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("এই ফোনে speech recognition নেই। Google app আপডেট করো।")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(listener)
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Prefs.lang(this))
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        youView.text = ""
        replyView.text = ""
        setStatus("শুনছি…")
        setListening(true)
        recognizer?.startListening(i)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            setListening(false)
            setStatus("বুঝছি…")
        }

        override fun onError(error: Int) {
            // a late error after we already have an answer must not cover the answer
            if (busy || gotResult) return
            setListening(false)
            // "service disconnected" (11), client (5), busy (8): just try again quietly
            val retryable = error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
                error == SpeechRecognizer.ERROR_CLIENT ||
                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
            if (retryable && retries < 2) {
                retries++
                setStatus("আবার শুনছি…")
                handler.postDelayed({
                    if (!isDestroyed && !busy && !gotResult) startListening()
                }, 600)
                return
            }
            val msg = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "কিছু শুনতে পাইনি। 🎤 চেপে আবার বলো।"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "মাইকের অনুমতি দাও।"
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ইন্টারনেটে সমস্যা (শোনার সময়)।"
                else -> "শুনতে সমস্যা হয়েছে (কোড $error)। আবার চেষ্টা করো।"
            }
            setStatus(msg)
        }

        override fun onResults(results: Bundle?) {
            setListening(false)
            val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = list?.firstOrNull()?.trim().orEmpty()
            if (text.isEmpty()) {
                setStatus("কিছু শুনতে পাইনি। 🎤 চেপে আবার বলো।")
                return
            }
            handle(text, list.orEmpty().drop(1).map { it.trim() }.filter { it.isNotEmpty() && it != text }.distinct())
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull().orEmpty()
            if (p.isNotEmpty()) youView.text = "\u201C$p\u201D"
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    // ---------- Thinking & doing ----------

    private fun handle(text: String, alts: List<String> = emptyList()) {
        gotResult = true
        busy = true
        youView.text = "\u201C$text\u201D"
        setStatus("ভাবছি…")
        executor.execute {
            val reply = try {
                Brain.ask(
                    this@AssistantActivity, history,
                    if (alts.isEmpty()) text else text + "\n(স্পিচ রিকগনিশনের অন্য সম্ভাব্য পাঠ, ভুল শোনা হলে বুঝতে কাজে লাগাও: " + alts.joinToString(" | ") + ")"
                )
            } catch (e: Exception) {
                friendly(e)
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy = false
                setStatus("Leo")
                replyView.text = reply
                speak(reply)
            }
        }
    }

    private fun friendly(e: Exception): String = when {
        e is Brain.ApiException && (e.code == 401 ||
            (e.code in 400..403 && (e.message ?: "").contains("API key", ignoreCase = true))) ->
            "API key ভুল। Leo অ্যাপের সেটিংসে ঠিক করে দাও।"
        e is Brain.ApiException && e.code == 429 ->
            "আজকের বা এই মিনিটের ফ্রি সীমা শেষ। একটু পরে আবার চেষ্টা করো।"
        e is Brain.ApiException && e.code == 404 ->
            "মডেলের নাম ঠিক নেই। Leo অ্যাপের সেটিংসে মডেল ঠিক করো।"
        e is Brain.ApiException -> "API সমস্যা (${e.code}): ${e.message}"
        e is IOException -> "ইন্টারনেটে সমস্যা হয়েছে।"
        else -> "সমস্যা: ${e.message ?: "অজানা"}"
    }

    // ---------- Speaking ----------

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val loc = if (Prefs.lang(this).startsWith("en")) Locale.US else Locale("bn", "BD")
        val r = tts?.setLanguage(loc)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            voiceMissing = true
        }
        ttsReady = true
    }

    private fun speak(text: String) {
        if (!ttsReady) return
        if (voiceMissing) {
            setStatus("বাংলা ভয়েস নেই: ফোনের Settings > Text-to-speech এ Google এর বাংলা ভয়েস নামাও।")
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        executor.shutdownNow()
        super.onDestroy()
    }
}
