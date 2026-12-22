package app.sathi

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** "আমার খাতা": notes, debts and expenses in one place, plus backup and restore. */
class KhataActivity : Activity() {

    private lateinit var p: Pal
    private lateinit var content: LinearLayout
    private var tab = 0

    private fun dp(v: Int) = Ui.dp(this, v)

    private fun money(d: Double): String =
        "৳" + Ui.bn(if (d % 1.0 == 0.0) String.format("%.0f", d) else String.format("%.2f", d))

    private fun field(hint: String, numeric: Boolean = false, initial: String = ""): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setText(initial)
        e.setTextColor(p.text)
        e.setHintTextColor(p.muted)
        e.textSize = 15f
        e.setPadding(dp(14), dp(12), dp(14), dp(12))
        e.background = Ui.rounded(this, p.field, 14f, p.border)
        e.inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        return e
    }

    private fun action(label: String, color: Int, onClick: () -> Unit): TextView {
        val t = Ui.tv(this, label, 14f, color, true)
        t.setPadding(dp(10), dp(6), dp(10), dp(6))
        t.setOnClickListener { onClick() }
        return t
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.pal(this)
        Ui.styleWindow(this, p)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(20), dp(20), dp(32))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.addView(Ui.roundIconButton(this, p, R.drawable.ic_back, "পেছনে") { finish() })
        val title = Ui.tv(this, "আমার খাতা", 24f, p.text, true)
        title.setPadding(dp(14), 0, 0, 0)
        bar.addView(title)
        root.addView(bar)

        root.addView(
            Ui.segmented(this, p, listOf("নোট", "দেনা", "খরচ", "বিল", "ডায়েরি"), 0, 13f) { i ->
                tab = i
                render()
            },
            Ui.lp(16, this)
        )

        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        root.addView(content, Ui.lp(6, this))

        // backup
        val backup = Ui.card(this, p)
        backup.addView(Ui.tv(this, "ব্যাকআপ", 17f, p.text, true))
        backup.addView(
            Ui.tv(this, "সব নোট, হিসাব, কেনাকাটা আর অভ্যাস একটা ফাইলে সেভ করো। ফোন বদলালে বা হারালে ফিরিয়ে আনতে পারবে। API key ফাইলে যায় না।", 13f, p.muted),
            Ui.lp(6, this)
        )
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val b1 = Ui.primaryButton(this, p, "ব্যাকআপ পাঠাও") { exportBackup() }
        val b2 = Ui.tv(this, "ফিরিয়ে আনো", 16f, p.accent, true)
        b2.gravity = Gravity.CENTER
        b2.background = Ui.rounded(this, p.field, 16f, p.border)
        b2.setOnClickListener { pickBackup() }
        val l1 = LinearLayout.LayoutParams(0, dp(48), 1f)
        l1.rightMargin = dp(8)
        row.addView(b1, l1)
        row.addView(b2, LinearLayout.LayoutParams(0, dp(48), 1f))
        backup.addView(row, Ui.lp(12, this))
        root.addView(backup, Ui.lp(22, this))

        val sv = ScrollView(this)
        sv.background = Ui.screenBg(p)
        sv.addView(root)
        setContentView(sv)
        render()
    }

    private fun render() {
        content.removeAllViews()
        when (tab) {
            0 -> notes()
            1 -> debts()
            2 -> expenses()
            3 -> bills()
            else -> diary()
        }
    }

    // ---------------- notes ----------------

    private fun notes() {
        val add = Ui.card(this, p)
        val f = field("নতুন নোট লেখো…")
        add.addView(f)
        add.addView(Ui.primaryButton(this, p, "নোট যোগ করো") {
            val t = f.text.toString().trim()
            if (t.isNotEmpty()) {
                NoteStore.add(this, t)
                render()
            }
        }, Ui.lp(10, this))
        add.addView(action("📷 ছবি থেকে লেখা তুলে নোট করো", p.accent) {
            startActivity(Intent(this, AssistantActivity::class.java).putExtra("camera", true).putExtra("ocr", true))
        }, Ui.lp(6, this))
        content.addView(add, Ui.lp(10, this))

        val list = NoteStore.all(this)
        if (list.isEmpty()) content.addView(Ui.tv(this, "কোনো নোট নেই।", 15f, p.muted), Ui.lp(14, this))
        for (n in list) {
            val card = Ui.card(this, p)
            card.addView(Ui.tv(this, n.text, 16f, p.text))
            val acts = LinearLayout(this)
            acts.orientation = LinearLayout.HORIZONTAL
            acts.gravity = Gravity.END
            acts.addView(action("বদলাও", p.accent) { editNote(n) })
            acts.addView(action("মুছো", p.errFg) {
                NoteStore.remove(this, n.id)
                render()
            })
            card.addView(acts, Ui.lp(4, this))
            content.addView(card, Ui.lp(10, this))
        }
    }

    private fun editNote(n: NoteStore.Note) {
        val e = field("", false, n.text)
        AlertDialog.Builder(this)
            .setTitle("নোট বদলাও")
            .setView(e)
            .setPositiveButton("সেভ") { _, _ ->
                val t = e.text.toString().trim()
                if (t.isNotEmpty()) NoteStore.update(this, n.id, t)
                render()
            }
            .setNegativeButton("থাক", null)
            .show()
    }

    // ---------------- debts ----------------

    private fun debts() {
        val all = DebtStore.all(this)
        val open = all.filter { !it.settled }
        val toGet = open.filter { it.gave }.sumOf { it.amount }
        val toPay = open.filter { !it.gave }.sumOf { it.amount }

        val sum = LinearLayout(this)
        sum.orientation = LinearLayout.HORIZONTAL
        fun box(label: String, v: Double, c: Int): LinearLayout {
            val b = Ui.card(this, p)
            b.addView(Ui.tv(this, label, 13f, p.muted))
            b.addView(Ui.tv(this, money(v), 22f, c, true))
            return b
        }
        val l1 = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        l1.rightMargin = dp(8)
        sum.addView(box("তুমি পাবে", toGet, p.accent), l1)
        sum.addView(box("তুমি দেবে", toPay, p.errFg), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        content.addView(sum, Ui.lp(10, this))

        val add = Ui.card(this, p)
        val who = field("কার সাথে (নাম)")
        val amt = field("কত টাকা", true)
        var gave = true
        add.addView(who)
        add.addView(amt, Ui.lp(8, this))
        add.addView(Ui.segmented(this, p, listOf("আমি দিয়েছি", "আমি নিয়েছি"), 0) { gave = it == 0 }, Ui.lp(8, this))
        add.addView(Ui.primaryButton(this, p, "যোগ করো") {
            val a = amt.text.toString().toDoubleOrNull()
            val n = who.text.toString().trim()
            if (a != null && a > 0 && n.isNotEmpty()) {
                DebtStore.add(this, n, a, gave)
                render()
            } else {
                Toast.makeText(this, "নাম আর টাকার অঙ্ক দাও", Toast.LENGTH_SHORT).show()
            }
        }, Ui.lp(10, this))
        content.addView(add, Ui.lp(10, this))

        if (all.isEmpty()) content.addView(Ui.tv(this, "কোনো হিসাব নেই।", 15f, p.muted), Ui.lp(14, this))
        for (d in all.sortedBy { it.settled }) {
            val card = Ui.card(this, p)
            val head = Ui.tv(this, d.person + " — " + money(d.amount), 16f, if (d.settled) p.muted else p.text, true)
            if (d.settled) head.paintFlags = head.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
            card.addView(head)
            card.addView(
                Ui.tv(
                    this,
                    if (d.settled) "শোধ হয়েছে" else if (d.gave) "তুমি পাবে" else "তুমি দেবে",
                    13f, p.muted
                )
            )
            val acts = LinearLayout(this)
            acts.orientation = LinearLayout.HORIZONTAL
            acts.gravity = Gravity.END
            if (!d.settled) {
                acts.addView(action("শোধ হয়েছে", p.accent) {
                    DebtStore.settle(this, d.id)
                    render()
                })
            }
            acts.addView(action("মুছো", p.errFg) {
                DebtStore.remove(this, d.id)
                render()
            })
            card.addView(acts, Ui.lp(4, this))
            content.addView(card, Ui.lp(10, this))
        }
    }

    // ---------------- expenses ----------------

    private fun expenses() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        fun start(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val all = ExpenseStore.all(this)
        val dayTotal = all.filter { it.time >= start(today) }.sumOf { it.amount }
        val weekTotal = all.filter { it.time >= start(today.minusDays(6)) }.sumOf { it.amount }
        val monthList = all.filter { it.time >= start(today.withDayOfMonth(1)) }
        val monthTotal = monthList.sumOf { it.amount }

        val sum = LinearLayout(this)
        sum.orientation = LinearLayout.HORIZONTAL
        fun box(label: String, v: Double, last: Boolean) {
            val b = Ui.card(this, p)
            b.setPadding(dp(12), dp(12), dp(12), dp(12))
            b.addView(Ui.tv(this, label, 12f, p.muted))
            b.addView(Ui.tv(this, money(v), 17f, p.text, true))
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            if (!last) lp.rightMargin = dp(8)
            sum.addView(b, lp)
        }
        box("আজ", dayTotal, false)
        box("৭ দিন", weekTotal, false)
        box("এই মাস", monthTotal, true)
        content.addView(sum, Ui.lp(10, this))

        // budget
        val budget = Extra.budget(this)
        val bc = Ui.card(this, p)
        bc.addView(Ui.tv(this, "মাসের বাজেট", 15f, p.text, true))
        if (budget > 0) {
            val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
            pb.max = 100
            pb.progress = ((monthTotal / budget) * 100).toInt().coerceIn(0, 100)
            pb.progressTintList = android.content.res.ColorStateList.valueOf(if (monthTotal > budget) p.errFg else p.accent)
            bc.addView(pb, Ui.lp(8, this))
            bc.addView(
                Ui.tv(
                    this,
                    if (monthTotal > budget) "বাজেট ছাড়িয়েছে " + money(monthTotal - budget)
                    else "বাকি " + money(budget - monthTotal) + " (বাজেট " + money(budget) + ")",
                    13f, p.muted
                ),
                Ui.lp(4, this)
            )
        }
        val bf = field("বাজেট (টাকা)", true, if (budget > 0) String.format("%.0f", budget) else "")
        bc.addView(bf, Ui.lp(8, this))
        bc.addView(action("বাজেট সেভ করো", p.accent) {
            val v = bf.text.toString().toDoubleOrNull()
            if (v != null) {
                Extra.setBudget(this, v)
                render()
            }
        })
        content.addView(bc, Ui.lp(10, this))

        // categories this month
        if (monthList.isNotEmpty()) {
            val cc = Ui.card(this, p)
            cc.addView(Ui.tv(this, "এই মাসে কোথায় কত", 15f, p.text, true))
            val byCat = monthList.groupBy { it.category.ifBlank { "অন্যান্য" } }
                .map { Pair(it.key, it.value.sumOf { e -> e.amount }) }
                .sortedByDescending { it.second }
            for (c in byCat) {
                val r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                r.addView(Ui.tv(this, c.first, 15f, p.text), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r.addView(Ui.tv(this, money(c.second), 15f, p.muted, true))
                cc.addView(r, Ui.lp(6, this))
            }
            content.addView(cc, Ui.lp(10, this))
        }

        // add form
        val add = Ui.card(this, p)
        val amt = field("কত টাকা", true)
        val note = field("কিসে খরচ")
        val cat = field("ক্যাটাগরি (খাবার, যাতায়াত, বিল…)")
        add.addView(amt)
        add.addView(note, Ui.lp(8, this))
        add.addView(cat, Ui.lp(8, this))
        add.addView(Ui.primaryButton(this, p, "খরচ যোগ করো") {
            val a = amt.text.toString().toDoubleOrNull()
            if (a != null && a > 0) {
                ExpenseStore.add(this, a, note.text.toString().trim(), cat.text.toString().trim())
                render()
            } else {
                Toast.makeText(this, "টাকার অঙ্ক দাও", Toast.LENGTH_SHORT).show()
            }
        }, Ui.lp(10, this))
        content.addView(add, Ui.lp(10, this))

        // latest entries
        if (all.isEmpty()) content.addView(Ui.tv(this, "কোনো খরচ লেখা নেই।", 15f, p.muted), Ui.lp(14, this))
        for (e in all.sortedByDescending { it.time }.take(30)) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(14), dp(10), dp(8), dp(10))
            row.background = Ui.rounded(this, p.surface, 16f, p.border)
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            val label = (if (e.note.isBlank()) "খরচ" else e.note) + (if (e.category.isBlank()) "" else " · " + e.category)
            col.addView(Ui.tv(this, label, 15f, p.text))
            val d = Instant.ofEpochMilli(e.time).atZone(zone).toLocalDate()
            col.addView(Ui.tv(this, Ui.bn(String.format("%02d/%02d/%d", d.dayOfMonth, d.monthValue, d.year)), 12f, p.muted))
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Ui.tv(this, money(e.amount), 15f, p.text, true))
            row.addView(action("মুছো", p.errFg) {
                ExpenseStore.remove(this, e.time)
                render()
            })
            content.addView(row, Ui.lp(8, this))
        }
    }

    // ---------------- bills ----------------

    private fun bills() {
        val add = Ui.card(this, p)
        val name = field("বিলের নাম (বিদ্যুৎ, ইন্টারনেট, নেটফ্লিক্স…)")
        val amt = field("কত টাকা (জানা না থাকলে ফাঁকা)", true)
        val day = field("মাসের কত তারিখে (১-৩১)", true)
        add.addView(name)
        add.addView(amt, Ui.lp(8, this))
        add.addView(day, Ui.lp(8, this))
        add.addView(Ui.primaryButton(this, p, "বিল যোগ করো") {
            val d = day.text.toString().toDoubleOrNull()?.toInt()
            val n = name.text.toString().trim()
            if (n.isNotEmpty() && d != null && d in 1..31) {
                BillStore.add(this, n, amt.text.toString().toDoubleOrNull() ?: 0.0, d)
                render()
            } else {
                Toast.makeText(this, "নাম আর তারিখ (১-৩১) দাও", Toast.LENGTH_SHORT).show()
            }
        }, Ui.lp(10, this))
        content.addView(add, Ui.lp(10, this))
        content.addView(
            Ui.tv(this, "প্রতি মাসে ওই তারিখে সকাল ৯টায় মনে করানো হবে।", 13f, p.muted),
            Ui.lp(8, this)
        )

        val list = BillStore.all(this)
        if (list.isEmpty()) content.addView(Ui.tv(this, "কোনো বিল নেই।", 15f, p.muted), Ui.lp(14, this))
        for (b in list) {
            val card = Ui.card(this, p)
            card.addView(Ui.tv(this, b.name + (if (b.amount > 0) " — " + money(b.amount) else ""), 16f, p.text, true))
            card.addView(Ui.tv(this, "প্রতি মাসের " + Ui.bn(b.day.toString()) + " তারিখ", 13f, p.muted))
            val acts = LinearLayout(this)
            acts.gravity = Gravity.END
            acts.addView(action("মুছো", p.errFg) {
                BillStore.remove(this, b.id)
                render()
            })
            card.addView(acts, Ui.lp(4, this))
            content.addView(card, Ui.lp(10, this))
        }
    }

    // ---------------- diary ----------------

    private fun diary() {
        val top = Ui.card(this, p)
        top.addView(Ui.primaryButton(this, p, "🎙 বলে লেখো") {
            startActivity(Intent(this, AssistantActivity::class.java).putExtra("diary", true))
        })
        top.addView(
            Ui.tv(this, "বলতে থাকো, Leo আজকের তারিখে লিখে রাখবে। শেষে ⏹ চাপলে সেভ।", 13f, p.muted),
            Ui.lp(8, this)
        )
        val f = field("অথবা এখানে লেখো…")
        top.addView(f, Ui.lp(10, this))
        top.addView(action("আজকের ডায়েরিতে যোগ করো", p.accent) {
            val t = f.text.toString().trim()
            if (t.isNotEmpty()) {
                DiaryStore.addToday(this, t)
                render()
            }
        }, Ui.lp(4, this))
        content.addView(top, Ui.lp(10, this))

        val list = DiaryStore.all(this)
        if (list.isEmpty()) content.addView(Ui.tv(this, "ডায়েরি ফাঁকা।", 15f, p.muted), Ui.lp(14, this))
        for (e in list) {
            val card = Ui.card(this, p)
            val d = LocalDate.parse(e.date)
            card.addView(Ui.tv(this, Ui.bn(String.format("%02d/%02d/%d", d.dayOfMonth, d.monthValue, d.year)), 13f, p.accent, true))
            card.addView(Ui.tv(this, e.text, 15f, p.text), Ui.lp(4, this))
            val acts = LinearLayout(this)
            acts.gravity = Gravity.END
            acts.addView(action("মুছো", p.errFg) {
                DiaryStore.remove(this, e.date)
                render()
            })
            card.addView(acts, Ui.lp(4, this))
            content.addView(card, Ui.lp(10, this))
        }
    }

    // ---------------- backup ----------------

    private fun exportBackup() {
        try {
            PhotoProvider.backupFile(this).writeText(Backup.export(this))
            val i = Intent(Intent.ACTION_SEND)
                .setType("application/json")
                .putExtra(Intent.EXTRA_STREAM, PhotoProvider.BACKUP_URI)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData = ClipData.newRawUri("", PhotoProvider.BACKUP_URI)
            startActivity(Intent.createChooser(i, "ব্যাকআপ কোথায় পাঠাবে?"))
        } catch (e: Exception) {
            Toast.makeText(this, "ব্যাকআপ হয়নি: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun pickBackup() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            startActivityForResult(i, 3)
        } catch (e: Exception) {
            Toast.makeText(this, "ফাইল বাছাই খুলতে পারিনি।", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 3 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val text = try {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
        } catch (e: Exception) {
            ""
        }
        AlertDialog.Builder(this)
            .setMessage("এই ফাইল থেকে ফিরিয়ে আনলে এখনকার নোট, হিসাব, কেনাকাটা আর অভ্যাস বদলে যাবে। এগোবে?")
            .setPositiveButton("হ্যাঁ") { _, _ ->
                val ok = try {
                    Backup.import(this, text)
                } catch (e: Exception) {
                    false
                }
                Toast.makeText(this, if (ok) "ফিরিয়ে আনা হয়েছে ✅" else "এটা Leo-র ব্যাকআপ ফাইল না।", Toast.LENGTH_LONG).show()
                render()
            }
            .setNegativeButton("না", null)
            .show()
    }
}
