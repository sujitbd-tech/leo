package app.sathi

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

object ReminderStore {
    data class Reminder(val id: Int, val title: String, val timeMillis: Long, val repeat: String = "", val ring: Boolean = false)

    private fun sp(c: Context) = c.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun all(c: Context): List<Reminder> {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = ArrayList<Reminder>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Reminder(o.getInt("id"), o.getString("title"), o.getLong("time"), o.optString("repeat", ""), o.optBoolean("ring", false)))
        }
        return out.sortedBy { it.timeMillis }
    }

    private fun save(c: Context, list: List<Reminder>) {
        val arr = JSONArray()
        for (r in list) {
            arr.put(JSONObject().put("id", r.id).put("title", r.title).put("time", r.timeMillis).put("repeat", r.repeat).put("ring", r.ring))
        }
        sp(c).edit().putString("list", arr.toString()).apply()
    }

    private fun nextId(c: Context): Int {
        val n = sp(c).getInt("next", 1)
        sp(c).edit().putInt("next", n + 1).apply()
        return n
    }

    fun add(c: Context, title: String, timeMillis: Long, repeat: String = "", ring: Boolean = false): Reminder {
        val r = Reminder(nextId(c), title, timeMillis, repeat, ring)
        save(c, all(c) + r)
        schedule(c, r)
        return r
    }

    fun remove(c: Context, id: Int): Boolean {
        val list = all(c)
        val found = list.any { it.id == id }
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(c, id, ""))
        save(c, list.filter { it.id != id })
        return found
    }

    /** Called when a reminder fires: repeating ones move to their next time, others are removed. */
    fun fired(c: Context, id: Int) {
        val r = all(c).firstOrNull { it.id == id }
        if (r == null || r.repeat.isEmpty()) {
            remove(c, id)
            return
        }
        var next = r.timeMillis
        val zone = java.time.ZoneId.systemDefault()
        while (next <= System.currentTimeMillis()) {
            val z = java.time.Instant.ofEpochMilli(next).atZone(zone)
            next = when (r.repeat) {
                "weekly" -> z.plusDays(7)
                "monthly" -> z.plusMonths(1)
                else -> z.plusDays(1)
            }.toInstant().toEpochMilli()
        }
        val updated = r.copy(timeMillis = next)
        save(c, all(c).map { if (it.id == id) updated else it })
        schedule(c, updated)
    }

    private fun pending(c: Context, id: Int, title: String): PendingIntent {
        val i = Intent(c, ReminderReceiver::class.java)
            .putExtra("id", id)
            .putExtra("title", title)
        return PendingIntent.getBroadcast(
            c, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun schedule(c: Context, r: Reminder) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pending(c, r.id, r.title)
        // an "alarm clock" alarm is the most reliable kind: phones do not delay or kill it in battery saving
        val show = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(r.timeMillis, show), pi)
        } catch (e: Exception) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.timeMillis, pi)
        }
    }

    /** Reminders whose time has passed without ringing (phone killed the alarm): show them now. */
    fun catchUp(c: Context) {
        val now = System.currentTimeMillis()
        for (r in all(c)) {
            if (r.timeMillis <= now) {
                Notif.show(c, r.id, r.title, true)
                fired(c, r.id)
            }
        }
    }

    /** Called after phone reboot: alarms are lost on reboot, so set them again. */
    fun rescheduleAll(c: Context) {
        val now = System.currentTimeMillis()
        for (r in all(c)) {
            if (r.timeMillis > now) {
                schedule(c, r)
            } else {
                Notif.show(c, r.id, r.title, true)
                fired(c, r.id)
            }
        }
    }
}
