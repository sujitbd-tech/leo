package app.sathi

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.util.Calendar

/** Home screen: big mic, upcoming reminders, update banner. Keys and options live in Settings. */
class MainActivity : Activity() {

    private lateinit var p: Pal
    private lateinit var greetView: TextView
    private lateinit var updateCard: LinearLayout
    private lateinit var updateText: TextView
    private lateinit var updateBar: ProgressBar
    private lateinit var updateBtn: TextView
    private lateinit var keyNotice: TextView
    private lateinit var remindersBox: LinearLayout
    private lateinit var notesTitle: TextView
    private lateinit var notesBox: LinearLayout
    private lateinit var shopTitle: TextView
    private lateinit var habitTitle: TextView
    private lateinit var habitBox: LinearLayout
    private lateinit var shopBox: LinearLayout
    private var updating = false
    private var checking = false
    private var autoTried = ""

    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.pal(this)
        Ui.styleWindow(this, p)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(20), dp(20), dp(32))

        // top row: logo + name + settings
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val logo = FrameLayout(this)
        logo.background = Ui.rounded(this, p.accent, 12f)
        logo.addView(
            Ui.icon(this, R.drawable.ic_mic, p.onAccent, 20),
            FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
        )
        top.addView(logo, LinearLayout.LayoutParams(dp(36), dp(36)))
        val name = Ui.tv(this, "Leo", 24f, p.text, true)
        name.setPadding(dp(10), 0, 0, 0)
        top.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fun gap(v: View): View {
            (v.layoutParams as LinearLayout.LayoutParams).rightMargin = dp(8)
            return v
        }
        top.addView(gap(Ui.roundIconButton(this, p, R.drawable.ic_book, "আমার খাতা") {
            startActivity(Intent(this, KhataActivity::class.java))
        }))
        top.addView(gap(Ui.roundIconButton(this, p, R.drawable.ic_chat, "চ্যাট") {
            startActivity(Intent(this, ChatActivity::class.java))
        }))
        top.addView(Ui.roundIconButton(this, p, R.drawable.ic_sliders, "সেটিংস") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        root.addView(top)

        // update banner (hidden until a new version is found)
        updateCard = Ui.card(this, p)
        updateCard.visibility = View.GONE
        updateText = Ui.tv(this, "", 15f, p.text, true)
        updateCard.addView(updateText)
        updateBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        updateBar.max = 100
        updateBar.progressTintList = android.content.res.ColorStateList.valueOf(p.accent)
        updateBar.visibility = View.GONE
        updateCard.addView(updateBar, Ui.lp(8, this))
        updateBtn = Ui.primaryButton(this, p, "আপডেট করো") {}
        updateBtn.visibility = View.GONE
        updateCard.addView(updateBtn, Ui.lp(10, this))
        root.addView(updateCard, Ui.lp(16, this))

        // greeting
        greetView = Ui.tv(this, "", 15f, p.muted)
        root.addView(greetView, Ui.lp(22, this))
        val ask = Ui.tv(this, "আজ কী করতে পারি?", 28f, p.text, true)
        root.addView(ask, Ui.lp(2, this))

        // missing key notice
        keyNotice = Ui.tv(this, "আগে ⚙ সেটিংসে গিয়ে API key বসাও, তারপর Leo-কে ডাকতে পারবে।", 14f, p.warnFg, true)
        keyNotice.background = Ui.rounded(this, p.warnBg, 14f)
        keyNotice.setPadding(dp(14), dp(10), dp(14), dp(10))
        keyNotice.isClickable = true
        keyNotice.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        keyNotice.visibility = View.GONE
        root.addView(keyNotice, Ui.lp(14, this))

        // big mic
        val mic = MicView(this, p.dark, p.accent)
        mic.contentDescription = "Leo-কে বলো"
        mic.setOnClickListener { startActivity(Intent(this, AssistantActivity::class.java)) }
        val micLp = LinearLayout.LayoutParams(dp(230), dp(230))
        micLp.gravity = Gravity.CENTER_HORIZONTAL
        micLp.topMargin = dp(18)
        root.addView(mic, micLp)

        val hint = Ui.tv(this, "ট্যাপ করে বলো", 15f, p.muted)
        hint.gravity = Gravity.CENTER
        root.addView(hint, Ui.lp(6, this))

        // reminders
        root.addView(Ui.tv(this, "আসন্ন রিমাইন্ডার", 17f, p.text, true), Ui.lp(26, this))
        remindersBox = LinearLayout(this)
        remindersBox.orientation = LinearLayout.VERTICAL
        root.addView(remindersBox, Ui.lp(8, this))

        notesTitle = Ui.tv(this, "নোট", 17f, p.text, true)
        root.addView(notesTitle, Ui.lp(26, this))
        notesBox = LinearLayout(this)
        notesBox.orientation = LinearLayout.VERTICAL
        root.addView(notesBox, Ui.lp(8, this))

        habitTitle = Ui.tv(this, "অভ্যাস ও ওষুধ", 17f, p.text, true)
        root.addView(habitTitle, Ui.lp(26, this))
        habitBox = LinearLayout(this)
        habitBox.orientation = LinearLayout.VERTICAL
        root.addView(habitBox, Ui.lp(8, this))

        shopTitle = Ui.tv(this, "কেনাকাটা", 17f, p.text, true)
        root.addView(shopTitle, Ui.lp(26, this))
        shopBox = LinearLayout(this)
        shopBox.orientation = LinearLayout.VERTICAL
        root.addView(shopBox, Ui.lp(8, this))

        val sv = ScrollView(this)
        sv.background = Ui.screenBg(p)
        sv.isFillViewport = true
        sv.addView(root)
        setContentView(sv)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11)
        }
    }

    // ---------- auto update ----------

    private fun checkForUpdate() {
        if (checking || updating) return
        checking = true
        Thread {
            val info = try {
                Updater.check(this)
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                checking = false
                if (info != null && !isDestroyed) offerUpdate(info)
            }
        }.start()
    }

    private fun offerUpdate(info: Updater.Info) {
        updateText.text = "নতুন ভার্সন ${info.tag} পাওয়া গেছে"
        updateCard.visibility = View.VISIBLE
        updateBtn.visibility = View.VISIBLE
        updateBtn.setOnClickListener { startUpdate(info) }
        // start by itself once per app launch; if the user cancels, only the button restarts it
        if (autoTried != info.tag) {
            autoTried = info.tag
            startUpdate(info)
        }
    }

    private fun startUpdate(info: Updater.Info) {
        if (updating) return
        if (!packageManager.canRequestPackageInstalls()) {
            updateText.text = "আপডেটের জন্য একবার অনুমতি লাগবে: যে পেজ খুলছে সেখানে Leo-র জন্য \"এই উৎস থেকে অনুমতি দিন\" চালু করে ফিরে এসো।"
            startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
            )
            return
        }
        updating = true
        updateBtn.isEnabled = false
        updateBtn.alpha = 0.5f
        updateBar.progress = 0
        updateBar.visibility = View.VISIBLE
        updateText.text = "${info.tag} নামছে…"
        Thread {
            var error: String? = null
            try {
                Updater.downloadAndInstall(this, info) { pct ->
                    runOnUiThread {
                        updateText.text = "${info.tag} নামছে… ${Ui.bn(pct.toString())}%"
                        updateBar.progress = pct
                    }
                }
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                updating = false
                updateBtn.isEnabled = true
                updateBtn.alpha = 1f
                updateBar.visibility = View.GONE
                updateText.text = if (error == null) {
                    "নামানো শেষ। ইনস্টল নিশ্চিত করো (প্রয়োজন হলে)।"
                } else {
                    "আপডেট হয়নি: $error। আবার চাপো।"
                }
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        // the look changed from Settings (or the phone switched mode): rebuild
        if (Ui.pal(this).dark != p.dark) {
            recreate()
            return
        }
        ReminderStore.catchUp(this)
        greetView.text = Ui.greeting(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        keyNotice.visibility = if (Prefs.activeKey(this).isBlank()) View.VISIBLE else View.GONE
        checkForUpdate()

        remindersBox.removeAllViews()
        val list = ReminderStore.all(this).sortedBy { it.timeMillis }
        if (list.isEmpty()) {
            remindersBox.addView(Ui.tv(this, "কোনো রিমাইন্ডার নেই।", 15f, p.muted))
        } else {
            for (r in list) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(dp(14), dp(12), dp(14), dp(12))
                row.background = Ui.rounded(this, p.surface, 18f, p.border)

                val bell = FrameLayout(this)
                bell.background = Ui.rounded(this, p.tint, 12f)
                bell.addView(
                    Ui.icon(this, R.drawable.ic_bell, p.accent, 20),
                    FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
                )
                row.addView(bell, LinearLayout.LayoutParams(dp(40), dp(40)))

                val col = LinearLayout(this)
                col.orientation = LinearLayout.VERTICAL
                col.setPadding(dp(12), 0, 0, 0)
                col.addView(Ui.tv(this, (if (r.ring) "⏰ " else "") + r.title, 16f, p.text, true))
                col.addView(Ui.tv(this, Ui.whenText(r.timeMillis), 13f, p.muted))
                row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                remindersBox.addView(row, Ui.lp(8, this))
            }
        }

        notesBox.removeAllViews()
        val notes = NoteStore.all(this)
        notesTitle.visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
        for (n in notes) {
            val t = Ui.tv(this, n.text, 15f, p.text)
            t.setPadding(dp(14), dp(12), dp(14), dp(12))
            t.background = Ui.rounded(this, p.surface, 18f, p.border)
            t.setOnLongClickListener {
                NoteStore.remove(this, n.id)
                android.widget.Toast.makeText(this, "নোট মুছে ফেলা হয়েছে", android.widget.Toast.LENGTH_SHORT).show()
                onResume()
                true
            }
            notesBox.addView(t, Ui.lp(8, this))
        }

        shopBox.removeAllViews()
        val shop = ShoppingStore.all(this)
        shopTitle.visibility = if (shop.isEmpty()) View.GONE else View.VISIBLE
        for (si in shop) {
            val t = Ui.tv(this, (if (si.done) "✓  " else "○  ") + si.name, 15f, if (si.done) p.muted else p.text)
            if (si.done) t.paintFlags = t.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
            t.setPadding(dp(14), dp(12), dp(14), dp(12))
            t.background = Ui.rounded(this, p.surface, 18f, p.border)
            val id = si.id
            t.setOnClickListener {
                ShoppingStore.toggle(this, id)
                onResume()
            }
            t.setOnLongClickListener {
                ShoppingStore.remove(this, id)
                onResume()
                true
            }
            shopBox.addView(t, Ui.lp(8, this))
        }

        habitBox.removeAllViews()
        val habits = HabitStore.all(this)
        habitTitle.visibility = if (habits.isEmpty()) View.GONE else View.VISIBLE
        for (h in habits) {
            val done = HabitStore.isDone(h)
            val t = Ui.tv(this, (if (done) "✓  " else "○  ") + h.name, 15f, if (done) p.muted else p.text)
            t.setPadding(dp(14), dp(12), dp(14), dp(12))
            t.background = Ui.rounded(this, if (done) p.tint else p.surface, 18f, p.border)
            val hid = h.id
            t.setOnClickListener {
                HabitStore.toggle(this, hid)
                onResume()
            }
            t.setOnLongClickListener {
                HabitStore.removeId(this, hid)
                onResume()
                true
            }
            habitBox.addView(t, Ui.lp(8, this))
        }
    }
}
