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
    private lateinit var camBtn: FrameLayout
    private var pendingSpeak: String? = null
    private var listening = false

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var voiceMissing = false
    private var diaryMode = false
    private var stopDiary = false
    private var ocrMode = false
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
        Brain.seed(this, history, ChatStore.recent(this, 12))
        if (!handleExtras(intent)) startFlow()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!handleExtras(intent) && !busy) startFlow()
    }

    /** Special ways the screen can be opened: photo, diary, or a text to read aloud. */
    private fun handleExtras(i: Intent): Boolean {
        ocrMode = i.getBooleanExtra("ocr", false)
        if (i.getBooleanExtra("camera", false)) {
            setStatus("Leo")
            takePhoto()
            return true
        }
        if (i.getBooleanExtra("diary", false)) {
            startDiary()
            return true
        }
        val sp = i.getStringExtra("speak")
        if (sp != null) {
            pendingSpeak = sp
            if (ttsReady) playPending() else setStatus("Leo")
            return true
        }
        return false
    }

    private fun startDiary() {
        diaryMode = true
        stopDiary = false
        retries = 0
        youView.text = ""
        replyView.text = ""
        setStatus("ডায়েরি: বলতে থাকো…")
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        } else {
            startListening()
        }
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
            if (diaryMode) {
                stopDiary = true
                if (listening) {
                    recognizer?.stopListening()
                } else {
                    diaryMode = false
                    setStatus("ডায়েরি সেভ হয়েছে ✅")
                }
            } else if (listening) {
                recognizer?.stopListening()
            } else if (!busy) {
                startFlow()
            }
        }

        camBtn = FrameLayout(this)
        camBtn.isClickable = true
        camBtn.isFocusable = true
        camBtn.contentDescription = "ছবি দেখে বলো"
        camBtn.background = Ui.rounded(this, p.surface, 26f, p.border)
        camBtn.addView(Ui.icon(this, R.drawable.ic_camera, p.accent, 24), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        camBtn.setOnClickListener { if (!busy) takePhoto() }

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

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER
            row.addView(camBtn, LinearLayout.LayoutParams(dp(52), dp(52)).also { it.rightMargin = dp(22) })
            row.addView(actionBtn, LinearLayout.LayoutParams(dp(64), dp(64)))
            card.addView(row, Ui.lp(16, this))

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

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER
            row.addView(camBtn, LinearLayout.LayoutParams(dp(52), dp(52)).also { it.rightMargin = dp(22) })
            row.addView(actionBtn, LinearLayout.LayoutParams(dp(68), dp(68)))
            col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.gravity = Gravity.CENTER_HORIZONTAL
            })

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
        if (diaryMode) {
            i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
            i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
        }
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
            if (diaryMode) {
                if (stopDiary) {
                    diaryMode = false
                    setStatus("ডায়েরি সেভ হয়েছে ✅")
                    return
                }
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED || error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                ) {
                    handler.postDelayed({ if (!isDestroyed && diaryMode && !stopDiary) startListening() }, 600)
                    return
                }
            }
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
            if (diaryMode) {
                if (text.isNotEmpty()) {
                    DiaryStore.addToday(this@AssistantActivity, text)
                    youView.text = "\u201C$text\u201D"
                }
                if (stopDiary) {
                    diaryMode = false
                    setStatus("ডায়েরি সেভ হয়েছে ✅")
                } else {
                    setStatus("লেখা হলো। বলতে থাকো, শেষে ⏹ চাপো")
                    handler.postDelayed({ if (!isDestroyed && diaryMode && !stopDiary) startListening() }, 400)
                }
                return
            }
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
        ChatStore.add(this, "u", text)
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
                ChatStore.add(this@AssistantActivity, "l", reply)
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
        ttsReady = true
        playPending()
    }

    private fun playPending() {
        val t = pendingSpeak ?: return
        pendingSpeak = null
        youView.text = ""
        replyView.text = t
        speak(t)
    }

    private fun speak(text: String) {
        if (!ttsReady) return
        val latin = Extra.isLatin(text)
        val loc = if (latin || Prefs.lang(this).startsWith("en")) Locale.US else Locale("bn", "BD")
        val r = tts?.setLanguage(loc)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            setStatus("এই ভাষার ভয়েস নেই: ফোনের Settings > Text-to-speech এ Google এর ভয়েস নামাও।")
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    // ---------- Photo ----------

    private fun takePhoto() {
        if (Prefs.activeKey(this).isBlank()) {
            setStatus("আগে Leo অ্যাপ খুলে API key বসাও।")
            return
        }
        recognizer?.cancel()
        setListening(false)
        tts?.stop()
        PhotoProvider.file(this).delete()
        val i = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
            .putExtra(android.provider.MediaStore.EXTRA_OUTPUT, PhotoProvider.URI)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri("", PhotoProvider.URI)
        try {
            startActivityForResult(i, 2)
        } catch (e: Exception) {
            setStatus("ক্যামেরা অ্যাপ খুলতে পারিনি।")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 2) return
        val f = PhotoProvider.file(this)
        if (resultCode != RESULT_OK || !f.exists() || f.length() == 0L) {
            setStatus("ছবি তোলা হয়নি।")
            return
        }
        busy = true
        youView.text = ""
        replyView.text = ""
        ChatStore.add(this, "u", "📷 (ছবি পাঠালাম)")
        setStatus("ছবি দেখছি…")
        executor.execute {
            val reply = try {
                val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(f.path, opts)
                var sample = 1
                while (maxOf(opts.outWidth, opts.outHeight) / sample > 1400) sample *= 2
                val bmp = android.graphics.BitmapFactory.decodeFile(
                    f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                ) ?: throw IOException("ছবি পড়া যায়নি")
                val bos = java.io.ByteArrayOutputStream()
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, bos)
                if (ocrMode) {
                    val txt = Brain.describeImage(this@AssistantActivity, bos.toByteArray(), "ছবির সব লেখা তুলে দাও।", true)
                    if (txt.contains("কোনো লেখা পাইনি")) {
                        txt
                    } else {
                        NoteStore.add(this@AssistantActivity, txt)
                        "নোটে সেভ করেছি:\n" + txt
                    }
                } else {
                    Brain.describeImage(this@AssistantActivity, bos.toByteArray(), "এই ছবিতে কী আছে? লেখা থাকলে পড়ে বলো।")
                }
            } catch (e: Exception) {
                friendly(e)
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                busy = false
                ocrMode = false
                setStatus("Leo")
                replyView.text = reply
                ChatStore.add(this@AssistantActivity, "l", reply)
                speak(if (reply.length > 300) reply.take(300) else reply)
            }
        }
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
