package app.sathi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Notes kept only on this phone. */
object NoteStore {
    data class Note(val id: Int, val text: String, val time: Long)

    private fun sp(c: Context) = c.getSharedPreferences("notes", Context.MODE_PRIVATE)

    fun all(c: Context): List<Note> {
        val arr = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = ArrayList<Note>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Note(o.getInt("id"), o.getString("text"), o.getLong("time")))
        }
        return out.sortedByDescending { it.time }
    }

    private fun save(c: Context, list: List<Note>) {
        val arr = JSONArray()
        for (n in list) arr.put(JSONObject().put("id", n.id).put("text", n.text).put("time", n.time))
        sp(c).edit().putString("list", arr.toString()).apply()
    }

    fun add(c: Context, text: String): Note {
        val id = sp(c).getInt("next", 1)
        sp(c).edit().putInt("next", id + 1).apply()
        val n = Note(id, text.trim(), System.currentTimeMillis())
        save(c, all(c) + n)
        return n
    }

    fun remove(c: Context, id: Int): Boolean {
        val list = all(c)
        if (list.none { it.id == id }) return false
        save(c, list.filter { it.id != id })
        return true
    }

    fun update(c: Context, id: Int, text: String) {
        save(c, all(c).map { if (it.id == id) it.copy(text = text.trim()) else it })
    }
}
