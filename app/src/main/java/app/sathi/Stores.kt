package app.sathi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Shopping list kept on the phone. */
object ShoppingStore {
    data class Item(val id: Int, val name: String, val done: Boolean)

    private fun sp(c: Context) = c.getSharedPreferences("shopping", Context.MODE_PRIVATE)

    fun all(c: Context): List<Item> {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = ArrayList<Item>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Item(o.getInt("id"), o.getString("name"), o.optBoolean("done", false)))
        }
        return out
    }

    private fun save(c: Context, list: List<Item>) {
        val arr = JSONArray()
        for (n in list) arr.put(JSONObject().put("id", n.id).put("name", n.name).put("done", n.done))
        sp(c).edit().putString("list", arr.toString()).apply()
    }

    fun add(c: Context, names: List<String>): Int {
        var next = sp(c).getInt("next", 1)
        val list = ArrayList(all(c))
        var added = 0
        for (n in names.map { it.trim() }.filter { it.isNotEmpty() }) {
            list.add(Item(next++, n, false))
            added++
        }
        sp(c).edit().putInt("next", next).apply()
        save(c, list)
        return added
    }

    fun remove(c: Context, id: Int): Boolean {
        val list = all(c)
        if (list.none { it.id == id }) return false
        save(c, list.filter { it.id != id })
        return true
    }

    fun toggle(c: Context, id: Int) {
        save(c, all(c).map { if (it.id == id) it.copy(done = !it.done) else it })
    }
}

/** Simple expense log kept on the phone. */
object ExpenseStore {
    data class Expense(val amount: Double, val note: String, val time: Long, val category: String = "")

    private fun sp(c: Context) = c.getSharedPreferences("expenses", Context.MODE_PRIVATE)

    fun all(c: Context): List<Expense> {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = ArrayList<Expense>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Expense(o.getDouble("amount"), o.optString("note", ""), o.getLong("time"), o.optString("category", "")))
        }
        return out
    }

    fun remove(c: Context, time: Long) {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.getLong("time") != time) out.put(o)
        }
        sp(c).edit().putString("list", out.toString()).apply()
    }

    fun add(c: Context, amount: Double, note: String, category: String = "", time: Long = System.currentTimeMillis()) {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        arr.put(JSONObject().put("amount", amount).put("note", note).put("time", time).put("category", category))
        sp(c).edit().putString("list", arr.toString()).apply()
    }
}

/** Small simple preferences for the extra features. */
object Extra {
    private fun sp(c: Context) = c.getSharedPreferences("extra", Context.MODE_PRIVATE)
    fun morning(c: Context): String = sp(c).getString("morning", "") ?: ""
    fun setMorning(c: Context, v: String) = sp(c).edit().putString("morning", v).apply()
    fun driving(c: Context): Boolean = sp(c).getBoolean("driving", false)
    fun setDriving(c: Context, v: Boolean) = sp(c).edit().putBoolean("driving", v).apply()
    fun pin(c: Context): String = sp(c).getString("pin", "") ?: ""
    fun setPin(c: Context, v: String) = sp(c).edit().putString("pin", v.trim()).apply()
    fun announce(c: Context): Boolean = sp(c).getBoolean("announce", false)
    fun setAnnounce(c: Context, v: Boolean) = sp(c).edit().putBoolean("announce", v).apply()
    fun autoReply(c: Context): String = sp(c).getString("autoreply", "") ?: ""
    fun setAutoReply(c: Context, v: String) = sp(c).edit().putString("autoreply", v.trim()).apply()
    fun budget(c: Context): Double = sp(c).getFloat("budget", 0f).toDouble()
    fun setBudget(c: Context, v: Double) = sp(c).edit().putFloat("budget", v.toFloat()).apply()

    /** true if the text is mostly English letters (so it should be spoken with an English voice) */
    fun isLatin(s: String): Boolean {
        var latin = 0
        var other = 0
        for (ch in s) {
            if (!ch.isLetter()) continue
            if (ch.code < 0x250) latin++ else other++
        }
        return latin > 0 && latin >= other * 2
    }
}

/** Daily habits and medicines, tick once a day. */
object HabitStore {
    data class Habit(val id: Int, val name: String, val doneDate: String, val rid: Int)

    private fun sp(c: Context) = c.getSharedPreferences("habits", Context.MODE_PRIVATE)
    private fun today() = java.time.LocalDate.now().toString()
    fun isDone(h: Habit) = h.doneDate == today()

    fun all(c: Context): List<Habit> {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = ArrayList<Habit>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Habit(o.getInt("id"), o.getString("name"), o.optString("done", ""), o.optInt("rid", 0)))
        }
        return out
    }

    private fun save(c: Context, list: List<Habit>) {
        val arr = JSONArray()
        for (h in list) arr.put(JSONObject().put("id", h.id).put("name", h.name).put("done", h.doneDate).put("rid", h.rid))
        sp(c).edit().putString("list", arr.toString()).apply()
    }

    fun add(c: Context, name: String, rid: Int): Habit {
        val id = sp(c).getInt("next", 1)
        sp(c).edit().putInt("next", id + 1).apply()
        val h = Habit(id, name.trim(), "", rid)
        save(c, all(c) + h)
        return h
    }

    /** mark the habit whose name contains [part] as done today */
    fun markDone(c: Context, part: String): String? {
        val list = all(c)
        val q = part.trim().lowercase()
        val h = list.firstOrNull { it.name.lowercase().contains(q) || q.contains(it.name.lowercase()) } ?: return null
        save(c, list.map { if (it.id == h.id) it.copy(doneDate = today()) else it })
        return h.name
    }

    /** a habit reminder's "done" button: tick the habit that owns that reminder */
    fun markDoneByRid(c: Context, rid: Int) {
        save(c, all(c).map { if (it.rid == rid && rid != 0) it.copy(doneDate = today()) else it })
    }

    fun toggle(c: Context, id: Int) {
        save(c, all(c).map { if (it.id == id) it.copy(doneDate = if (isDone(it)) "" else today()) else it })
    }

    fun remove(c: Context, part: String): String? {
        val list = all(c)
        val q = part.trim().lowercase()
        val h = list.firstOrNull { it.name.lowercase().contains(q) || q.contains(it.name.lowercase()) } ?: return null
        if (h.rid != 0) ReminderStore.remove(c, h.rid)
        save(c, list.filter { it.id != h.id })
        return h.name
    }

    fun removeId(c: Context, id: Int) {
        val h = all(c).firstOrNull { it.id == id } ?: return
        if (h.rid != 0) ReminderStore.remove(c, h.rid)
        save(c, all(c).filter { it.id != id })
    }
}

/** Who owes whom. */
object DebtStore {
    data class Debt(val id: Int, val person: String, val amount: Double, val gave: Boolean, val settled: Boolean)

    private fun sp(c: Context) = c.getSharedPreferences("debts", Context.MODE_PRIVATE)

    fun all(c: Context): List<Debt> {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = ArrayList<Debt>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Debt(o.getInt("id"), o.getString("person"), o.getDouble("amount"), o.getBoolean("gave"), o.optBoolean("settled", false)))
        }
        return out
    }

    private fun save(c: Context, list: List<Debt>) {
        val arr = JSONArray()
        for (d in list) arr.put(JSONObject().put("id", d.id).put("person", d.person).put("amount", d.amount).put("gave", d.gave).put("settled", d.settled))
        sp(c).edit().putString("list", arr.toString()).apply()
    }

    fun add(c: Context, person: String, amount: Double, gave: Boolean): Int {
        val id = sp(c).getInt("next", 1)
        sp(c).edit().putInt("next", id + 1).apply()
        save(c, all(c) + Debt(id, person.trim(), amount, gave, false))
        return id
    }

    fun remove(c: Context, id: Int) {
        save(c, all(c).filter { it.id != id })
    }

    fun settle(c: Context, id: Int): Boolean {
        val l = all(c)
        if (l.none { it.id == id }) return false
        save(c, l.map { if (it.id == id) it.copy(settled = true) else it })
        return true
    }
}

/** The saved chat: both typed and spoken messages end up here. */
object ChatStore {
    data class Msg(val role: String, val text: String, val time: Long)

    private fun sp(c: Context) = c.getSharedPreferences("chat", Context.MODE_PRIVATE)

    fun all(c: Context): List<Msg> {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = ArrayList<Msg>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Msg(o.getString("r"), o.getString("t"), o.getLong("time")))
        }
        return out
    }

    fun count(c: Context): Int = all(c).size

    fun add(c: Context, role: String, text: String) {
        var list = all(c) + Msg(role, text, System.currentTimeMillis())
        if (list.size > 300) list = list.takeLast(200)
        val arr = JSONArray()
        for (m in list) arr.put(JSONObject().put("r", m.role).put("t", m.text).put("time", m.time))
        sp(c).edit().putString("list", arr.toString()).apply()
    }

    fun clear(c: Context) = sp(c).edit().putString("list", "[]").apply()

    fun recent(c: Context, n: Int): List<Pair<String, String>> = all(c).takeLast(n).map { Pair(it.role, it.text) }
}

/** Save everything to one file and bring it back (API keys are never included). */
object Backup {
    private val files = listOf("notes", "debts", "expenses", "shopping", "habits", "bills", "diary")

    fun export(c: Context): String {
        val root = JSONObject().put("app", "leo").put("version", 1)
        for (n in files) {
            val o = JSONObject()
            for ((k, v) in c.getSharedPreferences(n, Context.MODE_PRIVATE).all) o.put(k, v)
            root.put(n, o)
        }
        root.put("budget", Extra.budget(c))
        return root.toString(2)
    }

    fun import(c: Context, text: String): Boolean {
        val root = JSONObject(text)
        if (root.optString("app") != "leo") return false
        for (n in files) {
            val o = root.optJSONObject(n) ?: continue
            val e = c.getSharedPreferences(n, Context.MODE_PRIVATE).edit().clear()
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                when (val v = o.get(k)) {
                    is String -> e.putString(k, v)
                    is Int -> e.putInt(k, v)
                    is Boolean -> e.putBoolean(k, v)
                    is Number -> e.putFloat(k, v.toFloat())
                }
            }
            e.apply()
        }
        Extra.setBudget(c, root.optDouble("budget", 0.0))
        return true
    }
}

/** Monthly bills and subscriptions, each with a monthly reminder. */
object BillStore {
    data class Bill(val id: Int, val name: String, val amount: Double, val day: Int, val rid: Int)

    private fun sp(c: Context) = c.getSharedPreferences("bills", Context.MODE_PRIVATE)

    fun all(c: Context): List<Bill> {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = ArrayList<Bill>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Bill(o.getInt("id"), o.getString("name"), o.getDouble("amount"), o.getInt("day"), o.optInt("rid", 0)))
        }
        return out.sortedBy { it.day }
    }

    private fun save(c: Context, list: List<Bill>) {
        val arr = JSONArray()
        for (b in list) arr.put(JSONObject().put("id", b.id).put("name", b.name).put("amount", b.amount).put("day", b.day).put("rid", b.rid))
        sp(c).edit().putString("list", arr.toString()).apply()
    }

    fun add(c: Context, name: String, amount: Double, day: Int): Bill {
        val d = day.coerceIn(1, 31)
        val now = java.time.LocalDateTime.now()
        var date = java.time.LocalDate.now().withDayOfMonth(1)
        var target = date.withDayOfMonth(minOf(d, date.lengthOfMonth())).atTime(9, 0)
        if (!target.isAfter(now)) {
            date = date.plusMonths(1)
            target = date.withDayOfMonth(minOf(d, date.lengthOfMonth())).atTime(9, 0)
        }
        val millis = target.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val label = "বিল: " + name.trim() + (if (amount > 0) " " + (if (amount % 1.0 == 0.0) amount.toLong().toString() else amount.toString()) + " টাকা" else "")
        val rid = ReminderStore.add(c, label, millis, "monthly").id
        val id = sp(c).getInt("next", 1)
        sp(c).edit().putInt("next", id + 1).apply()
        val b = Bill(id, name.trim(), amount, d, rid)
        save(c, all(c) + b)
        return b
    }

    fun remove(c: Context, id: Int) {
        val b = all(c).firstOrNull { it.id == id } ?: return
        if (b.rid != 0) ReminderStore.remove(c, b.rid)
        save(c, all(c).filter { it.id != id })
    }

    fun removeByName(c: Context, part: String): String? {
        val q = part.trim().lowercase()
        val b = all(c).firstOrNull { it.name.lowercase().contains(q) || q.contains(it.name.lowercase()) } ?: return null
        remove(c, b.id)
        return b.name
    }
}

/** Voice diary: one entry per day, text is appended as you speak. */
object DiaryStore {
    data class Entry(val date: String, val text: String)

    private fun sp(c: Context) = c.getSharedPreferences("diary", Context.MODE_PRIVATE)

    fun all(c: Context): List<Entry> {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = ArrayList<Entry>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Entry(o.getString("date"), o.getString("text")))
        }
        return out.sortedByDescending { it.date }
    }

    private fun save(c: Context, list: List<Entry>) {
        val arr = JSONArray()
        for (e in list) arr.put(JSONObject().put("date", e.date).put("text", e.text))
        sp(c).edit().putString("list", arr.toString()).apply()
    }

    fun addToday(c: Context, text: String) {
        val today = java.time.LocalDate.now().toString()
        val list = all(c)
        val cur = list.firstOrNull { it.date == today }
        val merged = if (cur == null) text.trim() else cur.text + "\n" + text.trim()
        save(c, list.filter { it.date != today } + Entry(today, merged))
    }

    fun remove(c: Context, date: String) {
        save(c, all(c).filter { it.date != date })
    }
}
