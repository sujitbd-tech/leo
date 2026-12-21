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
    data class Expense(val amount: Double, val note: String, val time: Long)

    private fun sp(c: Context) = c.getSharedPreferences("expenses", Context.MODE_PRIVATE)

    fun all(c: Context): List<Expense> {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = ArrayList<Expense>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Expense(o.getDouble("amount"), o.optString("note", ""), o.getLong("time")))
        }
        return out
    }

    fun add(c: Context, amount: Double, note: String) {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        arr.put(JSONObject().put("amount", amount).put("note", note).put("time", System.currentTimeMillis()))
        sp(c).edit().putString("list", arr.toString()).apply()
    }
}
