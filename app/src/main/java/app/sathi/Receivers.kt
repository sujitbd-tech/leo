package app.sathi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        val title = intent.getStringExtra("title") ?: "রিমাইন্ডার"
        val rem = ReminderStore.all(context).firstOrNull { it.id == id }
        var rang = false
        if (rem != null && rem.ring) {
            try {
                context.startForegroundService(
                    Intent(context, AlarmService::class.java).putExtra("id", id).putExtra("title", title)
                )
                rang = true
            } catch (e: Exception) {
                // fall back to a normal notification below
            }
        }
        if (!rang) Notif.show(context, id, title, true)
        ReminderStore.fired(context, id)
    }
}

/** Android reports back here while installing an update. */
class InstallResultReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android needs one tap from the user to confirm
                val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(confirm)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            PackageInstaller.STATUS_FAILURE_ABORTED ->
                Toast.makeText(context, "আপডেট বাতিল করা হয়েছে", Toast.LENGTH_LONG).show()
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "অজানা সমস্যা"
                Toast.makeText(context, "আপডেট হয়নি: $msg", Toast.LENGTH_LONG).show()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ReminderStore.rescheduleAll(context)
            Morning.schedule(context)
        }
    }
}

/** Buttons on the reminder notification: "10 minutes later" and "done". */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        val title = intent.getStringExtra("title") ?: ""
        context.getSystemService(android.app.NotificationManager::class.java).cancel(id)
        when (intent.getStringExtra("act")) {
            "snooze" -> ReminderStore.add(context, title, System.currentTimeMillis() + 10 * 60_000L)
            "done" -> HabitStore.markDoneByRid(context, id)
        }
    }
}
