package com.example.videodownloader

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

class DownloadTask(
    val id: Int,
    val url: String,
    val title: String,
    val thumbUrl: String?,
    val opt: Opt
) {
    @Volatile var status: Int = WAITING
    @Volatile var percent: Int = 0
    @Volatile var speed: String = ""
    @Volatile var size: String = ""
    @Volatile var error: String = ""
    @Volatile var cancelled: Boolean = false
    val processId: String = "dl$id"

    companion object {
        const val WAITING = 0
        const val RUNNING = 1
        const val PROCESSING = 2
        const val FAILED = 3
    }
}

object DownloadManager {
    const val FOLDER = "Ze.Downloader"

    val tasks = CopyOnWriteArrayList<DownloadTask>()
    var onChange: (() -> Unit)? = null
    var onFinished: (() -> Unit)? = null

    private val pool = Executors.newFixedThreadPool(10)
    private val main = Handler(Looper.getMainLooper())
    private var nextId = 1
    private var lastUi = 0L
    private var lastNotif = 0L

    private val speedRe = Regex("at\\s+([\\d.]+)\\s*([KMG]?)i?B/s")
    private val sizeRe = Regex("of\\s+~?\\s*([\\d.]+)\\s*([KMG]?)i?B")

    fun add(ctx: Context, url: String, title: String, thumb: String?, opt: Opt) {
        val t = DownloadTask(nextId++, url, title, thumb, opt)
        tasks.add(t)
        start(ctx.applicationContext, t)
        changed(true)
    }

    fun retry(ctx: Context, t: DownloadTask) {
        t.status = DownloadTask.WAITING
        t.percent = 0
        t.speed = ""
        t.error = ""
        t.cancelled = false
        start(ctx.applicationContext, t)
        changed(true)
    }

    fun cancel(t: DownloadTask) {
        t.cancelled = true
        try {
            YoutubeDL.getInstance().destroyProcessById(t.processId)
        } catch (_: Exception) {
        }
        tasks.remove(t)
        changed(true)
    }

    fun remove(t: DownloadTask) {
        tasks.remove(t)
        changed(true)
    }

    private fun start(app: Context, t: DownloadTask) {
        DownloadService.begin(app)
        pool.execute { run(app, t) }
    }

    private fun changed(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastUi < 500) return
        lastUi = now
        main.post { onChange?.invoke() }
    }

    private fun fmt(num: String, unit: String, perSec: Boolean): String {
        val n = num.toDoubleOrNull() ?: return ""
        val u = when (unit) {
            "K" -> "KB"
            "M" -> "MB"
            "G" -> "GB"
            else -> "B"
        }
        val digits = if (u == "KB" || u == "B") 0 else 1
        val s = String.format(Locale.US, "%.${digits}f %s", n, u)
        return if (perSec) "$s/s" else s
    }

    private fun safeName(title: String): String {
        var n = title.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), " ").trim()
        n = n.replace("%", "%%")
        if (n.length > 80) n = n.substring(0, 80).trim()
        return if (n.isEmpty()) "video" else n
    }

    private fun summaryNotification(app: Context) {
        val now = System.currentTimeMillis()
        if (now - lastNotif < 1000) return
        lastNotif = now
        val running = tasks.filter {
            it.status == DownloadTask.RUNNING || it.status == DownloadTask.PROCESSING
        }
        if (running.isEmpty()) return
        val avg = running.sumOf { it.percent } / running.size
        val text = if (running.size == 1) {
            "Downloading... $avg%"
        } else {
            "Downloading ${running.size} files... $avg%"
        }
        DownloadService.update(app, text, avg)
    }

    private fun run(app: Context, t: DownloadTask) {
        if (t.cancelled) {
            DownloadService.end(app, "Download cancelled")
            return
        }
        t.status = DownloadTask.RUNNING
        changed(true)

        val outDir = File(app.getExternalFilesDir(null), "tmp/${t.id}")
        outDir.mkdirs()
        var success = false
        try {
            val opt = t.opt
            val request = YoutubeDLRequest(t.url)
            request.addOption("-o", "${outDir.absolutePath}/${safeName(t.title)}.%(ext)s")
            request.addOption("--no-playlist")
            request.addOption("-N", "8")
            request.addOption("--retries", "infinite")
            request.addOption("--fragment-retries", "infinite")
            request.addOption("--socket-timeout", "30")
            request.addOption("--continue")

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

            var attempt = 0
            while (true) {
                try {
                    YoutubeDL.getInstance().execute(request, t.processId) { progress, _, line ->
                        val pct = progress.toInt()
                        if (pct >= 0) t.percent = pct
                        val text: String = line ?: ""
                        val sp = speedRe.find(text)
                        if (sp != null) {
                            t.speed = fmt(sp.groupValues[1], sp.groupValues[2], true)
                        }
                        val sz = sizeRe.find(text)
                        if (sz != null) {
                            t.size = fmt(sz.groupValues[1], sz.groupValues[2], false)
                        }
                        changed(false)
                        summaryNotification(app)
                    }
                    break
                } catch (e: Exception) {
                    attempt++
                    if (t.cancelled || attempt >= 8) throw e
                    t.speed = "Reconnecting..."
                    changed(true)
                    Thread.sleep(5000)
                }
            }

            if (t.cancelled) return
            t.status = DownloadTask.PROCESSING
            t.speed = ""
            changed(true)

            val files = outDir.listFiles()?.filter { it.isFile } ?: emptyList()
            files.forEach { saveToDownloads(app, it) }
            success = true
        } catch (e: Exception) {
            if (!t.cancelled) {
                t.status = DownloadTask.FAILED
                t.error = e.message ?: e.toString()
            }
        } finally {
            if (success || t.cancelled) outDir.deleteRecursively()
            if (t.cancelled) {
                DownloadService.end(app, "Download cancelled")
            } else if (success) {
                t.percent = 100
                tasks.remove(t)
                DownloadService.end(app, "Download complete")
                main.post { onFinished?.invoke() }
            } else {
                DownloadService.end(app, "Download failed")
            }
            changed(true)
        }
    }

    private fun saveToDownloads(app: Context, file: File) {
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
                Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER
            )
        }
        val uri = app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return
        app.contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out) }
        }
    }
}
