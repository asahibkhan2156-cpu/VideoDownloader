package com.example.videodownloader

import android.content.ContentValues
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    data class Opt(
        val label: String,
        val isAudio: Boolean,
        val height: Int = 0,
        val audioFormat: String = "",
        val quality: String = ""
    )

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

    private lateinit var urlInput: EditText
    private lateinit var searchBtn: Button
    private lateinit var titleText: TextView
    private lateinit var optionsScroll: ScrollView
    private lateinit var optionsGroup: RadioGroup
    private lateinit var downloadBtn: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var updateBtn: Button

    @Volatile private var ready = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        urlInput = findViewById(R.id.urlInput)
        searchBtn = findViewById(R.id.searchBtn)
        titleText = findViewById(R.id.titleText)
        optionsScroll = findViewById(R.id.optionsScroll)
        optionsGroup = findViewById(R.id.optionsGroup)
        downloadBtn = findViewById(R.id.downloadBtn)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)
        updateBtn = findViewById(R.id.updateBtn)

        buildOptions()
        setButtons(false)

        thread {
            try {
                YoutubeDL.getInstance().init(application)
                FFmpeg.getInstance().init(application)
                ready = true
                runOnUiThread {
                    setButtons(true)
                    statusText.text = "Tayyar hai"
                }
            } catch (e: Exception) {
                runOnUiThread { statusText.text = "Init error: ${e.message}" }
            }
        }

        searchBtn.setOnClickListener { search() }
        downloadBtn.setOnClickListener { startDownload() }
        updateBtn.setOnClickListener { updateYtDlp() }
    }

    private fun addHeader(text: String) {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 14f
        tv.setPadding(0, 24, 0, 8)
        optionsGroup.addView(tv)
    }

    private fun addOption(opt: Opt): Int {
        val rb = RadioButton(this)
        val id = View.generateViewId()
        rb.id = id
        rb.text = opt.label
        rb.textSize = 16f
        optionsGroup.addView(rb)
        optMap[id] = opt
        return id
    }

    private fun buildOptions() {
        addHeader("Music")
        audioOpts.forEach { addOption(it) }
        addHeader("Video")
        var defaultId = 0
        videoOpts.forEach {
            val id = addOption(it)
            if (it.height == 720) defaultId = id
        }
        if (defaultId != 0) optionsGroup.check(defaultId)
    }

    private fun setButtons(enabled: Boolean) {
        searchBtn.isEnabled = enabled
        downloadBtn.isEnabled = enabled
        updateBtn.isEnabled = enabled
    }

    private fun search() {
        val url = urlInput.text.toString().trim()
        if (url.isEmpty()) {
            statusText.text = "Pehle link paste karein"
            return
        }
        if (!ready) return

        setButtons(false)
        statusText.text = "Video dhoondh raha hai..."
        titleText.visibility = View.GONE
        optionsScroll.visibility = View.GONE
        downloadBtn.visibility = View.GONE

        thread {
            try {
                val request = YoutubeDLRequest(url)
                request.addOption("--no-playlist")
                val info = YoutubeDL.getInstance().getInfo(request)
                val title = info.title ?: "Video"
                runOnUiThread {
                    titleText.text = title
                    titleText.visibility = View.VISIBLE
                    optionsScroll.visibility = View.VISIBLE
                    downloadBtn.visibility = View.VISIBLE
                    statusText.text = "Quality chunein aur Download dabayein"
                }
            } catch (e: Exception) {
                runOnUiThread { statusText.text = "Error: ${e.message}" }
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

                YoutubeDL.getInstance().execute(request, null) { progress, _, line ->
                    runOnUiThread {
                        if (progress >= 0) progressBar.progress = progress.toInt()
                        statusText.text = line
                    }
                }

                val files = outDir.listFiles()?.filter { it.isFile } ?: emptyList()
                files.forEach { saveToDownloads(it) }

                runOnUiThread {
                    progressBar.progress = 100
                    statusText.text = "Ho gaya! Downloads/VideoDownloader folder mein dekhein"
                }
            } catch (e: Exception) {
                runOnUiThread { statusText.text = "Error: ${e.message}" }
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

    private fun updateYtDlp() {
        setButtons(false)
        statusText.text = "yt-dlp update ho raha hai..."
        thread {
            try {
                val result = YoutubeDL.getInstance()
                    .updateYoutubeDL(application, YoutubeDL.UpdateChannel.STABLE)
                runOnUiThread { statusText.text = "Update: $result" }
            } catch (e: Exception) {
                runOnUiThread { statusText.text = "Update error: ${e.message}" }
            } finally {
                runOnUiThread { setButtons(true) }
            }
        }
    }
}
