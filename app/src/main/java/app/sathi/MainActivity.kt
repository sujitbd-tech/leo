package app.sathi

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Settings screen: put your API key here, give permissions, test. */
class MainActivity : Activity() {

    private lateinit var geminiKeyEdit: EditText
    private lateinit var geminiModelEdit: EditText
    private lateinit var keyEdit: EditText
    private lateinit var modelEdit: EditText
    private lateinit var providerSpinner: Spinner
    private lateinit var langSpinner: Spinner
    private val providerCodes = arrayOf("gemini", "claude")
    private lateinit var updateText: TextView
    private lateinit var updateBtn: Button
    private var updating = false
    private var checking = false
    private var autoTried = ""
    private lateinit var remindersView: TextView
    private val langCodes = arrayOf("bn-BD", "en-US")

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

        root.addView(text("Leo", 30f, true, "#1B8A5A"))
        root.addView(text("তোমার ব্যক্তিগত ভয়েস অ্যাসিস্ট্যান্ট", 15f, false, "#666666"))

        // ----- update banner (hidden until a new version is found) -----
        updateText = text("", 15f, true, "#B26A00")
        updateText.visibility = View.GONE
        root.addView(updateText)
        updateBtn = Button(this)
        updateBtn.text = "আপডেট করো"
        updateBtn.visibility = View.GONE
        root.addView(updateBtn)

        // ----- settings -----
        root.addView(text("১. Leo-র মস্তিষ্ক", 17f, true))
        providerSpinner = Spinner(this)
        providerSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            arrayOf("Gemini (ফ্রি)", "Claude (টাকা লাগে)")
        )
        providerSpinner.setSelection(providerCodes.indexOf(Prefs.provider(this)).coerceAtLeast(0))
        root.addView(providerSpinner)

        root.addView(text("Gemini API key (ফ্রি: aistudio.google.com)", 14f, false, "#666666"))
        geminiKeyEdit = EditText(this)
        geminiKeyEdit.hint = "AIza..."
        geminiKeyEdit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        geminiKeyEdit.setSingleLine(true)
        geminiKeyEdit.setText(Prefs.geminiKey(this))
        root.addView(geminiKeyEdit)

        root.addView(text("Gemini মডেল (না বুঝলে যেমন আছে তেমনই রাখো)", 14f, false, "#666666"))
        geminiModelEdit = EditText(this)
        geminiModelEdit.setSingleLine(true)
        geminiModelEdit.setText(Prefs.geminiModel(this))
        root.addView(geminiModelEdit)

        root.addView(text("Claude API key (ঐচ্ছিক, টাকা লাগে)", 14f, false, "#666666"))
        keyEdit = EditText(this)
        keyEdit.hint = "sk-ant-..."
        keyEdit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        keyEdit.setSingleLine(true)
        keyEdit.setText(Prefs.apiKey(this))
        root.addView(keyEdit)

        root.addView(text("Claude মডেল", 14f, false, "#666666"))
        modelEdit = EditText(this)
        modelEdit.setSingleLine(true)
        modelEdit.setText(Prefs.model(this))
        root.addView(modelEdit)

        root.addView(text("তুমি কোন ভাষায় বলবে?", 14f, false, "#666666"))
        langSpinner = Spinner(this)
        langSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            arrayOf("বাংলা", "English")
        )
        langSpinner.setSelection(langCodes.indexOf(Prefs.lang(this)).coerceAtLeast(0))
        root.addView(langSpinner)

        val save = Button(this)
        save.text = "সেভ করো"
        save.setOnClickListener {
            Prefs.setProvider(this, providerCodes[providerSpinner.selectedItemPosition])
            Prefs.setGeminiKey(this, geminiKeyEdit.text.toString())
            Prefs.setGeminiModel(this, geminiModelEdit.text.toString())
            Prefs.setApiKey(this, keyEdit.text.toString())
            Prefs.setModel(this, modelEdit.text.toString())
            Prefs.setLang(this, langCodes[langSpinner.selectedItemPosition])
            Toast.makeText(this, "সেভ হয়েছে ✅", Toast.LENGTH_SHORT).show()
        }
        root.addView(save)

        // ----- permissions -----
        root.addView(text("২. অনুমতি", 17f, true))
        val perm = Button(this)
        perm.text = "মাইক ও নোটিফিকেশনের অনুমতি দাও"
        perm.setOnClickListener {
            val list = ArrayList<String>()
            list.add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(list.toTypedArray(), 10)
        }
        root.addView(perm)

        // ----- test -----
        root.addView(text("৩. টেস্ট করো", 17f, true))
        val test = Button(this)
        test.text = "🎤  Leo কে ডাকো"
        test.setOnClickListener { startActivity(Intent(this, AssistantActivity::class.java)) }
        root.addView(test)

        // ----- how to add shortcut -----
        root.addView(text("৪. মাইক বাটন বসাও", 17f, true))
        root.addView(
            text(
                "• নোটিফিকেশন প্যানেল নামিয়ে ✏️ (Edit) চাপো, তারপর \"Leo\" টাইল টেনে ওপরে আনো।\n" +
                    "• হোম স্ক্রিনে ফাঁকা জায়গায় লং-প্রেস করো > Widgets > Leo।\n" +
                    "• অ্যাপ আইকন লং-প্রেস করলেও \"Leo কে বলো\" শর্টকাট পাবে।",
                15f, false, "#444444"
            )
        )

        // ----- reminders -----
        root.addView(text("আসন্ন রিমাইন্ডার", 17f, true))
        remindersView = text("", 15f, false, "#444444")
        root.addView(remindersView)

        val sv = ScrollView(this)
        sv.addView(root)
        setContentView(sv)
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
        checkForUpdate()
        val list = ReminderStore.all(this)
        val fmt = DateTimeFormatter.ofPattern("dd/MM  HH:mm")
        remindersView.text = if (list.isEmpty()) "কোনো রিমাইন্ডার নেই।" else list.joinToString("\n") {
            val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(it.timeMillis), ZoneId.systemDefault())
            "• ${t.format(fmt)}  —  ${it.title}"
        }
        remindersView.visibility = View.VISIBLE
    }
}
