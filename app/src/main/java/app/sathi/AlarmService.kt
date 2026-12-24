package app.sathi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator

/** Rings an alarm loudly until stopped (or two minutes), even with the screen off. */
class AlarmService : Service() {
    companion object {
        const val STOP = "app.sathi.ALARM_STOP"
        const val SNOOZE = "app.sathi.ALARM_SNOOZE"
        const val STOPPED = "app.sathi.ALARM_STOPPED"
        private const val CH = "alarm_ring"
    }

    private var player: MediaPlayer? = null
    private var vib: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private var title = "অ্যালার্ম"
    private var startedAt = 0L
    private var powerReceiver: android.content.BroadcastReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val t = intent?.getStringExtra("title")
        if (!t.isNullOrBlank()) title = t
        when (intent?.action) {
            STOP -> {
                stopAll()
                return START_NOT_STICKY
            }
            SNOOZE -> {
                ReminderStore.add(this, title, System.currentTimeMillis() + 10 * 60_000L, "", true)
                stopAll()
                return START_NOT_STICKY
            }
        }
        val id = intent?.getIntExtra("id", 1) ?: 1
        startRinging(id)
        return START_NOT_STICKY
    }

    private fun action(code: Int, act: String): PendingIntent = PendingIntent.getService(
        this, code, Intent(this, AlarmService::class.java).setAction(act).putExtra("title", title),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun startRinging(id: Int) {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CH) == null) {
            val ch = NotificationChannel(CH, "অ্যালার্ম", NotificationManager.IMPORTANCE_HIGH)
            ch.setSound(null, null)
            nm.createNotificationChannel(ch)
        }
        val full = PendingIntent.getActivity(
            this, 7, Intent(this, AlarmRingActivity::class.java).putExtra("title", title),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        @Suppress("DEPRECATION")
        val n = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle("⏰ $title")
            .setContentText("বন্ধ করতে ট্যাপ করো")
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(full)
            .setFullScreenIntent(full, true)
            .addAction(R.drawable.ic_stop, "বন্ধ করো", action(1, STOP))
            .addAction(R.drawable.ic_bell, "১০ মিনিট পরে", action(2, SNOOZE))
            .build()
        val nid = 100000 + id
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(nid, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(nid, n)
        }

        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            if (am.getStreamVolume(AudioManager.STREAM_ALARM) < max * 0.7) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, (max * 0.8).toInt(), 0)
            }
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            mp.setDataSource(this, uri)
            mp.isLooping = true
            mp.prepare()
            mp.start()
            player = mp
        } catch (e: Exception) {
            // no sound possible: the full-screen alarm and vibration still work
        }
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0))
            vib = v
        } catch (e: Exception) {
            // ignore
        }
        handler.postDelayed({ stopAll() }, 120_000)
        startedAt = System.currentTimeMillis()
        if (powerReceiver == null) {
            val rc = object : android.content.BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val dt = System.currentTimeMillis() - startedAt
                    // power button: screen goes off while ringing, or comes on after the alarm began in the dark
                    if (intent.action == Intent.ACTION_SCREEN_OFF && dt > 1500) stopAll()
                    else if (intent.action == Intent.ACTION_SCREEN_ON && dt > 5000) stopAll()
                }
            }
            val f = android.content.IntentFilter(Intent.ACTION_SCREEN_OFF)
            f.addAction(Intent.ACTION_SCREEN_ON)
            registerReceiver(rc, f)
            powerReceiver = rc
        }
    }

    private fun stopAll() {
        handler.removeCallbacksAndMessages(null)
        try {
            powerReceiver?.let { unregisterReceiver(it) }
        } catch (e: Exception) {
            // ignore
        }
        powerReceiver = null
        try {
            player?.stop()
        } catch (e: Exception) {
            // ignore
        }
        player?.release()
        player = null
        vib?.cancel()
        sendBroadcast(Intent(STOPPED).setPackage(packageName))
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        vib?.cancel()
        super.onDestroy()
    }
}
