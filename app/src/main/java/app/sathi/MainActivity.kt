package app.sathi

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Home screen: big mic button, upcoming reminders, update banner. Keys and options live in Settings. */
class MainActivity : Activity() {

    private lateinit var updateText: TextView
    private lateinit var updateBtn: Button
    private lateinit var keyNotice: TextView
    private lateinit var remindersView: TextView
    private var updating = false
    private var checking = false
    private var autoTried = ""

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(24), dp(20), dp(32))

        fun text(s: String, size: Float, bold: Boolean = false, color: String = "#222222"): TextView {
            val t = TextView(this)
            t.text = s
            t.textSize = size
            t.setTextColor(Color.parseColor(color))
            if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
            t.setPadding(0, dp(12), 0, dp(4))
            return t
        }

        // top row: name + settings
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val name = text("Leo", 30f, true, "#1B8A5A")
        top.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val gear = Button(this)
        gear.text = "⚙ সেটিংস"
        gear.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        top.addView(gear)
        root.addView(top)

        root.addView(text("তোমার ব্যক্তিগত ভয়েস অ্যাসিস্ট্যান্ট", 15f, false, "#666666"))

        // update banner (hidden until a new version is found)
        updateText = text("", 15f, true, "#B26A00")
        updateText.visibility = View.GONE
        root.addView(updateText)
        updateBtn = Button(this)
        updateBtn.text = "আপডেট করো"
        updateBtn.visibility = View.GONE
        root.addView(updateBtn)

        // missing key notice
        keyNotice = text("আগে ⚙ সেটিংসে গিয়ে API key বসাও, তারপর Leo-কে ডাকতে পারবে।", 15f, true, "#B00020")
        keyNotice.visibility = View.GONE
        root.addView(keyNotice)

        root.addView(text("শুভ দিন! আজ কী করতে পারি?", 22f, true))

        // big mic button
        val mic = Button(this)
        mic.text = "🎤"
        mic.textSize = 52f
        mic.setTextColor(Color.WHITE)
        val circle = GradientDrawable()
        circle.shape = GradientDrawable.OVAL
        circle.setColor(Color.parseColor("#1B8A5A"))
        mic.background = circle
        mic.setOnClickListener { startActivity(Intent(this, AssistantActivity::class.java)) }
        val micLp = LinearLayout.LayoutParams(dp(150), dp(150))
        micLp.gravity = Gravity.CENTER_HORIZONTAL
        micLp.topMargin = dp(24)
        root.addView(mic, micLp)

        val hint = text("ট্যাপ করে বলো", 15f, false, "#666666")
        hint.gravity = Gravity.CENTER
        root.addView(hint)

        root.addView(text("আসন্ন রিমাইন্ডার", 17f, true))
        remindersView = text("", 15f, false, "#444444")
        root.addView(remindersView)

        val sv = ScrollView(this)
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
        updateText.text = "🔄 নতুন ভার্সন ${info.tag} পাওয়া গেছে"
        updateText.visibility = View.VISIBLE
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
        updateText.text = "⬇️ ${info.tag} নামছে…"
        Thread {
            var error: String? = null
            try {
                Updater.downloadAndInstall(this, info) { p ->
                    runOnUiThread { updateText.text = "⬇️ ${info.tag} নামছে… $p%" }
                }
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                updating = false
                updateBtn.isEnabled = true
                updateText.text = if (error == null) {
                    "✅ নামানো শেষ। ইনস্টল নিশ্চিত করো (প্রয়োজন হলে)।"
                } else {
                    "আপডেট হয়নি: $error। আবার চাপো।"
                }
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        keyNotice.visibility = if (Prefs.activeKey(this).isBlank()) View.VISIBLE else View.GONE
        checkForUpdate()
        val list = ReminderStore.all(this)
        val fmt = DateTimeFormatter.ofPattern("dd/MM  HH:mm")
        remindersView.text = if (list.isEmpty()) "কোনো রিমাইন্ডার নেই।" else list.joinToString("\n") {
            val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(it.timeMillis), ZoneId.systemDefault())
            "• ${t.format(fmt)}  —  ${it.title}"
        }
    }
}
