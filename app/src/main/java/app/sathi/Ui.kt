package app.sathi

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Colors for the two looks: light (clean green) and dark (night orb). */
class Pal(val dark: Boolean) {
    private fun c(s: String) = Color.parseColor(s)

    val bg = c(if (dark) "#0B1020" else "#F4FAF6")
    val bg2 = c(if (dark) "#101A38" else "#F4FAF6")
    val surface = c(if (dark) "#0FFFFFFF" else "#FFFFFF")
    val border = c(if (dark) "#1FFFFFFF" else "#D5E6DB")
    val text = c(if (dark) "#EAF0FF" else "#0F2A1D")
    val muted = c(if (dark) "#A3B0D0" else "#45584D")
    val accent = c(if (dark) "#2DD4BF" else "#167A50")
    val onAccent = c(if (dark) "#06231F" else "#FFFFFF")
    val field = c(if (dark) "#12FFFFFF" else "#F4FAF6")
    val track = c(if (dark) "#14FFFFFF" else "#EAF3ED")
    val segSel = if (dark) accent else c("#FFFFFF")
    val segSelText = if (dark) onAccent else c("#167A50")
    val okBg = c(if (dark) "#2E2DD4BF" else "#DCEFE3")
    val okFg = c(if (dark) "#7CF0DE" else "#0F5A38")
    val warnBg = c(if (dark) "#2EFBBF24" else "#FDEBC8")
    val warnFg = c(if (dark) "#FCD34D" else "#7A4A00")
    val errFg = c(if (dark) "#FF9AA2" else "#B00020")
    val tint = c(if (dark) "#262DD4BF" else "#DCEFE3")
    val sheet = c(if (dark) "#101A38" else "#FFFFFF")
}

object Ui {
    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    fun pal(c: Context): Pal {
        val dark = when (Prefs.themeMode(c)) {
            "dark" -> true
            "light" -> false
            else -> (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }
        return Pal(dark)
    }

    fun rounded(c: Context, fill: Int, radiusDp: Float, stroke: Int? = null): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(fill)
        d.cornerRadius = radiusDp * c.resources.displayMetrics.density
        if (stroke != null) d.setStroke(dp(c, 1), stroke)
        return d
    }

    fun oval(fill: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        d.setColor(fill)
        return d
    }

    fun screenBg(p: Pal): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(p.bg, p.bg2))

    /** Paint the status bar / navigation bar / window to match the look. */
    @Suppress("DEPRECATION")
    fun styleWindow(a: Activity, p: Pal) {
        a.window.setBackgroundDrawable(ColorDrawable(p.bg))
        a.window.statusBarColor = p.bg
        a.window.navigationBarColor = p.bg2
        var f = a.window.decorView.systemUiVisibility
        f = if (p.dark) {
            f and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        } else {
            f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        if (Build.VERSION.SDK_INT >= 26) {
            f = if (p.dark) {
                f and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            } else {
                f or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
        }
        a.window.decorView.systemUiVisibility = f
    }

    fun tv(c: Context, s: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(c)
        t.text = s
        t.textSize = sizeSp
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
        return t
    }

    fun icon(c: Context, res: Int, tint: Int, sizeDp: Int): ImageView {
        val iv = ImageView(c)
        iv.setImageResource(res)
        iv.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        iv.layoutParams = LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp))
        return iv
    }

    /** Round button holding an icon. */
    fun roundIconButton(c: Context, p: Pal, res: Int, desc: String, onClick: () -> Unit): android.widget.FrameLayout {
        val f = android.widget.FrameLayout(c)
        f.background = rounded(c, p.surface, 23f, p.border)
        f.isClickable = true
        f.isFocusable = true
        f.contentDescription = desc
        val iv = icon(c, res, p.text, 22)
        f.addView(iv, android.widget.FrameLayout.LayoutParams(dp(c, 22), dp(c, 22), Gravity.CENTER))
        f.setOnClickListener { onClick() }
        f.layoutParams = LinearLayout.LayoutParams(dp(c, 46), dp(c, 46))
        return f
    }

    fun card(c: Context, p: Pal): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14))
        l.background = rounded(c, p.surface, 22f, p.border)
        return l
    }

    fun lp(top: Int, c: Context): LinearLayout.LayoutParams {
        val l = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        l.topMargin = dp(c, top)
        return l
    }

    fun primaryButton(c: Context, p: Pal, label: String, onClick: () -> Unit): TextView {
        val t = tv(c, label, 17f, p.onAccent, true)
        t.gravity = Gravity.CENTER
        t.background = rounded(c, p.accent, 16f)
        t.isClickable = true
        t.isFocusable = true
        t.setOnClickListener { onClick() }
        t.minimumHeight = dp(c, 52)
        return t
    }

    fun segmented(
        c: Context, p: Pal, options: List<String>, selected: Int, textSp: Float = 15f, onChange: (Int) -> Unit
    ): LinearLayout {
        val box = LinearLayout(c)
        box.orientation = LinearLayout.HORIZONTAL
        box.setPadding(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4))
        box.background = rounded(c, p.track, 14f)
        val views = ArrayList<TextView>()
        fun style(sel: Int) {
            for ((i, v) in views.withIndex()) {
                if (i == sel) {
                    v.background = rounded(c, p.segSel, 11f)
                    v.setTextColor(p.segSelText)
                    v.setTypeface(null, Typeface.BOLD)
                } else {
                    v.background = null
                    v.setTextColor(p.muted)
                    v.setTypeface(null, Typeface.NORMAL)
                }
            }
        }
        for ((i, o) in options.withIndex()) {
            val t = TextView(c)
            t.text = o
            t.textSize = textSp
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(c, 10), 0, dp(c, 10))
            t.isClickable = true
            t.isFocusable = true
            t.setOnClickListener {
                style(i)
                onChange(i)
            }
            views.add(t)
            box.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        style(selected)
        return box
    }

    // ---- Bangla helpers ----

    fun bn(s: String): String {
        val digits = "০১২৩৪৫৬৭৮৯"
        val sb = StringBuilder()
        for (ch in s) sb.append(if (ch in '0'..'9') digits[ch - '0'] else ch)
        return sb.toString()
    }

    fun period(hour: Int): String = when (hour) {
        in 4..5 -> "ভোর"
        in 6..11 -> "সকাল"
        in 12..14 -> "দুপুর"
        in 15..17 -> "বিকেল"
        in 18..19 -> "সন্ধ্যা"
        else -> "রাত"
    }

    fun greeting(hour: Int): String = "শুভ " + period(hour)

    /** e.g. "আগামীকাল · সকাল ৮:০০" */
    fun whenText(ms: Long): String {
        val zone = java.time.ZoneId.systemDefault()
        val t = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), zone)
        val today = java.time.LocalDate.now(zone)
        val d = t.toLocalDate()
        val day = when {
            d == today -> "আজ"
            d == today.plusDays(1) -> "আগামীকাল"
            else -> bn(String.format("%02d/%02d", d.dayOfMonth, d.monthValue))
        }
        val h12 = if (t.hour % 12 == 0) 12 else t.hour % 12
        return day + " · " + period(t.hour) + " " + bn(String.format("%d:%02d", h12, t.minute))
    }
}
