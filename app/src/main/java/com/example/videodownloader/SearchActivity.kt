package com.example.videodownloader

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class SearchActivity : AppCompatActivity() {

    private class Site(val name: String, val url: String, val color: Int, val mark: String)

    private val bg = 0xFF181818.toInt()
    private val yellow = 0xFFFFCC1D.toInt()
    private val grey = 0xFF888888.toInt()
    private val white = 0xFFFFFFFF.toInt()

    private val builtIn = listOf(
        Site("YouTube", "https://m.youtube.com/", 0xFFE53935.toInt(), "\u25B6"),
        Site("Instagram", "https://www.instagram.com/", 0xFFC13584.toInt(), "IG"),
        Site("Facebook", "https://m.facebook.com/", 0xFF1877F2.toInt(), "f"),
        Site("TikTok", "https://www.tiktok.com/", 0xFF333333.toInt(), "\u266A"),
        Site("Twitter/X", "https://x.com/", 0xFF333333.toInt(), "X"),
        Site("Dailymotion", "https://www.dailymotion.com/", 0xFF1565C0.toInt(), "d"),
        Site("Vimeo", "https://vimeo.com/", 0xFF1AB7EA.toInt(), "V")
    )

    private val hot = listOf(
        "new songs", "naat sharif", "cricket highlights",
        "funny videos", "cooking recipes", "quran recitation"
    )

    private lateinit var root: LinearLayout
    private var inSites = false
    private var prefill = ""

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        prefill = intent.getStringExtra("text") ?: ""
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(bg)
        root.fitsSystemWindows = true
        setContentView(root)
        showSearch()
    }

    override fun onBackPressed() {
        if (inSites) {
            showSearch()
        } else {
            super.onBackPressed()
        }
    }

    private fun finishWith(kind: String, value: String) {
        val i = Intent()
        i.putExtra("kind", kind)
        i.putExtra("value", value)
        setResult(RESULT_OK, i)
        finish()
    }

    private fun roundBg(color: Int, radiusDp: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(radiusDp).toFloat()
        return g
    }

    private fun circle(color: Int, mark: String, markColor: Int, sizeDp: Int): TextView {
        val t = TextView(this)
        t.text = mark
        t.gravity = Gravity.CENTER
        t.setTextColor(markColor)
        t.setTypeface(null, Typeface.BOLD)
        t.textSize = (sizeDp / 3).toFloat()
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(color)
        t.background = g
        t.layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        return t
    }

    private fun backArrow(): TextView {
        val b = TextView(this)
        b.text = "\u2190"
        b.textSize = 28f
        b.setTextColor(white)
        b.setPadding(dp(16), dp(8), dp(16), dp(8))
        b.setOnClickListener { onBackPressed() }
        return b
    }

    // ---------- Search page ----------

    private fun showSearch() {
        inSites = false
        root.removeAllViews()

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(dp(8), dp(10), dp(16), dp(10))
        top.addView(backArrow())

        val edit = EditText(this)
        edit.hint = "Search to download"
        edit.setHintTextColor(grey)
        edit.setTextColor(white)
        edit.textSize = 17f
        edit.setSingleLine(true)
        edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        edit.imeOptions = EditorInfo.IME_ACTION_SEARCH
        edit.background = roundBg(0xFF333333.toInt(), 12)
        edit.setPadding(dp(14), dp(12), dp(14), dp(12))
        if (prefill.isNotEmpty()) {
            edit.setText(prefill)
            edit.selectAll()
        }
        edit.setOnEditorActionListener { _, _, _ ->
            submit(edit.text.toString())
            true
        }
        top.addView(edit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(top)

        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(20), dp(20), dp(20))
        scroll.addView(col)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        col.addView(label("Hot searches"))
        var row: LinearLayout? = null
        for ((i, h) in hot.withIndex()) {
            if (i % 2 == 0) {
                row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = dp(12)
                col.addView(row, lp)
            }
            val chip = TextView(this)
            chip.text = h
            chip.textSize = 17f
            chip.setTextColor(white)
            chip.background = roundBg(0xFF2A2A2A.toInt(), 22)
            chip.setPadding(dp(18), dp(10), dp(18), dp(10))
            chip.setOnClickListener { finishWith("query", h) }
            val clp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            clp.rightMargin = dp(12)
            row?.addView(chip, clp)
        }

        val sitesLabel = label("View sites")
        (sitesLabel.layoutParams as LinearLayout.LayoutParams).topMargin = dp(28)
        col.addView(sitesLabel)

        val sitesRow = LinearLayout(this)
        sitesRow.orientation = LinearLayout.HORIZONTAL
        val srlp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        srlp.topMargin = dp(16)
        col.addView(sitesRow, srlp)

        for (s in builtIn.take(4)) {
            sitesRow.addView(siteCell(s.name, s.color, s.mark, white) { finishWith("site", s.url) })
        }
        sitesRow.addView(siteCell("View all", yellow, "\u2022\u2022\u2022", 0xFF000000.toInt()) {
            showSites()
        })

        edit.requestFocus()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    private fun label(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 18f
        t.setTextColor(grey)
        t.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return t
    }

    private fun siteCell(
        name: String,
        color: Int,
        mark: String,
        markColor: Int,
        onClick: () -> Unit
    ): LinearLayout {
        val cell = LinearLayout(this)
        cell.orientation = LinearLayout.VERTICAL
        cell.gravity = Gravity.CENTER_HORIZONTAL
        cell.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val c = circle(color, mark, markColor, 56)
        cell.addView(c)
        val tv = TextView(this)
        tv.text = name
        tv.textSize = 14f
        tv.setTextColor(grey)
        tv.gravity = Gravity.CENTER
        tv.setPadding(0, dp(8), 0, 0)
        cell.addView(tv)
        cell.setOnClickListener { onClick() }
        return cell
    }

    private fun submit(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val isLink = t.startsWith("http://") || t.startsWith("https://") ||
            (t.contains(".") && !t.contains(" ") && t.length > 3)
        if (isLink) {
            finishWith("link", if (t.startsWith("http")) t else "https://$t")
        } else {
            finishWith("query", t)
        }
    }
        // ---------- Sites page ----------

    private fun customSites(): MutableList<Site> {
        val out = ArrayList<Site>()
        val raw = getSharedPreferences("app", MODE_PRIVATE).getString("customSites", "") ?: ""
        for (line in raw.split("\n")) {
            val p = line.split("\t")
            if (p.size == 2 && p[0].isNotBlank() && p[1].isNotBlank()) {
                out.add(Site(p[0], p[1], 0xFF555555.toInt(), p[0].take(1).uppercase()))
            }
        }
        return out
    }

    private fun saveCustom(list: List<Site>) {
        val raw = list.joinToString("\n") { it.name + "\t" + it.url }
        getSharedPreferences("app", MODE_PRIVATE).edit().putString("customSites", raw).apply()
    }

    private fun showSites() {
        inSites = true
        root.removeAllViews()

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(dp(8), dp(10), dp(8), dp(10))
        top.addView(backArrow())
        val title = TextView(this)
        title.text = "Sites"
        title.textSize = 22f
        title.setTypeface(null, Typeface.BOLD)
        title.setTextColor(white)
        top.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val plus = TextView(this)
        plus.text = "+"
        plus.textSize = 32f
        plus.setTextColor(white)
        plus.setPadding(dp(16), 0, dp(16), 0)
        plus.setOnClickListener { addSiteDialog() }
        top.addView(plus)
        root.addView(top)

        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        scroll.addView(col)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        for (s in builtIn) {
            col.addView(siteRow(s, false))
        }
        for (s in customSites()) {
            col.addView(siteRow(s, true))
        }
    }

    private fun siteRow(s: Site, custom: Boolean): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(16), dp(12), dp(16), dp(12))
        row.addView(circle(s.color, s.mark, white, 48))
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.setPadding(dp(16), 0, 0, 0)
        val n = TextView(this)
        n.text = s.name
        n.textSize = 17f
        n.setTextColor(white)
        val u = TextView(this)
        u.text = s.url
        u.textSize = 14f
        u.setTextColor(grey)
        u.setSingleLine(true)
        texts.addView(n)
        texts.addView(u)
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.setOnClickListener { finishWith("site", s.url) }
        if (custom) {
            row.setOnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle(s.name)
                    .setMessage("Remove this site?")
                    .setPositiveButton("Remove") { _, _ ->
                        val list = customSites()
                        list.removeAll { it.url == s.url && it.name == s.name }
                        saveCustom(list)
                        showSites()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
                true
            }
        }
        return row
    }

    private fun addSiteDialog() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        val name = EditText(this)
        name.hint = "Name"
        name.setSingleLine(true)
        val link = EditText(this)
        link.hint = "https://example.com"
        link.setSingleLine(true)
        link.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        box.addView(name)
        box.addView(link)
        AlertDialog.Builder(this)
            .setTitle("Add site")
            .setView(box)
            .setPositiveButton("Add") { _, _ ->
                val n = name.text.toString().replace("\t", " ").replace("\n", " ").trim()
                var u = link.text.toString().replace("\t", "").replace("\n", "").trim()
                if (n.isNotEmpty() && u.isNotEmpty()) {
                    if (!u.startsWith("http")) u = "https://$u"
                    val list = customSites()
                    list.add(Site(n, u, 0xFF555555.toInt(), n.take(1).uppercase()))
                    saveCustom(list)
                    showSites()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
