package app.sathi

import android.content.Context
import org.json.JSONObject

/** Everyday commands that need no AI: they are done directly, so they work every single time. */
object LocalIntents {
    private const val BN = "০১২৩৪৫৬৭৮৯"

    fun digits(s: String): String {
        val sb = StringBuilder()
        for (ch in s) sb.append(if (ch in BN) ('0' + BN.indexOf(ch)) else ch)
        return sb.toString()
    }

    /** read a number from tool arguments even if the AI sent it as text or Bangla digits */
    fun dbl(i: JSONObject, k: String): Double {
        val v = i.get(k)
        if (v is Number) return v.toDouble()
        return digits(v.toString()).trim().toDouble()
    }

    fun int(i: JSONObject, k: String): Int = dbl(i, k).toInt()

    private val amountRe = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:টাকার|টাকা|tk|taka|৳)", RegexOption.IGNORE_CASE)
    private val intentRe = Regex("খরচ|kharoc|khoroc|ভাড়া|vara|bhara|যোগ|jog|jug|লিখ|likh|\\badd\\b", RegexOption.IGNORE_CASE)
    private val skipRe = Regex(
        "দেনা|ধার|পাব|পাওনা|বাজেট|budget|বিল|bill|কত|মোট|দেখ|\\?|মনে করা|remind|রিমাইন্ড|alarm|এলার্ম|আলার্ম|অ্যালার্ম|timer|টাইমার|মুছ|delete|কেটে|বাদ",
        RegexOption.IGNORE_CASE
    )
    private val fillers = setOf(
        "খরচে", "খরচ", "যোগ", "করো", "কর", "করে", "দাও", "দিও", "লিখো", "লিখ", "লিখে", "রাখো", "রাখ", "হিসাবে", "হিসেবে",
        "গতকাল", "আজ", "kharoch", "khoroch", "khoroc", "kharoc", "jog", "jug", "koro", "kor", "likho", "likh", "add", "tk", "taka",
        "টাকা", "এ", "এর", "তে", "gotokal", "yesterday", "আমার", "আমি", "নাই", "না", "তো", "প্লিজ", "please", "খাতায়", "খাতা", "খরচের"
    )
    private val transport = Regex("ভাড়া|vara|bhara|bus|বাস|রিক্সা|রিকশা|rickshaw|uber|pathao|পাঠাও|গাড়ি|cng|সিএনজি|ট্রেন|train|লঞ্চ", RegexOption.IGNORE_CASE)
    private val food = Regex("খাব|চা\\b|nasta|নাস্তা|ভাত|বিরিয়ানি|food|lunch|dinner|বাজার|bazar|বাজার|ফল|দুধ", RegexOption.IGNORE_CASE)

    fun tryHandle(ctx: Context, text: String): String? {
        val t = digits(text)
        if (skipRe.containsMatchIn(t) || !intentRe.containsMatchIn(t)) return null
        val m = amountRe.find(t) ?: return null
        val amount = m.groupValues[1].toDoubleOrNull() ?: return null
        if (amount <= 0) return null

        val rest = t.removeRange(m.range)
        val note = rest.split(Regex("\\s+"))
            .map { it.trim().trim(',', '.', '।') }
            .filter { it.isNotEmpty() && it.lowercase() !in fillers }
            .joinToString(" ")
        val cat = when {
            transport.containsMatchIn(note) -> "transport"
            food.containsMatchIn(note) -> "food"
            else -> ""
        }
        val yesterday = Regex("গতকাল|gotokal|yesterday", RegexOption.IGNORE_CASE).containsMatchIn(t)
        val time = System.currentTimeMillis() - if (yesterday) 86_400_000L else 0L
        ExpenseStore.add(ctx, amount, note.ifBlank { "খরচ" }, cat, time)
        Brain.actions.add("খরচ ✓")
        val amt = Ui.bn(if (amount % 1.0 == 0.0) amount.toLong().toString() else amount.toString())
        return "$amt টাকা খরচ লিখে রাখলাম" + (if (note.isNotBlank()) ": $note" else "") + (if (yesterday) " (গতকালের হিসাবে)" else "") + "।"
    }
}
