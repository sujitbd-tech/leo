package app.sathi

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** More things Leo can do: alarms, calls, SMS, torch, maps, weather, calendar, shopping, expenses. */
object MoreTools {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    private fun str(d: String) = JSONObject().put("type", "string").put("description", d)
    private fun num(d: String) = JSONObject().put("type", "integer").put("description", d)
    private fun dbl(d: String) = JSONObject().put("type", "number").put("description", d)
    private fun bool(d: String) = JSONObject().put("type", "boolean").put("description", d)

    private fun tool(name: String, desc: String, props: JSONObject, required: List<String>) =
        JSONObject()
            .put("name", name)
            .put("description", desc)
            .put(
                "input_schema",
                JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(required))
            )

    fun definitions(): JSONArray = JSONArray()
        .put(tool("set_alarm", "Set a loud alarm (Leo's own, rings with a full-screen stop button) at a clock time (24-hour). Use for alarms and wake-up calls.",
            JSONObject().put("hour", num("Hour 0-23.")).put("minute", num("Minute 0-59.")).put("label", str("Optional label."))
                .put("repeat", str("Optional: \"daily\" for an alarm that rings every day.")),
            listOf("hour", "minute")))
        .put(tool("call_contact", "Find a person in the phone's contacts by name and open the dialer with their number (the user presses call). If the name is not found, try the English spelling.",
            JSONObject().put("name", str("Contact name.")), listOf("name")))
        .put(tool("send_sms", "Open the SMS app with a message prefilled for a contact name or phone number (the user presses send).",
            JSONObject().put("to", str("Contact name or phone number.")).put("message", str("Message text.")),
            listOf("to", "message")))
        .put(tool("torch", "Turn the phone's flashlight on or off.",
            JSONObject().put("on", bool("true = on, false = off.")), listOf("on")))
        .put(tool("open_settings", "Open a phone settings page.",
            JSONObject().put("page", str("One of: wifi, bluetooth, display, sound, battery, location, airplane, main.")),
            listOf("page")))
        .put(tool("youtube_search", "Search YouTube (songs, videos) and show the results.",
            JSONObject().put("query", str("What to search for.")), listOf("query")))
        .put(tool("navigate", "Show directions to a place in Google Maps.",
            JSONObject().put("place", str("Place name or address.")), listOf("place")))
        .put(tool("web_search", "Open a Google web search in the browser (news, scores, anything to look up).",
            JSONObject().put("query", str("Search text.")), listOf("query")))
        .put(tool("get_weather", "Get today's and tomorrow's weather for a city. Use Dhaka if the user names no city.",
            JSONObject().put("city", str("City name in English.")), listOf("city")))
        .put(tool("calendar_add", "Open a prefilled calendar event for the user to save.",
            JSONObject().put("title", str("Event title."))
                .put("datetime", str("Start, local, yyyy-MM-ddTHH:mm."))
                .put("duration_minutes", num("Length in minutes, default 60.")),
            listOf("title", "datetime")))
        .put(tool("calendar_list", "List calendar events for the next few days (needs calendar permission).",
            JSONObject().put("days", num("How many days ahead, 1 = today only.")), listOf("days")))
        .put(tool("shopping_add", "Add items to the shopping list.",
            JSONObject().put("items", str("Items separated by commas.")), listOf("items")))
        .put(tool("shopping_list", "Read the shopping list with ids.", JSONObject(), listOf()))
        .put(tool("shopping_remove", "Remove an item from the shopping list by id.",
            JSONObject().put("id", num("Item id.")), listOf("id")))
        .put(tool("expense_add", "Record money the user spent.",
            JSONObject().put("amount", dbl("Amount in taka.")).put("note", str("What it was for."))
                .put("category", str("Optional category, e.g. food, transport, bills, shopping, other."))
                .put("days_ago", num("Optional: 1 if the expense was yesterday, 0 or omit for today.")),
            listOf("amount", "note")))
        .put(tool("expense_summary", "Total spending for a period.",
            JSONObject().put("period", str("today, week, month or last_month.")), listOf("period")))
        .also { a ->
            val extra = ExtraTools.definitions()
            for (k in 0 until extra.length()) a.put(extra.get(k))
        }
        .put(tool("today_overview", "Get today's reminders, calendar events, shopping items and notes in one go, for a morning summary.",
            JSONObject(), listOf()))

    /** Returns null if the tool name is not one of these. */
    fun execute(ctx: Context, name: String, i: JSONObject): String? {
        return try {
            when (name) {
                "set_alarm" -> setAlarm(ctx, i)
                "call_contact" -> callContact(ctx, i.getString("name"))
                "send_sms" -> sendSms(ctx, i.getString("to"), i.getString("message"))
                "torch" -> torch(ctx, i.getBoolean("on"))
                "open_settings" -> openSettings(ctx, i.getString("page"))
                "youtube_search" -> view(ctx, "https://www.youtube.com/results?search_query=" + enc(i.getString("query")), "YouTube search opened")
                "navigate" -> view(ctx, "https://www.google.com/maps/dir/?api=1&destination=" + enc(i.getString("place")), "Maps opened")
                "web_search" -> view(ctx, "https://www.google.com/search?q=" + enc(i.getString("query")), "Search opened")
                "get_weather" -> weather(i.optString("city", "Dhaka").ifBlank { "Dhaka" })
                "calendar_add" -> calendarAdd(ctx, i)
                "calendar_list" -> calendarList(ctx, i.optInt("days", 1))
                "shopping_add" -> {
                    val n = ShoppingStore.add(ctx, i.getString("items").split(",", "،", "\n"))
                    "OK: $n item(s) added"
                }
                "shopping_list" -> {
                    val l = ShoppingStore.all(ctx)
                    if (l.isEmpty()) "Shopping list is empty." else l.joinToString("\n") {
                        "id=${it.id} | ${it.name}" + (if (it.done) " (bought)" else "")
                    }
                }
                "shopping_remove" -> if (ShoppingStore.remove(ctx, i.getInt("id"))) "OK: removed" else "ERROR: no item with that id"
                "expense_add" -> {
                    ExpenseStore.add(
                        ctx, LocalIntents.dbl(i, "amount"), i.optString("note", ""), i.optString("category", ""),
                        System.currentTimeMillis() - i.optInt("days_ago", 0) * 86_400_000L
                    )
                    "OK: expense recorded"
                }
                "expense_summary" -> expenseSummary(ctx, i.optString("period", "today"))
                "today_overview" -> overview(ctx)
                else -> ExtraTools.execute(ctx, name, i)
            }
        } catch (e: Exception) {
            "ERROR: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun view(ctx: Context, url: String, ok: String): String {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "OK: $ok"
    }

    /** Ask for a permission; if it is missing the user is asked now and must repeat the request. */
    fun ensure(ctx: Context, perm: String): Boolean {
        if (ctx.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) return true
        if (ctx is Activity) ctx.runOnUiThread { ctx.requestPermissions(arrayOf(perm), 30) }
        return false
    }

    private fun setAlarm(ctx: Context, i: JSONObject): String {
        val h = LocalIntents.int(i, "hour")
        val min = LocalIntents.int(i, "minute")
        if (h !in 0..23 || min !in 0..59) return "ERROR: invalid time"
        var dt = LocalDateTime.of(LocalDate.now(), java.time.LocalTime.of(h, min))
        if (!dt.isAfter(LocalDateTime.now())) dt = dt.plusDays(1)
        val rep = if (i.optString("repeat", "") == "daily") "daily" else ""
        val label = i.optString("label", "").ifBlank { "অ্যালার্ম" }
        val millis = dt.atZone(zone).toInstant().toEpochMilli()
        val r = ReminderStore.add(ctx, label, millis, rep, true)
        return "OK: alarm #${r.id} set for ${dt.format(fmt)}" + (if (rep.isEmpty()) "" else " (daily)") +
            ". It rings loudly with a stop button. Leo can cancel it with cancel_reminder."
    }

    private fun findContact(ctx: Context, name: String): Pair<String, String>? {
        val cur = ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
            arrayOf("%" + name.trim() + "%"), null
        ) ?: return null
        cur.use {
            if (it.moveToFirst()) return Pair(it.getString(0) ?: name, it.getString(1) ?: "")
        }
        return null
    }

    private fun callContact(ctx: Context, name: String): String {
        if (!ensure(ctx, Manifest.permission.READ_CONTACTS)) {
            return "ERROR: contacts permission was missing. The user is being asked now; tell them to allow it and repeat the request."
        }
        val c = findContact(ctx, name) ?: return "ERROR: no contact named '$name' found. Try another spelling."
        val num = c.second.filter { it.isDigit() || it == '+' }
        ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$num")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "OK: dialer opened for ${c.first}"
    }

    private fun sendSms(ctx: Context, to: String, message: String): String {
        var number = to.filter { it.isDigit() || it == '+' }
        var who = to
        if (number.length < 5) {
            if (!ensure(ctx, Manifest.permission.READ_CONTACTS)) {
                return "ERROR: contacts permission was missing. The user is being asked now; tell them to allow it and repeat the request."
            }
            val c = findContact(ctx, to) ?: return "ERROR: no contact named '$to' found. Try another spelling."
            number = c.second.filter { it.isDigit() || it == '+' }
            who = c.first
        }
        ctx.startActivity(
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number"))
                .putExtra("sms_body", message)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return "OK: SMS app opened for $who with the message; the user must press send"
    }

    private fun torch(ctx: Context, on: Boolean): String {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "ERROR: this phone has no flashlight"
        cm.setTorchMode(id, on)
        return if (on) "OK: torch on" else "OK: torch off"
    }

    private fun openSettings(ctx: Context, page: String): String {
        val action = when (page.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "OK: settings opened ($page)"
    }

    private fun get(url: String): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000
            c.readTimeout = 10000
            return JSONObject(c.inputStream.bufferedReader().readText())
        } finally {
            c.disconnect()
        }
    }

    private fun weatherText(code: Int): String = when (code) {
        0 -> "clear sky"
        1, 2 -> "mostly clear / partly cloudy"
        3 -> "overcast"
        45, 48 -> "fog"
        in 51..57 -> "drizzle"
        in 61..67 -> "rain"
        in 71..77 -> "snow"
        in 80..82 -> "rain showers"
        in 95..99 -> "thunderstorm"
        else -> "unknown"
    }

    fun weather(city: String): String {
        val g = get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&name=" + enc(city))
        val res = g.optJSONArray("results") ?: return "ERROR: city '$city' not found"
        val r = res.getJSONObject(0)
        val f = get(
            "https://api.open-meteo.com/v1/forecast?latitude=${r.getDouble("latitude")}&longitude=${r.getDouble("longitude")}" +
                "&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=2"
        )
        val cur = f.getJSONObject("current")
        val d = f.getJSONObject("daily")
        fun day(k: Int) = "max ${d.getJSONArray("temperature_2m_max").getDouble(k)}C, min ${d.getJSONArray("temperature_2m_min").getDouble(k)}C, " +
            "${weatherText(d.getJSONArray("weather_code").getInt(k))}, rain chance ${d.getJSONArray("precipitation_probability_max").optInt(k)}%"
        return "${r.getString("name")}: now ${cur.getDouble("temperature_2m")}C, ${weatherText(cur.getInt("weather_code"))}. " +
            "Today: ${day(0)}. Tomorrow: ${day(1)}."
    }

    private fun calendarAdd(ctx: Context, i: JSONObject): String {
        val start = LocalDateTime.parse(i.getString("datetime")).atZone(zone).toInstant().toEpochMilli()
        val end = start + i.optInt("duration_minutes", 60) * 60_000L
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, i.getString("title"))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return "OK: calendar event opened; the user must press save"
    }

    private fun events(ctx: Context, days: Int): String {
        val begin = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
        val end = begin + days.coerceIn(1, 14) * 86_400_000L
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, begin)
        ContentUris.appendId(b, end)
        val cur = ctx.contentResolver.query(
            b.build(),
            arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN),
            null, null, CalendarContract.Instances.BEGIN + " ASC"
        ) ?: return ""
        val out = ArrayList<String>()
        cur.use {
            while (it.moveToNext() && out.size < 15) {
                val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(it.getLong(1)), zone)
                out.add("${t.format(fmt)} | ${it.getString(0) ?: ""}")
            }
        }
        return out.joinToString("\n")
    }

    private fun calendarList(ctx: Context, days: Int): String {
        if (!ensure(ctx, Manifest.permission.READ_CALENDAR)) {
            return "ERROR: calendar permission was missing. The user is being asked now; tell them to allow it and repeat the request."
        }
        val e = events(ctx, days)
        return if (e.isEmpty()) "No events." else e
    }

    private fun expenseSummary(ctx: Context, period: String): String {
        val today = LocalDate.now()
        val from = when (period) {
            "week" -> today.minusDays(6)
            "month" -> today.withDayOfMonth(1)
            "last_month" -> today.withDayOfMonth(1).minusMonths(1)
            else -> today
        }.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = if (period == "last_month") today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli() else Long.MAX_VALUE
        val list = ExpenseStore.all(ctx).filter { it.time >= from && it.time < to }
        if (list.isEmpty()) return "No expenses in this period."
        val total = list.sumOf { it.amount }
        val lines = list.takeLast(6).joinToString("; ") { "${it.amount} (${it.note})" }
        val byCat = list.groupBy { it.category.ifBlank { "other" } }
            .map { e -> e.key + " " + e.value.sumOf { it.amount } }.joinToString(", ")
        val budget = Extra.budget(ctx)
        val bud = if (budget > 0 && period == "month") " Monthly budget $budget, remaining ${budget - total}." else ""
        return "Total $total taka in ${list.size} entries. By category: $byCat. Latest: $lines.$bud"
    }

    private fun overview(ctx: Context): String {
        val sb = StringBuilder()
        val endOfDay = LocalDate.now().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rem = ReminderStore.all(ctx).filter { it.timeMillis < endOfDay }
        sb.append("Reminders today: ")
        sb.append(if (rem.isEmpty()) "none" else rem.joinToString("; ") {
            LocalDateTime.ofInstant(Instant.ofEpochMilli(it.timeMillis), zone).format(DateTimeFormatter.ofPattern("HH:mm")) + " " + it.title
        })
        sb.append("\nCalendar today: ")
        if (ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            val e = events(ctx, 1)
            sb.append(if (e.isEmpty()) "none" else e.replace("\n", "; "))
        } else {
            sb.append("(no calendar permission)")
        }
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            val bd = ExtraTools2.birthdays(ctx, 2)
            if (bd.isNotEmpty()) sb.append("\nBirthdays soon: ").append(bd.replace("\n", "; "))
        }
        val shop = ShoppingStore.all(ctx).filter { !it.done }
        sb.append("\nShopping list: ").append(if (shop.isEmpty()) "empty" else shop.joinToString(", ") { it.name })
        sb.append("\nNotes saved: ").append(NoteStore.all(ctx).size)
        return sb.toString()
    }
}
