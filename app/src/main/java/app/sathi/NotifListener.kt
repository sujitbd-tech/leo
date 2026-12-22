package app.sathi

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Reads incoming messages aloud in driving mode, and lists current notifications on request. */
class NotifListener : NotificationListenerService(), TextToSpeech.OnInitListener {
    companion object {
        @Volatile
        var instance: NotifListener? = null
    }

    private var tts: TextToSpeech? = null
    private var ready = false

    override fun onListenerConnected() {
        instance = this
        if (tts == null) tts = TextToSpeech(this, this)
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
    }

    override fun onDestroy() {
        instance = null
        tts?.shutdown()
        super.onDestroy()
    }

    private fun line(sbn: StatusBarNotification): String? {
        val n = sbn.notification
        val e = n.extras
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = e.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return null
        return if (text.isEmpty()) title else "$title: $text"
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!Extra.driving(this) || !ready) return
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if (n.category != Notification.CATEGORY_MESSAGE && n.category != Notification.CATEGORY_EMAIL) return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val l = line(sbn) ?: return
        val t = tts ?: return
        t.language = if (Extra.isLatin(l)) Locale.US else Locale("bn", "BD")
        t.speak("নতুন মেসেজ। $l", TextToSpeech.QUEUE_ADD, null, "notif")
    }

    fun recent(): List<String> {
        val out = ArrayList<String>()
        val all = try {
            activeNotifications
        } catch (e: Exception) {
            return out
        }
        for (s in all) {
            if (s.packageName == packageName || !s.isClearable) continue
            val l = line(s) ?: continue
            val label = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(s.packageName, 0)).toString()
            } catch (e: Exception) {
                s.packageName
            }
            out.add("$label - $l")
            if (out.size >= 6) break
        }
        return out
    }
}
