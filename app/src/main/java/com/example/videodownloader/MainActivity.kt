package com.example.videodownloader

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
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
    private lateinit var searchBtn: Button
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

    @Volatile private var ready = false
    @Volatile private var pendingSearch = false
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
        browser.tab.setOnClickListener { showTab(3) }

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

        searchBtn.setOnClickListener { search() }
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
                autoUpdateIfNeeded()
                ready = true
                runOnUiThread {
                    setButtons(true)
                    statusText.text = "Ready"
                    if (pendingSearch) {
                        pendingSearch = false
                        search()
                    }
                }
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
        super.onBackPressed()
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
