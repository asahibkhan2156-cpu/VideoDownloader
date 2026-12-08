package com.example.videodownloader

import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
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

    // true karne par asli error dikhta hai (sirf aapke testing ke liye)
    private val showDetails = false

    data class Opt(
        val label: String,
        val isAudio: Boolean,
        val height: Int = 0,
        val audioFormat: String = "",
        val quality: String = ""
    )

    data class FileItem(val uri: Uri, val name: String, val size: Long, val mime: String)

    private val audioOpts = listOf(
        Opt("M4A (128K) - Fast", true, audioFormat = "m4a"),
        Opt("MP3 70K - Low", true, audioFormat = "mp3", quality = "70K"),
        Opt("MP3 128K", true, audioFormat = "mp3", quality = "128K"),
        Opt("MP3 160K", true, audioFormat = "mp3", quality = "160K"),
        Opt("MP3 320K - Slow", true, audioFormat = "mp3", quality = "320K")
    )

    private val videoOpts = listOf(
        Opt("144p - Low", false, height = 144),
        Opt("240p", false, height = 240),
        Opt("360p", false, height = 360),
        Opt("480p", false, height = 480),
        Opt("720p - High quality", false, height = 720),
        Opt("1080p - Full HD", false, height = 1080)
    )

    private val optMap = HashMap<Int, Opt>()
    private val fileItems = ArrayList<FileItem>()

    private lateinit var downloadPage: View
    private lateinit var playPage: View
    private lateinit var settingsPage: View
    private lateinit var tabDownload: TextView
    private lateinit var tabPlay: TextView
    private lateinit var tabSettings: TextView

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
    private lateinit var fileAdapter: ArrayAdapter<String>

    private lateinit var rowQuality: TextView

    @Volatile private var ready = false
    @Volatile private var pendingSearch = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        downloadPage = findViewById(R.id.downloadPage)
        playPage = findViewById(R.id.playPage)
        settingsPage = findViewById(R.id.settingsPage)
        tabDownload = findViewById(R.id.tabDownload)
        tabPlay = findViewById(R.id.tabPlay)
        tabSettings = findViewById(R.id.tabSettings)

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

        fileAdapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_list_item_1, ArrayList()
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent)
                (v as TextView).setTextColor(0xFFFFFFFF.toInt())
                return v
            }
        }
        fileList.adapter = fileAdapter
        fileList.setOnItemClickListener { _, _, pos, _ -> openFile(fileItems[pos]) }
        fileList.setOnItemLongClickListener { _, _, pos, _ ->
            confirmDelete(fileItems[pos])
            true
        }

        tabDownload.setOnClickListener { showTab(0) }
        tabPlay.setOnClickListener { showTab(1) }
        tabSettings.setOnClickListener { showTab(2) }

        findViewById<View>(R.id.rowQuality).setOnClickListener { chooseDefaultQuality() }
        findViewById<View>(R.id.rowFolder).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Download folder")
                .setMessage("Files yahan save hoti hain:\nDownloads/VideoDownloader")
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
                .setTitle("Video Downloader")
                .setMessage("Version 1.0")
                .setPositiveButton("OK", null)
                .show()
        }

        buildOptions()
        updateQualityRow()
        setButtons(false)
        showTab(0)

        searchBtn.setOnClickListener { search() }
        downloadBtn.setOnClickListener { startDownload() }

        handleIntent(intent)

        thread {
            try {
                YoutubeDL.getInstance().init(application)
                FFmpeg.getInstance().init(application)
                autoUpdateIfNeeded()
                ready = true
                runOnUiThread {
                    setButtons(true)
                    statusText.text = "Tayyar hai"
                    if (pendingSearch) {
                        pendingSearch = false
                        search()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { showError("App shuru nahi ho saki", e) }
            }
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

    // ---------- Tabs ----------

    private fun showTab(i: Int) {
        downloadPage.visibility = if (i == 0) View.VISIBLE else View.GONE
        playPage.visibility = if (i == 1) View.VISIBLE else View.GONE
        settingsPage.visibility = if (i == 2) View.VISIBLE else View.GONE
        val on = 0xFFFFCC1D.toInt()
        val off = 0xFF888888.toInt()
        tabDownload.setTextColor(if (i == 0) on else off)
        tabPlay.setTextColor(if (i == 1) on else off)
        tabSettings.setTextColor(if (i == 2) on else off)
        if (i == 1) loadFiles()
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
                arrayOf("Download/VideoDownloader%"),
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
        fileAdapter.clear()
        fileAdapter.addAll(fileItems.map {
            it.name + "\n" + String.format("%.1f MB", it.size / 1048576.0)
        })
        fileAdapter.notifyDataSetChanged()
        emptyText.visibility = if (fileItems.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun openFile(item: FileItem) {
        try {
            val i = Intent(Intent.ACTION_VIEW)
            i.setDataAndType(item.uri, item.mime)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(i)
        } catch (_: Exception) {
            Toast.makeText(this, "Is file ko kholne wali app nahi mili", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDelete(item: FileItem) {
        AlertDialog.Builder(this)
            .setTitle("Delete karein?")
            .setMessage(item.name)
            .setPositiveButton("Delete") { _, _ ->
                try {
                    contentResolver.delete(item.uri, null, null)
                } catch (_: Exception) {
                    Toast.makeText(this, "Delete nahi ho saki", Toast.LENGTH_SHORT).show()
                }
                loadFiles()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- Settings ----------

    private fun updateQualityRow() {
        val label = getSharedPreferences("app", MODE_PRIVATE)
            .getString("defOpt", "720p - High quality")
        rowQuality.text = "Default quality: $label"
    }

    private fun chooseDefaultQuality() {
        val all = audioOpts + videoOpts
        val labels = all.map { it.label }.toTypedArray()
        val cur = getSharedPreferences("app", MODE_PRIVATE)
            .getString("defOpt", "720p - High quality")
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
        Toast.makeText(this, "Tayyar ho raha hai...", Toast.LENGTH_SHORT).show()
        thread {
            try {
                val dir = File(cacheDir, "share").apply { mkdirs() }
                val out = File(dir, "VideoDownloader.apk")
                File(applicationInfo.sourceDir).copyTo(out, overwrite = true)
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
                runOnUiThread {
                    val i = Intent(Intent.ACTION_SEND)
                    i.type = "application/vnd.android.package-archive"
                    i.putExtra(Intent.EXTRA_STREAM, uri)
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(i, "App share karein"))
                }
            } catch (_: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Share nahi ho saki", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ---------- Updates and errors ----------

    private fun autoUpdateIfNeeded() {
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        val last = prefs.getLong("lastUpdate", 0L)
        if (System.currentTimeMillis() - last > 24L * 3600 * 1000) {
            silentUpdate()
        }
    }

    private fun silentUpdate() {
        try {
            YoutubeDL.getInstance()
                .updateYoutubeDL(application, YoutubeDL.UpdateChannel.STABLE)
            getSharedPreferences("app", MODE_PRIVATE).edit()
                .putLong("lastUpdate", System.currentTimeMillis()).apply()
        } catch (_: Exception) {
        }
    }

    private fun showError(friendly: String, e: Exception) {
        statusText.text = if (showDetails) "$friendly: ${e.message}" else friendly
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
        audioOpts.forEach { addOption(it) }
        addHeader("Video")
        videoOpts.forEach { addOption(it) }
        val def = getSharedPreferences("app", MODE_PRIVATE)
            .getString("defOpt", "720p - High quality") ?: "720p - High quality"
        applyDefault(def)
    }

    private fun setButtons(enabled: Boolean) {
        searchBtn.isEnabled = enabled
        downloadBtn.isEnabled = enabled
        val a = if (enabled) 1f else 0.5f
        searchBtn.alpha = a
        downloadBtn.alpha = a
    }

    private fun search() {
        val url = urlInput.text.toString().trim()
        if (url.isEmpty()) {
            statusText.text = "Pehle link paste karein"
            return
        }
        if (!ready) {
            pendingSearch = true
            statusText.text = "Thora intezar karein..."
            return
        }

        setButtons(false)
        statusText.text = "Video dhoondh raha hai..."
        thumbView.visibility = View.GONE
        titleText.visibility = View.GONE
        optionsGroup.visibility = View.GONE
        downloadBtn.visibility = View.GONE

        thread {
            try {
                val request = YoutubeDLRequest(url)
                request.addOption("--no-playlist")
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
                    if (bmp != null) {
                        thumbView.setImageBitmap(bmp)
                        thumbView.visibility = View.VISIBLE
                    }
                    titleText.text = title
                    titleText.visibility = View.VISIBLE
                    optionsGroup.visibility = View.VISIBLE
                    downloadBtn.visibility = View.VISIBLE
                    statusText.text = "Quality chunein aur Download dabayein"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    showError("Video nahi mili. Link check karein aur dobara koshish karein", e)
                }
                silentUpdate()
            } finally {
                runOnUiThread { setButtons(true) }
            }
        }
    }

    private fun startDownload() {
        val url = urlInput.text.toString().trim()
        val opt = optMap[optionsGroup.checkedRadioButtonId]
        if (url.isEmpty() || opt == null) {
            statusText.text = "Link aur quality chunein"
            return
        }
        if (!ready) return

        setButtons(false)
        progressBar.progress = 0
        statusText.text = "Download shuru..."

        thread {
            val outDir = File(getExternalFilesDir(null), "tmp").apply {
                deleteRecursively()
                mkdirs()
            }
            try {
                val request = YoutubeDLRequest(url)
                request.addOption("-o", "${outDir.absolutePath}/%(title).80s.%(ext)s")
                request.addOption("--no-playlist")

                if (opt.isAudio) {
                    if (opt.audioFormat == "m4a") {
                        request.addOption("-f", "bestaudio[ext=m4a]/bestaudio")
                        request.addOption("-x")
                        request.addOption("--audio-format", "m4a")
                    } else {
                        request.addOption("-f", "bestaudio/best")
                        request.addOption("-x")
                        request.addOption("--audio-format", "mp3")
                        request.addOption("--audio-quality", opt.quality)
                    }
                } else {
                    val h = opt.height
                    request.addOption(
                        "-f",
                        "bv*[height<=$h][ext=mp4]+ba[ext=m4a]/b[height<=$h][ext=mp4]/bv*[height<=$h]+ba/b[height<=$h]"
                    )
                    request.addOption("--merge-output-format", "mp4")
                }

                YoutubeDL.getInstance().execute(request, null) { progress, _, _ ->
                    runOnUiThread {
                        if (progress >= 0) {
                            progressBar.progress = progress.toInt()
                            statusText.text = "Download ho raha hai... ${progress.toInt()}%"
                        }
                    }
                }

                val files = outDir.listFiles()?.filter { it.isFile } ?: emptyList()
                files.forEach { saveToDownloads(it) }

                runOnUiThread {
                    progressBar.progress = 100
                    statusText.text = "Ho gaya! Play tab mein dekhein"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    showError("Download nahi hua. Dobara koshish karein", e)
                }
                silentUpdate()
            } finally {
                outDir.deleteRecursively()
                runOnUiThread { setButtons(true) }
            }
        }
    }

        private fun saveToDownloads(file: File) {
        val mime = when (file.extension.lowercase()) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            else -> "application/octet-stream"
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(
                MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/VideoDownloader"
            )
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return
        contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out) }
        }
    }
}
