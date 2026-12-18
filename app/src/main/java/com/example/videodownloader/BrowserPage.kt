package com.example.videodownloader

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import java.net.URLEncoder
import java.util.Collections

class BrowserPage(
    private val ctx: Context,
    container: ViewGroup,
    tabBar: LinearLayout,
    private val onPick: (String) -> Unit
) {
    val page = LinearLayout(ctx)
    val tab = TextView(ctx)
    private val web = WebView(ctx)
    private val address = EditText(ctx)
    private val dlBtn = Button(ctx)
    private val found = Collections.synchronizedList(ArrayList<String>())
    private var loaded = false

    private val yellow = 0xFFFFCC1D.toInt()
    private val grey = 0xFF888888.toInt()

    private fun dp(v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    init {
        // Tab button in the bottom bar
        tab.text = "Browser"
        tab.gravity = Gravity.CENTER
        tab.textSize = 11f
        tab.compoundDrawablePadding = dp(2)
        tab.setPadding(0, dp(8), 0, dp(6))
        tab.setCompoundDrawablesWithIntrinsicBounds(
            null, ctx.getDrawable(R.drawable.ic_globe), null, null
        )
        tab.compoundDrawableTintList = ColorStateList.valueOf(grey)
        tab.setTypeface(null, Typeface.BOLD)
        tab.setTextColor(grey)
        tabBar.addView(
            tab,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )

        // Page
        page.orientation = LinearLayout.VERTICAL
        page.setBackgroundColor(0xFF000000.toInt())
        page.visibility = View.GONE

        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(dp(8), dp(8), dp(8), dp(8))

        address.hint = "Search or type a website"
        address.setTextColor(0xFFFFFFFF.toInt())
        address.setHintTextColor(grey)
        address.setSingleLine(true)
        address.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        address.imeOptions = EditorInfo.IME_ACTION_GO
        address.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER)
            ) {
                go()
                true
            } else {
                false
            }
        }
        bar.addView(address, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val goBtn = Button(ctx)
        goBtn.text = "Go"
        goBtn.setTextColor(0xFF000000.toInt())
        goBtn.backgroundTintList = ColorStateList.valueOf(yellow)
        goBtn.setOnClickListener { go() }
        bar.addView(
            goBtn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        page.addView(bar)

        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val u = request?.url?.toString()
                if (u != null && isMedia(u) && !found.contains(u)) {
                    found.add(u)
                    web.post { updateButton() }
                }
                return null
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                found.clear()
                updateButton()
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                if (url != null) address.setText(url)
            }
        }
        page.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        dlBtn.text = "Download this video"
        dlBtn.setTextColor(0xFF000000.toInt())
        dlBtn.backgroundTintList = ColorStateList.valueOf(yellow)
        dlBtn.setOnClickListener { choose() }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(dp(12), dp(8), dp(12), dp(8))
        page.addView(dlBtn, lp)

        container.addView(
            page,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    fun show(on: Boolean) {
        page.visibility = if (on) View.VISIBLE else View.GONE
        tab.setTextColor(if (on) yellow else grey)
        tab.compoundDrawableTintList = ColorStateList.valueOf(if (on) yellow else grey)
        if (on && !loaded) {
            loaded = true
            web.loadUrl("https://www.google.com")
        }
    }

    fun open(url: String) {
        loaded = true
        web.loadUrl(url)
    }

    fun handleBack(): Boolean {
        if (page.visibility == View.VISIBLE && web.canGoBack()) {
            web.goBack()
            return true
        }
        return false
    }

    private fun isMedia(u: String): Boolean {
        val p = u.substringBefore('?').lowercase()
        return p.endsWith(".mp4") || p.endsWith(".m3u8") || p.endsWith(".webm") ||
            p.endsWith(".mpd") || p.endsWith(".mp3") || p.endsWith(".m4a")
    }

    private fun updateButton() {
        val n = found.size
        dlBtn.text = if (n > 0) "Download this video ($n found)" else "Download this video"
    }

    private fun go() {
        var t = address.text.toString().trim()
        if (t.isEmpty()) return
        t = if (t.startsWith("http://") || t.startsWith("https://")) {
            t
        } else if (t.contains(".") && !t.contains(" ")) {
            "https://$t"
        } else {
            "https://www.google.com/search?q=" + URLEncoder.encode(t, "UTF-8")
        }
        web.loadUrl(t)
        web.requestFocus()
        try {
            val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(address.windowToken, 0)
        } catch (_: Exception) {
        }
    }

    private fun choose() {
        val pageUrl = web.url
        if (pageUrl.isNullOrBlank() || pageUrl == "about:blank") {
            Toast.makeText(ctx, "Open a page first", Toast.LENGTH_SHORT).show()
            return
        }
        val items = ArrayList<String>()
        items.add(pageUrl)
        synchronized(found) { items.addAll(found) }
        if (items.size == 1) {
            onPick(pageUrl)
            return
        }
        val labels = items.mapIndexed { i, u ->
            if (i == 0) {
                "This page"
            } else {
                "Video file: " + u.substringBefore('?').substringAfterLast('/').take(40)
            }
        }.toTypedArray()
        AlertDialog.Builder(ctx)
            .setTitle("Choose what to download")
            .setItems(labels) { _, which -> onPick(items[which]) }
            .show()
    }
}
