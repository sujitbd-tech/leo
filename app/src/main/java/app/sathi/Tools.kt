package app.sathi

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The things the assistant can actually DO on the phone. */
object Tools {
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    private fun str(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun num(desc: String) = JSONObject().put("type", "integer").put("description", desc)

    private fun tool(name: String, desc: String, props: JSONObject, required: List<String>) =
        JSONObject()
            .put("name", name)
            .put("description", desc)
            .put(
                "input_schema",
                JSONObject()
                    .put("type", "object")
                    .put("properties", props)
                    .put("required", JSONArray(required))
            )

    fun definitions(): JSONArray = base().also { a ->
        val extra = MoreTools.definitions()
        for (i in 0 until extra.length()) a.put(extra.get(i))
    }

    private fun base(): JSONArray = JSONArray()
        .put(
            tool(
                "create_reminder",
                "Set a reminder that fires a notification with alarm sound at a specific local date and time.",
                JSONObject()
                    .put("title", str("What to remind about, short, in the user's language."))
                    .put("datetime", str("Local date-time in the format yyyy-MM-ddTHH:mm (24-hour), e.g. 2026-12-21T08:00. For a repeating reminder give the first occurrence."))
                    .put("repeat", str("Optional: \"daily\", \"weekly\" or \"monthly\" for a repeating reminder; omit for one-time.")),
                listOf("title", "datetime")
            )
        )
        .put(
            tool(
                "list_reminders",
                "List all upcoming reminders with their ids.",
                JSONObject(),
                listOf()
            )
        )
        .put(
            tool(
                "cancel_reminder",
                "Cancel a reminder by its id (get ids from list_reminders).",
                JSONObject().put("id", num("Reminder id.")),
                listOf("id")
            )
        )
        .put(
            tool(
                "add_note",
                "Save a note (text the user wants to keep, like a shopping list or an idea) on the phone.",
                JSONObject().put("text", str("The note text, in the user's language.")),
                listOf("text")
            )
        )
        .put(
            tool(
                "list_notes",
                "List all saved notes with their ids, newest first.",
                JSONObject(),
                listOf()
            )
        )
        .put(
            tool(
                "delete_note",
                "Delete a saved note by its id (get ids from list_notes).",
                JSONObject().put("id", num("Note id.")),
                listOf("id")
            )
        )
        .put(
            tool(
                "set_timer",
                "Start a countdown timer in the phone's clock app.",
                JSONObject()
                    .put("seconds", num("Timer length in seconds."))
                    .put("label", str("Optional short label.")),
                listOf("seconds")
            )
        )
        .put(
            tool(
                "open_app",
                "Open an installed app by its name as shown on the phone (use the English name, e.g. WhatsApp, YouTube, Camera, Settings).",
                JSONObject().put("name", str("App name.")),
                listOf("name")
            )
        )
        .put(
            tool(
                "dial_number",
                "Open the phone dialer with a number filled in (the user presses call).",
                JSONObject().put("number", str("Phone number, digits and + only.")),
                listOf("number")
            )
        )

    fun execute(ctx: Context, name: String, input: JSONObject): String {
        return try {
            when (name) {
                "create_reminder" -> createReminder(ctx, input)
                "list_reminders" -> listReminders(ctx)
                "cancel_reminder" -> {
                    if (ReminderStore.remove(ctx, input.getInt("id"))) "OK: reminder cancelled"
                    else "ERROR: no reminder with that id"
                }
                "add_note" -> {
                    val n = NoteStore.add(ctx, input.getString("text"))
                    "OK: note #${n.id} saved"
                }
                "list_notes" -> {
                    val l = NoteStore.all(ctx)
                    if (l.isEmpty()) "No notes." else l.joinToString("\n") { "id=${it.id} | ${it.text}" }
                }
                "delete_note" -> {
                    if (NoteStore.remove(ctx, input.getInt("id"))) "OK: note deleted"
                    else "ERROR: no note with that id"
                }
                "set_timer" -> setTimer(ctx, input)
                "open_app" -> openApp(ctx, input.getString("name"))
                "dial_number" -> dial(ctx, input.getString("number"))
                else -> MoreTools.execute(ctx, name, input) ?: "ERROR: unknown tool $name"
            }
        } catch (e: Exception) {
            "ERROR: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun createReminder(ctx: Context, input: JSONObject): String {
        val title = input.getString("title")
        val dt = LocalDateTime.parse(input.getString("datetime"))
        val millis = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (millis <= System.currentTimeMillis()) return "ERROR: that time is in the past"
        val rep = input.optString("repeat", "").let { if (it == "daily" || it == "weekly" || it == "monthly") it else "" }
        val r = ReminderStore.add(ctx, title, millis, rep)
        return "OK: reminder #${r.id} set for ${dt.format(fmt)}" + (if (rep.isEmpty()) "" else " (repeats $rep)")
    }

    private fun listReminders(ctx: Context): String {
        val list = ReminderStore.all(ctx)
        if (list.isEmpty()) return "No upcoming reminders."
        return list.joinToString("\n") {
            val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(it.timeMillis), ZoneId.systemDefault())
            "id=${it.id} | ${t.format(fmt)} | ${it.title}" + (if (it.repeat.isEmpty()) "" else " | repeats ${it.repeat}")
        }
    }

    private fun setTimer(ctx: Context, input: JSONObject): String {
        val secs = input.getInt("seconds")
        val label = input.optString("label", "")
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, secs)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(i)
            "OK: timer started for $secs seconds"
        } catch (e: ActivityNotFoundException) {
            "ERROR: no clock app found to run a timer"
        }
    }

    private fun openApp(ctx: Context, name: String): String {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0)
        val q = name.trim().lowercase()
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) }
            ?: return "ERROR: no app named '$name' found"
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: return "ERROR: cannot open '$name'"
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(launch)
        return "OK: opened ${match.loadLabel(pm)}"
    }

    private fun dial(ctx: Context, number: String): String {
        val clean = number.filter { it.isDigit() || it == '+' }
        if (clean.isEmpty()) return "ERROR: invalid number"
        val i = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return "OK: dialer opened with $clean"
    }
}
