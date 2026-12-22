package app.sathi

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import org.json.JSONArray
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Daily morning summary: wakes up at the chosen time, asks the AI for a short Bangla briefing, posts it. */
object Morning {
    private const val CODE = 9001

    private fun pending(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, CODE, Intent(c, MorningReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun schedule(c: Context) {
        val t = Extra.morning(c)
        if (t.isBlank()) return
        var dt = LocalDateTime.of(LocalDate.now(), LocalTime.parse(t))
        if (!dt.isAfter(LocalDateTime.now().plusMinutes(1))) dt = dt.plusDays(1)
        val at = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pending(c))
        } catch (e: Exception) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c))
        }
    }

    fun cancel(c: Context) {
        (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c))
    }
}

class MorningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Morning.schedule(context) // set tomorrow's first, so a failure today does not stop it
        val pr = goAsync()
        Thread {
            try {
                val text = try {
                    Brain.ask(
                        context, JSONArray(),
                        "সুপ্রভাত। আমার আজকের সকালের সারাংশ দাও: আবহাওয়া (শহর ঢাকা), আজকের রিমাইন্ডার, ক্যালেন্ডার, কেনাকাটার তালিকা। ৩-৪ বাক্যে বলো।"
                    )
                } catch (e: Exception) {
                    "সুপ্রভাত! আজকের সারাংশ আনতে পারিনি, Leo খুলে দেখো।"
                }
                Notif.showBrief(context, 9001, "সুপ্রভাত", text)
            } finally {
                pr.finish()
            }
        }.start()
    }
}

/** Receives the "LEO FIND <pin>" SMS and rings loudly so a lost phone can be found. */
class FindPhoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val pin = Extra.pin(context)
        if (pin.isEmpty()) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val body = msgs.joinToString("") { it.messageBody ?: "" }.trim()
        if (!body.equals("LEO FIND $pin", ignoreCase = true)) return

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        val tone = RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            tone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        }
        if (android.os.Build.VERSION.SDK_INT >= 28) tone.isLooping = true
        tone.play()
        Notif.show(context, 9002, "Leo ফোন খুঁজছে: এখানে আছি!")
        Handler(Looper.getMainLooper()).postDelayed({ tone.stop() }, 60_000)
    }
}
