package com.example.videodownloader

import android.content.ContentValues
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var urlInput: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var videoBtn: Button
    private lateinit var audioBtn: Button
    private lateinit var updateBtn: Button

    @Volatile private var ready = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        urlInput = findViewById(R.id.urlInput)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)
        videoBtn = findViewById(R.id.videoBtn)
        audioBtn = findViewById(R.id.audioBtn)
        updateBtn = findViewById(R.id.updateBtn)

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

        videoBtn.setOnClickListener { startDownload(false) }
        audioBtn.setOnClickListener { startDownload(true) }
        updateBtn.setOnClickListener { updateYtDlp() }
    }

    private fun setButtons(enabled: Boolean) {
        videoBtn.isEnabled = enabled
        audioBtn.isEnabled = enabled
        updateBtn.isEnabled = enabled
    }

    private fun startDownload(audioOnly: Boolean) {
        val url = urlInput.text.toString().trim()
        if (url.isEmpty()) {
            statusText.text = "Pehle link paste karein"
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
                if (audioOnly) {
                    request.addOption("-x")
                    request.addOption("--audio-format", "mp3")
                } else {
                    request.addOption("-f", "bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/b")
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
