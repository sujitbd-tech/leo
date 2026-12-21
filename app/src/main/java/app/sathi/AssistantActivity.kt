package app.sathi

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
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
    private lateinit var micBtn: Button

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
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            setStatus("মাইকের অনুমতি ছাড়া শুনতে পারব না।")
        }
    }

    // ---------- UI ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = FrameLayout(this)
        root.setOnClickListener { finish() }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(24))
            isClickable = true
            val r = dp(24).toFloat()
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }

        statusView = TextView(this).apply {
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#1B8A5A"))
            text = "শুরু হচ্ছে…"
        }
        youView = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.parseColor("#555555"))
            setPadding(0, dp(10), 0, 0)
        }
        replyView = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.parseColor("#111111"))
            setPadding(0, dp(10), 0, dp(10))
        }
        micBtn = Button(this).apply {
            text = "🎤  বলো"
            setOnClickListener { if (!busy) startFlow() }
        }

        card.addView(statusView)
        card.addView(youView)
        card.addView(replyView)
        card.addView(micBtn)

        root.addView(
            card,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
        setContentView(root)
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
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        youView.text = ""
        replyView.text = ""
        setStatus("শুনছি…")
        recognizer?.startListening(i)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            setStatus("বুঝছি…")
        }

        override fun onError(error: Int) {
            // a late error after we already have an answer must not cover the answer
            if (busy || gotResult) return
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
            val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = list?.firstOrNull()?.trim().orEmpty()
            if (text.isEmpty()) {
                setStatus("কিছু শুনতে পাইনি। 🎤 চেপে আবার বলো।")
                return
            }
            handle(text)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull().orEmpty()
            if (p.isNotEmpty()) youView.text = "তুমি: $p"
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    // ---------- Thinking & doing ----------

    private fun handle(text: String) {
        gotResult = true
        busy = true
        youView.text = "তুমি: $text"
        setStatus("ভাবছি…")
        executor.execute {
            val reply = try {
                Brain.ask(this@AssistantActivity, history, text)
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
