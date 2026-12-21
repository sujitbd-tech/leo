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
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/** Settings page: brain choice, API keys (hidden), language, permissions, how to add the mic button. */
class SettingsActivity : Activity() {

    private lateinit var geminiKeyEdit: EditText
    private lateinit var geminiModelEdit: EditText
    private lateinit var keyEdit: EditText
    private lateinit var modelEdit: EditText
    private lateinit var providerSpinner: Spinner
    private lateinit var langSpinner: Spinner
    private val providerCodes = arrayOf("gemini", "claude")
    private val langCodes = arrayOf("bn-BD", "en-US")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(20), dp(20), dp(32))

        fun text(s: String, size: Float, bold: Boolean = false, color: String = "#222222"): TextView {
            val t = TextView(this)
            t.text = s
            t.textSize = size
            t.setTextColor(Color.parseColor(color))
            if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
            t.setPadding(0, dp(12), 0, dp(4))
            return t
        }

        // a key field that shows dots, with a button to reveal it
        fun secretField(initial: String, hint: String): EditText {
            val e = EditText(this)
            e.hint = hint
            e.setSingleLine(true)
            e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            e.setText(initial)
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(e, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val eye = Button(this)
            eye.text = "দেখাও"
            eye.setOnClickListener {
                val hidden = (e.inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0
                e.inputType = if (hidden) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                eye.text = if (hidden) "লুকাও" else "দেখাও"
                e.setSelection(e.text.length)
            }
            row.addView(eye)
            root.addView(row)
            return e
        }

        // top bar
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        val back = Button(this)
        back.text = "←"
        back.setOnClickListener { finish() }
        bar.addView(back)
        val title = text("সেটিংস", 26f, true)
        title.setPadding(dp(12), 0, 0, 0)
        bar.addView(title)
        root.addView(bar)

        // brain
        root.addView(text("Leo-র মস্তিষ্ক", 17f, true))
        providerSpinner = Spinner(this)
        providerSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            arrayOf("Gemini (ফ্রি)", "Claude (টাকা লাগে)")
        )
        providerSpinner.setSelection(providerCodes.indexOf(Prefs.provider(this)).coerceAtLeast(0))
        root.addView(providerSpinner)

        root.addView(text("Gemini API key (ফ্রি: aistudio.google.com)", 14f, false, "#666666"))
        geminiKeyEdit = secretField(Prefs.geminiKey(this), "AIza...")

        root.addView(text("Gemini মডেল (না বুঝলে যেমন আছে তেমনই রাখো)", 14f, false, "#666666"))
        geminiModelEdit = EditText(this)
        geminiModelEdit.setSingleLine(true)
        geminiModelEdit.setText(Prefs.geminiModel(this))
        root.addView(geminiModelEdit)

        root.addView(text("Claude API key (ঐচ্ছিক, টাকা লাগে)", 14f, false, "#666666"))
        keyEdit = secretField(Prefs.apiKey(this), "sk-ant-...")

        root.addView(text("Claude মডেল", 14f, false, "#666666"))
        modelEdit = EditText(this)
        modelEdit.setSingleLine(true)
        modelEdit.setText(Prefs.model(this))
        root.addView(modelEdit)

        root.addView(text("তুমি কোন ভাষায় বলবে?", 14f, false, "#666666"))
        langSpinner = Spinner(this)
        langSpinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, arrayOf("বাংলা", "English")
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

        // permissions
        root.addView(text("অনুমতি", 17f, true))
        val perm = Button(this)
        perm.text = "মাইক ও নোটিফিকেশনের অনুমতি দাও"
        perm.setOnClickListener {
            val list = ArrayList<String>()
            list.add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(list.toTypedArray(), 10)
        }
        root.addView(perm)

        val install = Button(this)
        install.text = "অ্যাপ আপডেট ইনস্টলের অনুমতি"
        install.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
            )
        }
        root.addView(install)

        // how to add the mic button
        root.addView(text("মাইক বাটন বসাও", 17f, true))
        root.addView(
            text(
                "• নোটিফিকেশন প্যানেল নামিয়ে ✏️ (Edit) চাপো, তারপর \"Leo\" টাইল টেনে ওপরে আনো।\n" +
                    "• হোম স্ক্রিনে ফাঁকা জায়গায় লং-প্রেস করো > Widgets > Leo (ছোট ১×১ বাটন)।\n" +
                    "• অ্যাপ আইকন লং-প্রেস করলেও \"Leo কে বলো\" শর্টকাট পাবে।",
                15f, false, "#444444"
            )
        )

        // version
        val ver = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
        val v = text("Leo v$ver", 14f, false, "#888888")
        v.gravity = Gravity.CENTER
        root.addView(v)

        val sv = ScrollView(this)
        sv.addView(root)
        setContentView(sv)
    }
}
