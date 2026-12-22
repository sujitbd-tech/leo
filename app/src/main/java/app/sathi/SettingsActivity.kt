package app.sathi

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Settings page: brain choice, API keys (hidden), language, look, permissions, how to add the mic button. */
class SettingsActivity : Activity() {

    private lateinit var p: Pal
    private lateinit var geminiKeyEdit: EditText
    private lateinit var geminiModelEdit: EditText
    private lateinit var claudeKeyEdit: EditText
    private lateinit var claudeModelEdit: EditText
    private lateinit var geminiBox: LinearLayout
    private lateinit var claudeBox: LinearLayout
    private lateinit var micPill: TextView
    private lateinit var notifPill: TextView
    private lateinit var installPill: TextView
    private lateinit var batteryPill: TextView
    private lateinit var listenerPill: TextView

    private val providerCodes = arrayOf("gemini", "claude")
    private val langCodes = arrayOf("bn-BD", "en-US")
    private val themeCodes = arrayOf("system", "light", "dark")
    private var provider = "gemini"
    private var lang = "bn-BD"
    private var theme = "system"

    private fun dp(v: Int) = Ui.dp(this, v)

    private fun label(s: String): TextView {
        val t = Ui.tv(this, s, 13f, p.muted)
        t.setPadding(dp(2), 0, 0, 0)
        return t
    }

    private fun input(initial: String, hint: String): EditText {
        val e = EditText(this)
        e.setSingleLine(true)
        e.setText(initial)
        e.hint = hint
        e.setTextColor(p.text)
        e.setHintTextColor(p.muted)
        e.textSize = 15f
        e.setPadding(dp(14), dp(12), dp(14), dp(12))
        e.background = Ui.rounded(this, p.field, 14f, p.border)
        return e
    }

    /** a key field that shows dots, with an eye button to reveal it */
    private fun secretField(parent: LinearLayout, initial: String, hint: String): EditText {
        val row = FrameLayout(this)
        val e = input(initial, hint)
        e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        e.setPadding(dp(14), dp(12), dp(48), dp(12))
        row.addView(e, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val eye = Ui.icon(this, R.drawable.ic_eye, p.muted, 22)
        eye.contentDescription = "দেখাও / লুকাও"
        eye.isClickable = true
        eye.setOnClickListener {
            val hidden = (e.inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0
            e.inputType = if (hidden) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            eye.setImageResource(if (hidden) R.drawable.ic_eye_off else R.drawable.ic_eye)
            eye.setColorFilter(p.muted, android.graphics.PorterDuff.Mode.SRC_IN)
            e.setSelection(e.text.length)
        }
        row.addView(eye, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.END or Gravity.CENTER_VERTICAL).also {
            it.rightMargin = dp(14)
        })
        parent.addView(row, Ui.lp(6, this))
        return e
    }

    private fun pill(): TextView {
        val t = Ui.tv(this, "", 12f, p.okFg, true)
        t.setPadding(dp(12), dp(5), dp(12), dp(5))
        return t
    }

    private fun setPill(t: TextView, ok: Boolean) {
        t.text = if (ok) "চালু" else "দরকার"
        t.setTextColor(if (ok) p.okFg else p.warnFg)
        t.background = Ui.rounded(this, if (ok) p.okBg else p.warnBg, 20f)
    }

    private fun permRow(parent: LinearLayout, title: String, pill: TextView, onClick: () -> Unit) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(12), 0, dp(12))
        row.isClickable = true
        row.setOnClickListener { onClick() }
        row.addView(Ui.tv(this, title, 15f, p.text), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(pill)
        row.addView(Ui.icon(this, R.drawable.ic_chevron, p.muted, 18))
        parent.addView(row)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Ui.pal(this)
        Ui.styleWindow(this, p)

        provider = Prefs.provider(this)
        lang = Prefs.lang(this)
        theme = Prefs.themeMode(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(20), dp(20), dp(32))

        // top bar
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.addView(Ui.roundIconButton(this, p, R.drawable.ic_back, "পেছনে") { finish() })
        val title = Ui.tv(this, "সেটিংস", 24f, p.text, true)
        title.setPadding(dp(14), 0, 0, 0)
        bar.addView(title)
        root.addView(bar)

        // ---- brain card ----
        val brain = Ui.card(this, p)
        brain.addView(Ui.tv(this, "Leo-র মস্তিষ্ক", 17f, p.text, true))
        val seg = Ui.segmented(
            this, p, listOf("Gemini (ফ্রি)", "Claude"),
            providerCodes.indexOf(provider).coerceAtLeast(0)
        ) { i ->
            provider = providerCodes[i]
            showProvider()
        }
        brain.addView(seg, Ui.lp(12, this))

        geminiBox = LinearLayout(this)
        geminiBox.orientation = LinearLayout.VERTICAL
        geminiBox.addView(label("Gemini API key (ফ্রি: aistudio.google.com)"), Ui.lp(14, this))
        geminiKeyEdit = secretField(geminiBox, Prefs.geminiKey(this), "AIza...")
        geminiBox.addView(label("মডেল (না বুঝলে যেমন আছে তেমনই রাখো)"), Ui.lp(12, this))
        geminiModelEdit = input(Prefs.geminiModel(this), "gemini-...")
        geminiBox.addView(geminiModelEdit, Ui.lp(6, this))
        brain.addView(geminiBox)

        claudeBox = LinearLayout(this)
        claudeBox.orientation = LinearLayout.VERTICAL
        claudeBox.addView(label("Claude API key (ঐচ্ছিক, টাকা লাগে)"), Ui.lp(14, this))
        claudeKeyEdit = secretField(claudeBox, Prefs.apiKey(this), "sk-ant-...")
        claudeBox.addView(label("মডেল"), Ui.lp(12, this))
        claudeModelEdit = input(Prefs.model(this), "claude-...")
        claudeBox.addView(claudeModelEdit, Ui.lp(6, this))
        brain.addView(claudeBox)
        root.addView(brain, Ui.lp(18, this))
        showProvider()

        // ---- language + look + mic button card ----
        val general = Ui.card(this, p)
        general.addView(Ui.tv(this, "তুমি কোন ভাষায় বলবে?", 15f, p.text, true))
        general.addView(
            Ui.segmented(this, p, listOf("বাংলা", "English"), langCodes.indexOf(lang).coerceAtLeast(0)) { i ->
                lang = langCodes[i]
            },
            Ui.lp(10, this)
        )
        general.addView(Ui.tv(this, "চেহারা", 15f, p.text, true), Ui.lp(18, this))
        general.addView(
            Ui.segmented(this, p, listOf("সিস্টেম", "লাইট", "ডার্ক"), themeCodes.indexOf(theme).coerceAtLeast(0)) { i ->
                theme = themeCodes[i]
                saveAll()
                recreate()
            },
            Ui.lp(10, this)
        )
        root.addView(general, Ui.lp(14, this))

        val how = Ui.card(this, p)
        how.addView(Ui.tv(this, "মাইক বাটন বসাও", 17f, p.text, true))
        how.addView(
            Ui.tv(
                this,
                "• নোটিফিকেশন প্যানেল নামিয়ে ✏️ (Edit) চাপো, তারপর \"Leo\" টাইল টেনে ওপরে আনো।\n" +
                    "• হোম স্ক্রিনে ফাঁকা জায়গায় লং-প্রেস করো > Widgets > Leo (ছোট ১×১ বাটন)।\n" +
                    "• অ্যাপ আইকন লং-প্রেস করলেও \"Leo কে বলো\" শর্টকাট পাবে।",
                14f, p.muted
            ),
            Ui.lp(8, this)
        )
        root.addView(how, Ui.lp(14, this))

        // ---- permissions ----
        val perms = Ui.card(this, p)
        perms.addView(Ui.tv(this, "অনুমতি", 17f, p.text, true))
        micPill = pill()
        notifPill = pill()
        installPill = pill()
        batteryPill = pill()
        listenerPill = pill()
        permRow(perms, "মাইক", micPill) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
        }
        permRow(perms, "নোটিফিকেশন", notifPill) {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 12)
            }
        }
        permRow(perms, "অ্যাপ আপডেট ইনস্টল", installPill) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
            )
        }
        permRow(perms, "ব্যাকগ্রাউন্ডে চলতে দেওয়া (রিমাইন্ডারের জন্য জরুরি)", batteryPill) {
            try {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                )
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
        permRow(perms, "নোটিফিকেশন পড়া (গাড়ি চালানোর মোড)", listenerPill) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        root.addView(perms, Ui.lp(14, this))

        // save
        root.addView(Ui.primaryButton(this, p, "সেভ করো") {
            saveAll()
            Toast.makeText(this, "সেভ হয়েছে ✅", Toast.LENGTH_SHORT).show()
        }, Ui.lp(18, this))

        // version
        val ver = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
        val v = Ui.tv(this, "Leo v$ver", 13f, p.muted)
        v.gravity = Gravity.CENTER
        root.addView(v, Ui.lp(16, this))

        val sv = ScrollView(this)
        sv.background = Ui.screenBg(p)
        sv.addView(root)
        setContentView(sv)
    }

    private fun showProvider() {
        geminiBox.visibility = if (provider == "gemini") View.VISIBLE else View.GONE
        claudeBox.visibility = if (provider == "claude") View.VISIBLE else View.GONE
    }

    private fun saveAll() {
        Prefs.setProvider(this, provider)
        Prefs.setGeminiKey(this, geminiKeyEdit.text.toString())
        Prefs.setGeminiModel(this, geminiModelEdit.text.toString())
        Prefs.setApiKey(this, claudeKeyEdit.text.toString())
        Prefs.setModel(this, claudeModelEdit.text.toString())
        Prefs.setLang(this, lang)
        Prefs.setThemeMode(this, theme)
    }

    override fun onResume() {
        super.onResume()
        refreshPills()
    }

    private fun refreshPills() {
        val en = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: ""
        setPill(listenerPill, en.contains(packageName))
        setPill(micPill, checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        setPill(
            notifPill,
            Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
        setPill(installPill, packageManager.canRequestPackageInstalls())
        setPill(
            batteryPill,
            (getSystemService(POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(packageName)
        )
    }

    override fun onPause() {
        saveAll()
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshPills()
    }
}
