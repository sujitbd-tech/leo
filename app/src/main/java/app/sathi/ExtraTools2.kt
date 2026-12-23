package app.sathi

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.CallLog
import android.provider.ContactsContract
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Birthdays, music keys, phone status, currency, missed calls, caller announce, auto-reply, diary, bills, photo-to-note. */
object ExtraTools2 {
    private fun str(d: String) = JSONObject().put("type", "string").put("description", d)
    private fun num(d: String) = JSONObject().put("type", "integer").put("description", d)
    private fun dbl(d: String) = JSONObject().put("type", "number").put("description", d)
    private fun bool(d: String) = JSONObject().put("type", "boolean").put("description", d)

    private fun tool(name: String, desc: String, props: JSONObject, required: List<String>) =
        JSONObject().put("name", name).put("description", desc)
            .put("input_schema", JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(required)))

    fun definitions(): JSONArray = JSONArray()
        .put(tool("upcoming_birthdays", "List contacts' birthdays in the next days (needs contacts permission).",
            JSONObject().put("days", num("How many days ahead, e.g. 7 or 30.")), listOf("days")))
        .put(tool("media_control", "Control music/video playing in any app.",
            JSONObject().put("action", str("play_pause, next, previous or stop.")), listOf("action")))
        .put(tool("show_alarms", "Open the clock app's alarm list so the user can switch alarms off or delete them. Leo cannot cancel alarms itself.",
            JSONObject(), listOf()))
        .put(tool("phone_status", "Battery level, free storage and network type of this phone.", JSONObject(), listOf()))
        .put(tool("convert_currency", "Convert money between currencies using today's rate.",
            JSONObject().put("amount", dbl("Amount.")).put("from", str("3-letter code, e.g. USD, BDT, SAR.")).put("to", str("3-letter code.")),
            listOf("amount", "from", "to")))
        .put(tool("missed_calls", "List the latest missed calls (needs call log permission).", JSONObject(), listOf()))
        .put(tool("announce_caller", "When on, Leo says aloud who is calling when a call comes in.",
            JSONObject().put("on", bool("true or false.")), listOf("on")))
        .put(tool("driving_autoreply", "While driving mode is on, send this SMS automatically to callers whose call was missed. Use \"off\" to stop.",
            JSONObject().put("message", str("The SMS text, or \"off\".")), listOf("message")))
        .put(tool("diary_add", "Save text into today's diary.",
            JSONObject().put("text", str("What to write.")), listOf("text")))
        .put(tool("diary_start", "Open diary dictation: the user keeps talking and everything is written into the diary until they press stop.",
            JSONObject(), listOf()))
        .put(tool("scan_text_to_note", "Open the camera; the text in the photo is read and saved as a note.", JSONObject(), listOf()))
        .put(tool("bill_add", "Remember a monthly bill or subscription and remind about it on that day every month at 9:00.",
            JSONObject().put("name", str("Bill name, e.g. electricity, internet, Netflix."))
                .put("amount", dbl("Amount in taka, 0 if unknown."))
                .put("day", num("Day of the month 1-31.")),
            listOf("name", "day")))
        .put(tool("bill_list", "List monthly bills.", JSONObject(), listOf()))
        .put(tool("bill_remove", "Remove a monthly bill and its reminder.",
            JSONObject().put("name", str("Bill name or part of it.")), listOf("name")))

    fun ensureAll(ctx: Context, perms: List<String>): Boolean {
        val missing = perms.filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) return true
        if (ctx is Activity) ctx.runOnUiThread { ctx.requestPermissions(missing.toTypedArray(), 31) }
        return false
    }

    private const val NEED = "ERROR: a permission was missing. The user is being asked now; tell them to allow it and repeat the request."

    fun execute(ctx: Context, name: String, i: JSONObject): String? = when (name) {
        "upcoming_birthdays" -> {
            if (!ensureAll(ctx, listOf(Manifest.permission.READ_CONTACTS))) NEED
            else birthdays(ctx, i.optInt("days", 7)).ifEmpty { "No birthdays in that time." }
        }
        "media_control" -> media(ctx, i.getString("action"))
        "show_alarms" -> {
            ctx.startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "OK: alarm list opened in the clock app"
        }
        "phone_status" -> status(ctx)
        "convert_currency" -> currency(i.getDouble("amount"), i.getString("from"), i.getString("to"))
        "missed_calls" -> {
            if (!ensureAll(ctx, listOf(Manifest.permission.READ_CALL_LOG))) NEED else missed(ctx)
        }
        "announce_caller" -> {
            val on = i.getBoolean("on")
            if (on && !ensureAll(ctx, listOf(
                    Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS
                ))
            ) NEED else {
                Extra.setAnnounce(ctx, on)
                if (on) "OK: Leo will say who is calling" else "OK: caller announcement off"
            }
        }
        "driving_autoreply" -> {
            val m = i.getString("message").trim()
            if (m.lowercase() == "off") {
                Extra.setAutoReply(ctx, "")
                "OK: auto-reply off"
            } else if (!ensureAll(ctx, listOf(
                    Manifest.permission.SEND_SMS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG
                ))
            ) NEED else {
                Extra.setAutoReply(ctx, m)
                "OK: while driving mode is on, missed callers get this SMS: $m"
            }
        }
        "diary_add" -> {
            DiaryStore.addToday(ctx, i.getString("text"))
            "OK: saved in today's diary"
        }
        "diary_start" -> {
            ctx.startActivity(Intent(ctx, AssistantActivity::class.java).putExtra("diary", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "OK: diary dictation started; the user speaks and presses stop when done"
        }
        "scan_text_to_note" -> {
            ctx.startActivity(
                Intent(ctx, AssistantActivity::class.java).putExtra("camera", true).putExtra("ocr", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            "OK: camera opened; the text in the photo will be saved as a note"
        }
        "bill_add" -> {
            BillStore.add(ctx, i.getString("name"), if (i.has("amount")) LocalIntents.dbl(i, "amount") else 0.0, LocalIntents.int(i, "day"))
            "OK: bill saved, monthly reminder on day ${LocalIntents.int(i, "day")}"
        }
        "bill_list" -> {
            val l = BillStore.all(ctx)
            if (l.isEmpty()) "No bills." else l.joinToString("\n") { "${it.name} | day ${it.day} | ${it.amount} taka" }
        }
        "bill_remove" -> BillStore.removeByName(ctx, i.getString("name"))?.let { "OK: $it removed" } ?: "ERROR: no bill like that"
        else -> null
    }

    fun birthdays(ctx: Context, days: Int): String {
        val cur = ctx.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.DISPLAY_NAME, ContactsContract.CommonDataKinds.Event.START_DATE),
            ContactsContract.Data.MIMETYPE + "=? AND " + ContactsContract.CommonDataKinds.Event.TYPE + "=?",
            arrayOf(
                ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString()
            ),
            null
        ) ?: return ""
        val today = LocalDate.now()
        val found = ArrayList<Pair<Long, String>>()
        cur.use {
            while (it.moveToNext()) {
                val name = it.getString(0) ?: continue
                val raw = it.getString(1) ?: continue
                val md = if (raw.startsWith("--")) raw.substring(2) else if (raw.length >= 10) raw.substring(5) else continue
                val parts = md.split("-")
                if (parts.size < 2) continue
                try {
                    var d = LocalDate.of(today.year, parts[0].toInt(), parts[1].toInt())
                    if (d.isBefore(today)) d = d.plusYears(1)
                    val left = ChronoUnit.DAYS.between(today, d)
                    if (left <= days) {
                        found.add(Pair(left, name + ": " + (if (left == 0L) "today" else "in $left days") + " (" + d.format(DateTimeFormatter.ofPattern("dd/MM")) + ")"))
                    }
                } catch (e: Exception) {
                    // skip bad dates
                }
            }
        }
        return found.sortedBy { it.first }.joinToString("\n") { it.second }
    }

    private fun media(ctx: Context, action: String): String {
        val code = when (action.lowercase()) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return "OK: sent $action to the media player"
    }

    private fun status(ctx: Context): String {
        val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = b?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0) level * 100 / scale else -1
        val fs = StatFs(Environment.getDataDirectory().path)
        val freeGb = fs.availableBytes / 1_000_000_000.0
        val totalGb = fs.totalBytes / 1_000_000_000.0
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val net = when {
            caps == null -> "no internet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            else -> "connected"
        }
        return "Battery $pct%" + (if (charging) " (charging)" else "") +
            ". Free storage ${String.format("%.1f", freeGb)} GB of ${String.format("%.0f", totalGb)} GB. Network: $net."
    }

    private fun currency(amount: Double, from: String, to: String): String {
        val f = from.trim().uppercase()
        val t = to.trim().uppercase()
        val c = URL("https://open.er-api.com/v6/latest/$f").openConnection() as HttpURLConnection
        val j = try {
            c.connectTimeout = 10000
            c.readTimeout = 10000
            JSONObject(c.inputStream.bufferedReader().readText())
        } finally {
            c.disconnect()
        }
        if (j.optString("result") != "success") return "ERROR: unknown currency $f"
        val rate = j.getJSONObject("rates").optDouble(t, -1.0)
        if (rate < 0) return "ERROR: unknown currency $t"
        return "$amount $f = ${String.format("%.2f", amount * rate)} $t (rate ${String.format("%.4f", rate)}, today's rate)"
    }

    private fun missed(ctx: Context): String {
        val cur = ctx.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE),
            CallLog.Calls.TYPE + "=?", arrayOf(CallLog.Calls.MISSED_TYPE.toString()),
            CallLog.Calls.DATE + " DESC"
        ) ?: return "No missed calls."
        val out = ArrayList<String>()
        val fmt = DateTimeFormatter.ofPattern("dd/MM HH:mm")
        cur.use {
            while (it.moveToNext() && out.size < 5) {
                val who = it.getString(1) ?: it.getString(0) ?: "unknown"
                val t = Instant.ofEpochMilli(it.getLong(2)).atZone(ZoneId.systemDefault()).format(fmt)
                out.add("$who - $t")
            }
        }
        return if (out.isEmpty()) "No missed calls." else out.joinToString("\n")
    }
}
