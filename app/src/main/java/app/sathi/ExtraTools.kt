package app.sathi

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Habits, debts, budget, news, e-mail, volume, brightness, driving mode, find-my-phone, morning summary. */
object ExtraTools {
    private fun str(d: String) = JSONObject().put("type", "string").put("description", d)
    private fun num(d: String) = JSONObject().put("type", "integer").put("description", d)
    private fun dbl(d: String) = JSONObject().put("type", "number").put("description", d)
    private fun bool(d: String) = JSONObject().put("type", "boolean").put("description", d)

    private fun tool(name: String, desc: String, props: JSONObject, required: List<String>) =
        JSONObject().put("name", name).put("description", desc)
            .put("input_schema", JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(required)))

    fun definitions(): JSONArray = JSONArray()
        .put(tool("habit_add", "Add a daily habit or medicine to track. If a time is given, also set a daily reminder at that time.",
            JSONObject().put("name", str("Habit or medicine name.")).put("time", str("Optional daily time HH:mm (24-hour).")),
            listOf("name")))
        .put(tool("habit_done", "Mark a habit or medicine as done today.",
            JSONObject().put("name", str("Habit name or part of it.")), listOf("name")))
        .put(tool("habit_list", "List habits and whether each is done today.", JSONObject(), listOf()))
        .put(tool("habit_remove", "Delete a habit and its daily reminder.",
            JSONObject().put("name", str("Habit name or part of it.")), listOf("name")))
        .put(tool("set_morning_summary", "Every morning at a time, Leo prepares a spoken summary (weather, reminders, calendar, shopping). Use time \"off\" to stop.",
            JSONObject().put("time", str("HH:mm 24-hour, or \"off\".")), listOf("time")))
        .put(tool("set_budget", "Set the monthly spending budget in taka.",
            JSONObject().put("amount", dbl("Budget in taka.")), listOf("amount")))
        .put(tool("debt_add", "Record money lent or borrowed.",
            JSONObject().put("person", str("Other person's name."))
                .put("amount", dbl("Amount in taka."))
                .put("direction", str("\"gave\" if the user gave/lent money to them, \"took\" if the user borrowed from them.")),
            listOf("person", "amount", "direction")))
        .put(tool("debt_list", "List unsettled debts with ids.", JSONObject(), listOf()))
        .put(tool("debt_settle", "Mark a debt as settled/paid back by id.",
            JSONObject().put("id", num("Debt id.")), listOf("id")))
        .put(tool("get_news", "Fetch current news headlines (Bangla). Also use it for cricket scores with the query \"cricket score\".",
            JSONObject().put("query", str("Topic to search, or empty for top news.")), listOf("query")))
        .put(tool("draft_email", "Open the e-mail app with a prefilled message (the user presses send).",
            JSONObject().put("to", str("E-mail address, or empty.")).put("subject", str("Subject.")).put("body", str("Message body.")),
            listOf("subject", "body")))
        .put(tool("set_volume", "Set a volume level.",
            JSONObject().put("kind", str("media, ring or alarm.")).put("percent", num("0-100.")),
            listOf("kind", "percent")))
        .put(tool("ringer_mode", "Set the phone's ringer mode.",
            JSONObject().put("mode", str("normal, vibrate or silent.")), listOf("mode")))
        .put(tool("set_brightness", "Set screen brightness.",
            JSONObject().put("percent", num("1-100.")), listOf("percent")))
        .put(tool("driving_mode", "When on, Leo reads incoming chat/SMS notifications aloud.",
            JSONObject().put("on", bool("true or false.")), listOf("on")))
        .put(tool("read_notifications", "Read out the notifications currently on the phone.", JSONObject(), listOf()))
        .also { a ->
            val x = ExtraTools2.definitions()
            for (k in 0 until x.length()) a.put(x.get(k))
        }
        .put(tool("set_find_phone_pin", "Set a PIN so that an SMS 'LEO FIND <pin>' sent to this phone makes it ring loudly for a minute.",
            JSONObject().put("pin", str("Digits only, 4-8 long.")), listOf("pin")))

    fun execute(ctx: Context, name: String, i: JSONObject): String? = when (name) {
        "habit_add" -> habitAdd(ctx, i)
        "habit_done" -> HabitStore.markDone(ctx, i.getString("name"))?.let { "OK: $it marked done today" }
            ?: "ERROR: no habit like that"
        "habit_list" -> {
            val l = HabitStore.all(ctx)
            if (l.isEmpty()) "No habits." else l.joinToString("\n") { it.name + if (HabitStore.isDone(it)) " - done today" else " - not done yet" }
        }
        "habit_remove" -> HabitStore.remove(ctx, i.getString("name"))?.let { "OK: $it removed" } ?: "ERROR: no habit like that"
        "set_morning_summary" -> morning(ctx, i.getString("time"))
        "set_budget" -> {
            Extra.setBudget(ctx, LocalIntents.dbl(i, "amount"))
            "OK: monthly budget set"
        }
        "debt_add" -> {
            val gave = i.getString("direction").lowercase().startsWith("g")
            val id = DebtStore.add(ctx, i.getString("person"), LocalIntents.dbl(i, "amount"), gave)
            "OK: debt #$id recorded"
        }
        "debt_list" -> {
            val l = DebtStore.all(ctx).filter { !it.settled }
            if (l.isEmpty()) "No unsettled debts." else l.joinToString("\n") {
                "id=${it.id} | " + (if (it.gave) "user gave ${it.person}" else "user owes ${it.person}") + " ${it.amount} taka"
            }
        }
        "debt_settle" -> if (DebtStore.settle(ctx, i.getInt("id"))) "OK: settled" else "ERROR: no debt with that id"
        "get_news" -> news(i.optString("query", ""))
        "draft_email" -> email(ctx, i)
        "set_volume" -> volume(ctx, i.getString("kind"), i.getInt("percent"))
        "ringer_mode" -> ringer(ctx, i.getString("mode"))
        "set_brightness" -> brightness(ctx, i.getInt("percent"))
        "driving_mode" -> driving(ctx, i.getBoolean("on"))
        "read_notifications" -> readNotifications(ctx)
        "set_find_phone_pin" -> findPin(ctx, i.getString("pin"))
        else -> ExtraTools2.execute(ctx, name, i)
    }

    private fun nextTime(hhmm: String): Long {
        val t = LocalTime.parse(hhmm.trim().padStart(5, '0'))
        var dt = LocalDateTime.of(LocalDate.now(), t)
        if (!dt.isAfter(LocalDateTime.now())) dt = dt.plusDays(1)
        return dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun habitAdd(ctx: Context, i: JSONObject): String {
        val name = i.getString("name")
        val time = i.optString("time", "")
        var rid = 0
        if (time.isNotBlank()) {
            rid = ReminderStore.add(ctx, name, nextTime(time), "daily").id
        }
        HabitStore.add(ctx, name, rid)
        return "OK: habit added" + if (rid != 0) " with a daily reminder at $time" else ""
    }

    private fun morning(ctx: Context, time: String): String {
        if (time.trim().lowercase() == "off") {
            Extra.setMorning(ctx, "")
            Morning.cancel(ctx)
            return "OK: morning summary turned off"
        }
        LocalTime.parse(time.trim().padStart(5, '0'))
        Extra.setMorning(ctx, time.trim().padStart(5, '0'))
        Morning.schedule(ctx)
        return "OK: morning summary every day at $time"
    }

    private fun unescape(s: String): String = s
        .replace("<![CDATA[", "").replace("]]>", "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").trim()

    private fun news(query: String): String {
        val base = if (query.isBlank()) "https://news.google.com/rss?" else "https://news.google.com/rss/search?q=" + MoreTools.enc(query) + "&"
        val url = base + "hl=bn&gl=BD&ceid=BD:bn"
        val c = URL(url).openConnection() as HttpURLConnection
        val xml = try {
            c.connectTimeout = 10000
            c.readTimeout = 10000
            c.setRequestProperty("User-Agent", "Mozilla/5.0")
            c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
        val titles = Regex("<item>.*?<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml).map { unescape(it.groupValues[1]) }.take(6).toList()
        return if (titles.isEmpty()) "No news found." else titles.joinToString("\n")
    }

    private fun email(ctx: Context, i: JSONObject): String {
        val to = i.optString("to", "")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_SUBJECT, i.getString("subject"))
            .putExtra(Intent.EXTRA_TEXT, i.getString("body"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (to.contains("@")) intent.putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
        ctx.startActivity(intent)
        return "OK: e-mail app opened with the draft; the user must press send"
    }

    private fun volume(ctx: Context, kind: String, percent: Int): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = when (kind.lowercase()) {
            "ring" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            else -> AudioManager.STREAM_MUSIC
        }
        val max = am.getStreamMaxVolume(stream)
        val v = (max * percent.coerceIn(0, 100) / 100.0).toInt()
        am.setStreamVolume(stream, v, AudioManager.FLAG_SHOW_UI)
        return "OK: $kind volume set to $percent%"
    }

    private fun ringer(ctx: Context, mode: String): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val m = when (mode.lowercase()) {
            "silent" -> AudioManager.RINGER_MODE_SILENT
            "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        if (!nm.isNotificationPolicyAccessGranted) {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "ERROR: needs 'Do not disturb access' for Leo. The settings page was opened; tell the user to allow Leo there and repeat the request."
        }
        am.ringerMode = m
        return "OK: ringer mode $mode"
    }

    private fun brightness(ctx: Context, percent: Int): String {
        if (!Settings.System.canWrite(ctx)) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return "ERROR: needs 'Modify system settings' permission for Leo. The settings page was opened; tell the user to allow it and repeat the request."
        }
        val v = (255 * percent.coerceIn(1, 100) / 100.0).toInt().coerceAtLeast(1)
        Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, v)
        return "OK: brightness $percent%"
    }

    private fun listenerEnabled(ctx: Context): Boolean {
        val s = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
        return s.contains(ctx.packageName)
    }

    private fun openListenerSettings(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun driving(ctx: Context, on: Boolean): String {
        if (on && !listenerEnabled(ctx)) {
            openListenerSettings(ctx)
            return "ERROR: needs notification access for Leo. The settings page was opened; tell the user to switch Leo on there and repeat the request."
        }
        Extra.setDriving(ctx, on)
        return if (on) "OK: driving mode on, incoming messages will be read aloud" else "OK: driving mode off"
    }

    private fun readNotifications(ctx: Context): String {
        if (!listenerEnabled(ctx)) {
            openListenerSettings(ctx)
            return "ERROR: needs notification access for Leo. The settings page was opened; tell the user to switch Leo on there and repeat the request."
        }
        val svc = NotifListener.instance ?: return "ERROR: notification service is starting, ask again in a few seconds"
        val l = svc.recent()
        return if (l.isEmpty()) "No notifications." else l.joinToString("\n")
    }

    private fun findPin(ctx: Context, pin: String): String {
        val p = pin.filter { it.isDigit() }
        if (p.length !in 4..8) return "ERROR: PIN must be 4 to 8 digits"
        if (!MoreTools.ensure(ctx, Manifest.permission.RECEIVE_SMS)) {
            return "ERROR: SMS permission was missing. The user is being asked now; tell them to allow it and repeat the request."
        }
        Extra.setPin(ctx, p)
        return "OK: find-phone PIN saved. Sending the SMS 'LEO FIND $p' to this phone will make it ring loudly"
    }
}
