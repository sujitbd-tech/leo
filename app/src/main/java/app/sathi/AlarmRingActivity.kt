package app.sathi

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import java.time.LocalTime

/** Full-screen alarm shown over the lock screen with Stop and Snooze buttons. */
class AlarmRingActivity : Activity() {

    private val stopped = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val p = Ui.pal(this)
        Ui.styleWindow(this, p)
        val title = intent.getStringExtra("title") ?: "অ্যালার্ম"

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.background = Ui.screenBg(p)
        col.setPadding(Ui.dp(this, 28), Ui.dp(this, 90), Ui.dp(this, 28), Ui.dp(this, 48))

        col.addView(Ui.icon(this, R.drawable.ic_bell, p.accent, 72))
        val now = LocalTime.now()
        val h12 = if (now.hour % 12 == 0) 12 else now.hour % 12
        val time = Ui.tv(this, Ui.bn(String.format("%d:%02d", h12, now.minute)), 56f, p.text, true)
        time.gravity = Gravity.CENTER
        col.addView(time, Ui.lp(18, this))
        val per = Ui.tv(this, Ui.period(now.hour), 18f, p.muted)
        per.gravity = Gravity.CENTER
        col.addView(per)
        val ttl = Ui.tv(this, title, 24f, p.text, true)
        ttl.gravity = Gravity.CENTER
        col.addView(ttl, Ui.lp(28, this))

        val spacer = android.view.View(this)
        col.addView(spacer, LinearLayout.LayoutParams(0, 0, 1f))

        col.addView(Ui.primaryButton(this, p, "বন্ধ করো") {
            startService(Intent(this, AlarmService::class.java).setAction(AlarmService.STOP))
            finish()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 60)))
        val snooze = Ui.tv(this, "১০ মিনিট পরে", 17f, p.accent, true)
        snooze.gravity = Gravity.CENTER
        snooze.background = Ui.rounded(this, p.surface, 16f, p.border)
        snooze.setOnClickListener {
            startService(
                Intent(this, AlarmService::class.java).setAction(AlarmService.SNOOZE).putExtra("title", title)
            )
            finish()
        }
        col.addView(snooze, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 56)).also {
            it.topMargin = Ui.dp(this, 12)
        })
        setContentView(col)

        val f = IntentFilter(AlarmService.STOPPED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(stopped, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(stopped, f)
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(stopped)
        } catch (e: Exception) {
            // ignore
        }
        super.onDestroy()
    }
}
