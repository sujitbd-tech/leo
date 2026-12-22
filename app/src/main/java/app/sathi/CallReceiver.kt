package app.sathi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** Says who is calling, and (in driving mode) texts back people whose call was missed. */
class CallReceiver : BroadcastReceiver() {
    companion object {
        private var lastState = TelephonyManager.EXTRA_STATE_IDLE
        private var ringingNumber: String? = null
        private var answered = false
        private var announced: String? = null
        private val replied = HashMap<String, Long>()
    }

    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                if (lastState != TelephonyManager.EXTRA_STATE_RINGING) answered = false
                if (!number.isNullOrEmpty()) {
                    ringingNumber = number
                    if (Extra.announce(context) && announced != number) {
                        announced = number
                        announce(context, number)
                    }
                }
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> answered = true
            TelephonyManager.EXTRA_STATE_IDLE -> {
                val n = ringingNumber
                if (lastState == TelephonyManager.EXTRA_STATE_RINGING && !answered && n != null) autoReply(context, n)
                ringingNumber = null
                announced = null
            }
        }
        lastState = state
    }

    private fun lookup(ctx: Context, number: String): String? {
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun announce(context: Context, number: String) {
        val pr = goAsync()
        val app = context.applicationContext
        val name = lookup(app, number) ?: "অচেনা নম্বর"
        val finished = AtomicBoolean(false)
        var tts: TextToSpeech? = null
        fun done() {
            if (finished.compareAndSet(false, true)) {
                try {
                    tts?.shutdown()
                } catch (e: Exception) {
                    // ignore
                }
                pr.finish()
            }
        }
        tts = TextToSpeech(app) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale("bn", "BD")
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) = done()
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = done()
                })
                tts?.speak("$name ফোন করছে", TextToSpeech.QUEUE_FLUSH, null, "call")
            } else {
                done()
            }
        }
        Handler(Looper.getMainLooper()).postDelayed({ done() }, 8000)
    }

    @Suppress("DEPRECATION")
    private fun autoReply(context: Context, number: String) {
        if (!Extra.driving(context)) return
        val msg = Extra.autoReply(context)
        if (msg.isEmpty()) return
        val now = System.currentTimeMillis()
        val last = replied[number] ?: 0L
        if (now - last < 30 * 60_000L) return
        try {
            SmsManager.getDefault().sendTextMessage(number, null, msg, null, null)
            replied[number] = now
        } catch (e: Exception) {
            // no permission or no SIM: nothing to do
        }
    }
}
