package app.sathi

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build

object Notif {
    private const val CHANNEL = "reminders"

    private fun ensureChannel(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            val ch = NotificationChannel(CHANNEL, "রিমাইন্ডার", NotificationManager.IMPORTANCE_HIGH)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attrs)
            ch.enableVibration(true)
            nm.createNotificationChannel(ch)
        }
    }

    fun show(c: Context, id: Int, title: String, actions: Boolean = false) {
        ensureChannel(c)
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val b = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("রিমাইন্ডার")
            .setContentText(title)
            .setStyle(Notification.BigTextStyle().bigText(title))
            .setAutoCancel(true)
            .setContentIntent(open)
        if (actions) {
            fun act(code: Int, what: String) = PendingIntent.getBroadcast(
                c, id * 10 + code,
                Intent(c, ReminderActionReceiver::class.java).putExtra("id", id).putExtra("title", title).putExtra("act", what),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            @Suppress("DEPRECATION")
            b.addAction(R.drawable.ic_bell, "১০ মিনিট পরে", act(1, "snooze"))
            @Suppress("DEPRECATION")
            b.addAction(R.drawable.ic_mic, "হয়ে গেছে", act(2, "done"))
        }
        val n = b.build()
        c.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    /** A summary notification; tapping it opens Leo, which reads the text aloud. */
    fun showBrief(c: Context, id: Int, title: String, text: String) {
        ensureChannel(c)
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            c, id, Intent(c, AssistantActivity::class.java).putExtra("speak", text),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        c.getSystemService(NotificationManager::class.java).notify(id, n)
    }
}
