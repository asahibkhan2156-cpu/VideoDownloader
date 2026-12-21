package com.example.videodownloader

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    companion object {
        // Remote settings file (notice banner, forced update). Leave empty to disable.
        const val CONFIG_URL =
            "https://raw.githubusercontent.com/asahibkhan2156-cpu/VideoDownloader/main/config.json"
        const val FOLDER = "Ze.Downloader"
        const val DEFAULT_QUALITY = "720p - High quality"
    }

    private val optMap = HashMap<Int, Opt>()
    private val fileItems = ArrayList<FileItem>()
    private val rows = ArrayList<PlayRow>()

    private var currentUrl = ""
    private var currentTitle = ""
    private var currentThumb: String? = null

    private lateinit var downloadPage: View
    private lateinit var playPage: View
    private lateinit var settingsPage: View
    private lateinit var tabDownload: TextView
    private lateinit var tabPlay: TextView
    private lateinit var tabSettings: TextView

    private lateinit var noticeText: TextView
    private lateinit var urlInput: EditText
    private lateinit var searchBtn: View
    private lateinit var thumbView: ImageView
    private lateinit var titleText: TextView
    private lateinit var optionsGroup: RadioGroup
    private lateinit var downloadBtn: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView

    private lateinit var fileList: ListView
    private lateinit var emptyText: TextView
    private lateinit var playAdapter: PlayAdapter

    private lateinit var rowQuality: TextView
    private lateinit var browser: BrowserPage

    private val searchLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val d = r.data
            if (r.resultCode == RESULT_OK && d != null) {
                val kind = d.getStringExtra("kind") ?: ""
                val value = d.getStringExtra("value") ?: ""
                when (kind) {
                    "link" -> {
                        urlInput.setText(value)
                        if (ready) search() else pendingSearch = true
                    }
                    "query" -> openSite(
                        "https://m.youtube.com/results?search_query=" +
                            java.net.URLEncoder.encode(value, "UTF-8")
                    )
                    "site" -> openSite(value)
                }
            }
        }

    @Volatile private var ready = false
    @Volatile private var pendingSearch = false
    @Volatile private var retried = false
    private var lastClip = ""
    private var lastError = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        downloadPage = findViewById(R.id.downloadPage)
        playPage = findViewById(R.id.playPage)
        settingsPage = findViewById(R.id.settingsPage)
        tabDownload = findViewById(R.id.tabDownload)
        tabPlay = findViewById(R.id.tabPlay)
        tabSettings = findViewById(R.id.tabSettings)

        noticeText = findViewById(R.id.noticeText)
        urlInput = findViewById(R.id.urlInput)
        searchBtn = findViewById(R.id.searchBtn)
        thumbView = findViewById(R.id.thumbView)
        titleText = findViewById(R.id.titleText)
        optionsGroup = findViewById(R.id.optionsGroup)
        downloadBtn = findViewById(R.id.downloadBtn)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)

        fileList = findViewById(R.id.fileList)
        emptyText = findViewById(R.id.emptyText)
        rowQuality = findViewById(R.id.rowQuality)

        browser = BrowserPage(
            this,
            downloadPage.parent as android.view.ViewGroup,
            tabDownload.parent as android.widget.LinearLayout
        ) { url ->
            urlInput.setText(url)
            showTab(0)
            if (ready) {
                search()
            } else {
                pendingSearch = true
            }
        }
        browser.tab.visibility = View.GONE
        styleHome()

        playAdapter = PlayAdapter(this, rows)
        fileList.adapter = playAdapter
        fileList.setOnItemClickListener { _, _, pos, _ ->
            when (val r = rows[pos]) {
                is PlayRow.Saved -> openFile(r.item)
                is PlayRow.Download -> downloadMenu(r.task)
                is PlayRow.Header -> {
                }
            }
        }
        fileList.setOnItemLongClickListener { _, _, pos, _ ->
            val r = rows[pos]
            if (r is PlayRow.Saved) {
                fileMenu(r.item)
            } else if (r is PlayRow.Download) {
                downloadMenu(r.task)
            }
            true
        }
        DownloadManager.onChange = { rebuildRows() }
        DownloadManager.onFinished = { loadFiles() }
        progressBar.visibility = View.GONE

        statusText.setOnLongClickListener {
            if (lastError.isNotEmpty()) {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("details", lastError))
                Toast.makeText(this, "Details copied", Toast.LENGTH_SHORT).show()
            }
            true
        }

        tabDownload.setOnClickListener { showTab(0) }
        tabPlay.setOnClickListener { showTab(1) }
        tabSettings.setOnClickListener { showTab(2) }

        findViewById<View>(R.id.rowQuality).setOnClickListener { chooseDefaultQuality() }
        findViewById<View>(R.id.rowFolder).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Download folder")
                .setMessage("Files are saved in:\nDownloads/$FOLDER")
                .setPositiveButton("OK", null)
                .show()
        }
        findViewById<View>(R.id.rowUninstaller).setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
        findViewById<View>(R.id.rowShare).setOnClickListener { shareApp() }
        findViewById<View>(R.id.rowAbout).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Ze.Downloader")
                .setMessage("Version 1.0")
                .setPositiveButton("OK", null)
                .show()
        }

        buildOptions()
        updateQualityRow()
        setButtons(false)
        showTab(0)
        rebuildRows()

        searchBtn.setOnClickListener { onSearchClick() }
        urlInput.setOnClickListener { openSearchPage() }
        findViewById<View>(R.id.homeSearch).setOnClickListener { openSearchPage() }
        findViewById<View>(R.id.homeYoutube).setOnClickListener { openSite("https://m.youtube.com/") }
        findViewById<View>(R.id.homeMusic).setOnClickListener { openSite("https://music.youtube.com/") }
        findViewById<View>(R.id.homeMore).setOnClickListener { showMoreSites() }
        downloadBtn.setOnClickListener { confirmDownload() }

        handleIntent(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        thread {
            try {
                YoutubeDL.getInstance().init(application)
                FFmpeg.getInstance().init(application)
                ready = true
                runOnUiThread {
                    setButtons(true)
                    statusText.text = "Ready"
                    if (pendingSearch) {
                        pendingSearch = false
                        search()
                    }
                }
                autoUpdateIfNeeded()
            } catch (e: Exception) {
                runOnUiThread { showError("The app could not start. Please restart it.", e) }
            }
            val cfg = RemoteConfig.fetch(CONFIG_URL)
            if (cfg != null) {
                runOnUiThread { applyConfig(cfg) }
            }
        }
    }

    override fun onBackPressed() {
        if (browser.handleBack()) return
        if (browser.page.visibility == View.VISIBLE) {
            showTab(0)
            return
        }
        super.onBackPressed()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) checkClipboard()
    }

    private fun checkClipboard() {
        try {
            if (downloadPage.visibility != View.VISIBLE) return
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: return
            val link = Regex("https?://\\S+").find(text)?.value ?: return
            if (link == lastClip || link == currentUrl) return
            lastClip = link
            AlertDialog.Builder(this)
                .setTitle("Link copied")
                .setMessage(link.take(150))
                .setPositiveButton("Search") { _, _ ->
                    urlInput.setText(link)
                    if (ready) search() else pendingSearch = true
                }
                .setNegativeButton("Ignore", null)
                .show()
        } catch (_: Exception) {
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND && i.type == "text/plain") {
            val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val link = Regex("https?://\\S+").find(text)?.value ?: text.trim()
            urlInput.setText(link)
            showTab(0)
            if (ready) search() else pendingSearch = true
        }
    }
        // ---------- Remote config ----------

    private fun applyConfig(cfg: RemoteConfig) {
        if (cfg.notice.isNotBlank()) {
            noticeText.text = cfg.notice
            noticeText.visibility = View.VISIBLE
        } else {
            noticeText.visibility = View.GONE
        }

        val current = try {
            packageManager.getPackageInfo(packageName, 0).longVersionCode
        } catch (_: Exception) {
            0L
        }
        if (cfg.minVersion > current) {
            val b = AlertDialog.Builder(this)
                .setTitle("Update required")
                .setMessage("Please install the latest version of Ze.Downloader to continue.")
                .setCancelable(false)
            if (cfg.updateUrl.isNotBlank()) {
                b.setPositiveButton("Update") { _, _ ->
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(cfg.updateUrl)))
                    } catch (_: Exception) {
                    }
                    finish()
                }
            } else {
                b.setPositiveButton("OK") { _, _ -> finish() }
            }
            b.show()
        }
    }

    // ---------- Tabs ----------

    private fun showTab(i: Int) {
        downloadPage.visibility = if (i == 0) View.VISIBLE else View.GONE
        playPage.visibility = if (i == 1) View.VISIBLE else View.GONE
        settingsPage.visibility = if (i == 2) View.VISIBLE else View.GONE
        val on = 0xFFFFFFFF.toInt()
        val off = 0xFF888888.toInt()
        val sel = if (i == 3) 0 else i
        tabDownload.setTextColor(if (sel == 0) on else off)
        tabPlay.setTextColor(if (sel == 1) on else off)
        tabSettings.setTextColor(if (sel == 2) on else off)
        tabDownload.compoundDrawableTintList = ColorStateList.valueOf(if (sel == 0) on else off)
        tabPlay.compoundDrawableTintList = ColorStateList.valueOf(if (sel == 1) on else off)
        tabSettings.compoundDrawableTintList = ColorStateList.valueOf(if (sel == 2) on else off)
        browser.show(i == 3)
        if (i == 1) loadFiles()
    }

    // ---------- Home look ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun styleHome() {
        val bg = 0xFF181818.toInt()
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.setBackgroundDrawable(ColorDrawable(bg))
        (downloadPage.parent.parent as View).setBackgroundColor(bg)
        (tabDownload.parent as View).setBackgroundColor(bg)

        val col = (downloadPage as ScrollView).getChildAt(0) as LinearLayout
        val title = col.getChildAt(0) as TextView
        val bar = col.getChildAt(2) as LinearLayout
        val tabs = col.getChildAt(3) as LinearLayout

        col.removeView(tabs)
        col.addView(tabs, 0)
        (tabs.layoutParams as LinearLayout.LayoutParams).topMargin = 0
        (title.layoutParams as LinearLayout.LayoutParams).topMargin = dp(70)
        title.textSize = 40f
        (bar.layoutParams as LinearLayout.LayoutParams).topMargin = dp(36)

        val stroke = GradientDrawable()
        stroke.setColor(Color.TRANSPARENT)
        stroke.setStroke(dp(1), 0xFF666666.toInt())
        stroke.cornerRadius = dp(30).toFloat()
        bar.background = stroke
        (bar.getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(0xFF888888.toInt())

        urlInput.hint = "Search to download"
        urlInput.isFocusable = false
        urlInput.isCursorVisible = false

        val line = GradientDrawable()
        line.setColor(0xFFFFCC1D.toInt())
        val under = LayerDrawable(arrayOf(line))
        under.setLayerGravity(0, Gravity.BOTTOM)
        under.setLayerHeight(0, dp(2))
        val hs = findViewById<TextView>(R.id.homeSearch)
        hs.background = under
        hs.setTextColor(0xFFFFFFFF.toInt())
        findViewById<TextView>(R.id.homeYoutube).setTextColor(0xFF888888.toInt())
        findViewById<TextView>(R.id.homeMusic).setTextColor(0xFF888888.toInt())
        findViewById<TextView>(R.id.homeMore).setTextColor(0xFF888888.toInt())
    }

    private fun openSearchPage() {
        val i = Intent(this, SearchActivity::class.java)
        i.putExtra("text", urlInput.text.toString())
        searchLauncher.launch(i)
    }

    // ---------- Play tab ----------

    private fun loadFiles() {
        fileItems.clear()
        try {
            contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.SIZE,
                    MediaStore.Downloads.MIME_TYPE
                ),
                "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                arrayOf("Download/$FOLDER%"),
                "${MediaStore.Downloads.DATE_ADDED} DESC"
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE)
                while (c.moveToNext()) {
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(idCol)
                    )
                    fileItems.add(
                        FileItem(
                            uri,
                            c.getString(nameCol) ?: "file",
                            c.getLong(sizeCol),
                            c.getString(mimeCol) ?: "*/*"
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        rebuildRows()
    }

    private fun openFile(item: FileItem) {
        try {
            val i = Intent(Intent.ACTION_VIEW)
            i.setDataAndType(item.uri, item.mime)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(i)
        } catch (_: Exception) {
            Toast.makeText(this, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDelete(item: FileItem) {
        AlertDialog.Builder(this)
            .setTitle("Delete this file?")
            .setMessage(item.name)
            .setPositiveButton("Delete") { _, _ ->
                try {
                    contentResolver.delete(item.uri, null, null)
                } catch (_: Exception) {
                    Toast.makeText(this, "Could not delete the file", Toast.LENGTH_SHORT).show()
                }
                loadFiles()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- Settings ----------

    private fun updateQualityRow() {
        val label = getSharedPreferences("app", MODE_PRIVATE)
            .getString("defOpt", DEFAULT_QUALITY)
        rowQuality.text = "Default quality: $label"
    }

    private fun chooseDefaultQuality() {
        val all = Options.audio + Options.video
        val labels = all.map { it.label }.toTypedArray()
        val cur = getSharedPreferences("app", MODE_PRIVATE)
            .getString("defOpt", DEFAULT_QUALITY)
        AlertDialog.Builder(this)
            .setTitle("Default quality")
            .setSingleChoiceItems(labels, labels.indexOf(cur)) { d, which ->
                getSharedPreferences("app", MODE_PRIVATE).edit()
                    .putString("defOpt", labels[which]).apply()
                applyDefault(labels[which])
                updateQualityRow()
                d.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applyDefault(label: String) {
        for ((id, opt) in optMap) {
            if (opt.label == label) {
                optionsGroup.check(id)
                return
            }
        }
    }

    private fun shareApp() {
        Toast.makeText(this, "Preparing...", Toast.LENGTH_SHORT).show()
        thread {
            try {
                val dir = File(cacheDir, "share").apply { mkdirs() }
                val out = File(dir, "ZeDownloader.apk")
                File(applicationInfo.sourceDir).copyTo(out, overwrite = true)
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
                runOnUiThread {
                    val i = Intent(Intent.ACTION_SEND)
                    i.type = "application/vnd.android.package-archive"
                    i.putExtra(Intent.EXTRA_STREAM, uri)
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(i, "Share app"))
                }
            } catch (_: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Could not share the app", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
        // ---------- Updates and errors ----------

    private fun autoUpdateIfNeeded() {
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        val last = prefs.getLong("lastUpdate", 0L)
        if (System.currentTimeMillis() - last > 3L * 3600 * 1000) {
            silentUpdate()
        }
    }

    private fun silentUpdate(): Boolean {
        return try {
            YoutubeDL.getInstance()
                .updateYoutubeDL(application, YoutubeDL.UpdateChannel.STABLE)
            getSharedPreferences("app", MODE_PRIVATE).edit()
                .putLong("lastUpdate", System.currentTimeMillis()).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun showError(friendly: String, e: Exception) {
        lastError = friendly + "\n" + (e.message ?: e.toString())
        statusText.text = friendly + "\n(Long-press this message to copy the details)"
    }

    // ---------- Download page ----------

    private fun addHeader(text: String) {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 14f
        tv.setTextColor(0xFFFFCC1D.toInt())
        tv.setPadding(0, 24, 0, 8)
        optionsGroup.addView(tv)
    }

    private fun addOption(opt: Opt): Int {
        val rb = RadioButton(this)
        val id = View.generateViewId()
        rb.id = id
        rb.text = opt.label
        rb.textSize = 16f
        rb.setTextColor(0xFFFFFFFF.toInt())
        optionsGroup.addView(rb)
        optMap[id] = opt
        return id
    }

    private fun buildOptions() {
        addHeader("Music")
        Options.audio.forEach { addOption(it) }
        addHeader("Video")
        Options.video.forEach { addOption(it) }
        val def = getSharedPreferences("app", MODE_PRIVATE)
            .getString("defOpt", DEFAULT_QUALITY) ?: DEFAULT_QUALITY
        applyDefault(def)
    }

    private fun setButtons(enabled: Boolean) {
        searchBtn.isEnabled = enabled
        downloadBtn.isEnabled = enabled
        val a = if (enabled) 1f else 0.5f
        searchBtn.alpha = a
        downloadBtn.alpha = a
    }

    private fun onSearchClick() {
        val t = urlInput.text.toString().trim()
        if (t.isEmpty()) {
            openSearchPage()
            return
        }
        val isLink = t.startsWith("http://") || t.startsWith("https://") ||
            (t.contains(".") && !t.contains(" ") && t.length > 3)
        if (isLink) {
            if (!t.startsWith("http")) urlInput.setText("https://$t")
            search()
        } else {
            openSite(
                "https://m.youtube.com/results?search_query=" +
                    java.net.URLEncoder.encode(t, "UTF-8")
            )
        }
    }

    private fun openSite(url: String) {
        browser.open(url)
        showTab(3)
    }

    private fun showMoreSites() {
        openSearchPage()
    }

    private fun search() {
        val url = urlInput.text.toString().trim()
        if (url.isEmpty()) {
            statusText.text = "Paste a link first"
            return
        }
        if (!ready) {
            pendingSearch = true
            statusText.text = "Please wait..."
            return
        }

        setButtons(false)
        statusText.text = "Searching..."
        thumbView.visibility = View.GONE
        titleText.visibility = View.GONE
        optionsGroup.visibility = View.GONE
        downloadBtn.visibility = View.GONE

        thread {
            try {
                val request = YoutubeDLRequest(url)
                request.addOption("--no-playlist")
                request.addOption("--socket-timeout", "20")
                val info = YoutubeDL.getInstance().getInfo(request)
                val title = info.title ?: "Video"
                val thumbUrl = info.thumbnail

                val bmp = try {
                    if (thumbUrl != null) {
                        URL(thumbUrl).openStream().use { BitmapFactory.decodeStream(it) }
                    } else null
                } catch (_: Exception) {
                    null
                }

                runOnUiThread {
                    currentUrl = url
                    currentTitle = title
                    currentThumb = thumbUrl
                    if (bmp != null) {
                        thumbView.setImageBitmap(bmp)
                        thumbView.visibility = View.VISIBLE
                    }
                    titleText.text = title
                    titleText.visibility = View.VISIBLE
                    optionsGroup.visibility = View.VISIBLE
                    downloadBtn.visibility = View.VISIBLE
                    lastError = ""
                    retried = false
                    statusText.text = "Choose a quality and tap Download"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    showError("Could not load this video. Check the link and try again.", e)
                }
                if (!retried) {
                    retried = true
                    if (silentUpdate()) {
                        runOnUiThread {
                            statusText.text = "Engine updated. Trying again..."
                            search()
                        }
                    }
                } else {
                    retried = false
                }
            } finally {
                runOnUiThread { setButtons(true) }
            }
        }
    }

    // ---------- Downloads ----------

    private fun cleanName(s: String): String {
        return s.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), " ").trim()
    }

    private fun confirmDownload() {
        val opt = optMap[optionsGroup.checkedRadioButtonId]
        if (currentUrl.isEmpty() || opt == null) {
            statusText.text = "Choose a link and a quality"
            return
        }
        val input = EditText(this)
        input.setText(currentTitle)
        input.maxLines = 3
        AlertDialog.Builder(this)
            .setTitle("Save as (" + opt.label + ")")
            .setView(input)
            .setPositiveButton("Download") { _, _ ->
                val name = cleanName(input.text.toString()).ifEmpty { currentTitle }
                DownloadManager.add(this, currentUrl, name, currentThumb, opt)
                afterQueued()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun afterQueued() {
        Toast.makeText(this, "Added to Downloading", Toast.LENGTH_SHORT).show()
        thumbView.visibility = View.GONE
        titleText.visibility = View.GONE
        optionsGroup.visibility = View.GONE
        downloadBtn.visibility = View.GONE
        urlInput.setText("")
        statusText.text = "Added to Downloading. Paste another link to download more."
        rebuildRows()
    }

    private fun downloadMenu(t: DownloadTask) {
        if (t.status == DownloadTask.FAILED) {
            AlertDialog.Builder(this)
                .setTitle(t.title)
                .setMessage("This download failed.\n\n" + t.error.take(200))
                .setPositiveButton("Retry") { _, _ -> DownloadManager.retry(this, t) }
                .setNeutralButton("Remove") { _, _ -> DownloadManager.remove(t) }
                .setNegativeButton("Close", null)
                .show()
        } else {
            AlertDialog.Builder(this)
                .setTitle(t.title)
                .setMessage("Cancel this download?")
                .setPositiveButton("Cancel download") { _, _ -> DownloadManager.cancel(t) }
                .setNegativeButton("Keep", null)
                .show()
        }
    }

    private fun rebuildRows() {
        rows.clear()
        val tasks = DownloadManager.tasks
        if (tasks.isNotEmpty()) {
            rows.add(PlayRow.Header("Downloading (" + tasks.size + ")"))
            tasks.forEach { rows.add(PlayRow.Download(it)) }
        }
        if (fileItems.isNotEmpty()) {
            rows.add(PlayRow.Header("Downloaded"))
            fileItems.forEach { rows.add(PlayRow.Saved(it)) }
        }
        playAdapter.notifyDataSetChanged()
        emptyText.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        tabPlay.text = if (tasks.isNotEmpty()) "Play (" + tasks.size + ")" else "Play"
    }

    private fun fileMenu(item: FileItem) {
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setItems(arrayOf("Rename", "Delete")) { _, which ->
                if (which == 0) renameFile(item) else confirmDelete(item)
            }
            .show()
    }

    private fun renameFile(item: FileItem) {
        val dot = item.name.lastIndexOf('.')
        val ext = if (dot > 0) item.name.substring(dot) else ""
        val base = if (dot > 0) item.name.substring(0, dot) else item.name
        val input = EditText(this)
        input.setText(base)
        input.maxLines = 3
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val n = cleanName(input.text.toString())
                if (n.isNotEmpty()) {
                    try {
                        val v = ContentValues()
                        v.put(MediaStore.Downloads.DISPLAY_NAME, n + ext)
                        contentResolver.update(item.uri, v, null, null)
                    } catch (_: Exception) {
                        Toast.makeText(this, "Could not rename the file", Toast.LENGTH_SHORT).show()
                    }
                    loadFiles()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroy() {
        DownloadManager.onChange = null
        DownloadManager.onFinished = null
        super.onDestroy()
    }
}
