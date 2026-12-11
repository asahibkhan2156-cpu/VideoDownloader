package com.example.videodownloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.LruCache
import android.util.Size
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

// ---------- Quality options ----------

data class Opt(
    val label: String,
    val isAudio: Boolean,
    val height: Int = 0,
    val audioFormat: String = "",
    val quality: String = ""
)

object Options {
    val audio = listOf(
        Opt("M4A (128K) - Fast", true, audioFormat = "m4a"),
        Opt("MP3 70K - Low", true, audioFormat = "mp3", quality = "70K"),
        Opt("MP3 128K", true, audioFormat = "mp3", quality = "128K"),
        Opt("MP3 160K", true, audioFormat = "mp3", quality = "160K"),
        Opt("MP3 320K - Slow", true, audioFormat = "mp3", quality = "320K")
    )

    val video = listOf(
        Opt("144p - Low", false, height = 144),
        Opt("240p", false, height = 240),
        Opt("360p", false, height = 360),
        Opt("480p", false, height = 480),
        Opt("720p - High quality", false, height = 720),
        Opt("1080p - Full HD", false, height = 1080)
    )
}

// ---------- Remote config ----------

data class RemoteConfig(
    val adsEnabled: Boolean = false,
    val notice: String = "",
    val minVersion: Int = 0,
    val updateUrl: String = ""
) {
    companion object {
        fun fetch(url: String): RemoteConfig? {
            if (url.isBlank()) return null
            return try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                val text = c.inputStream.bufferedReader().use { it.readText() }
                c.disconnect()
                val j = JSONObject(text)
                RemoteConfig(
                    j.optBoolean("adsEnabled", false),
                    j.optString("notice", ""),
                    j.optInt("minVersion", 0),
                    j.optString("updateUrl", "")
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

// ---------- Play tab list ----------

data class FileItem(val uri: Uri, val name: String, val size: Long, val mime: String)

class FileAdapter(
    private val context: Context,
    private val items: List<FileItem>
) : BaseAdapter() {

    private val cache = LruCache<String, Bitmap>(80)
    private val pool = Executors.newFixedThreadPool(2)

    override fun getCount(): Int = items.size

    override fun getItem(position: Int): Any = items[position]

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val v = convertView
            ?: LayoutInflater.from(context).inflate(R.layout.item_file, parent, false)
        val item = items[position]
        val img = v.findViewById<ImageView>(R.id.fileThumb)
        v.findViewById<TextView>(R.id.fileName).text = item.name
        v.findViewById<TextView>(R.id.fileInfo).text =
            String.format(Locale.US, "%.1f MB", item.size / 1048576.0)

        val key = item.uri.toString()
        img.tag = key
        val cached = cache.get(key)
        if (cached != null) {
            img.scaleType = ImageView.ScaleType.CENTER_CROP
            img.setImageBitmap(cached)
        } else {
            img.scaleType = ImageView.ScaleType.CENTER
            img.setImageResource(android.R.drawable.ic_media_play)
            pool.execute {
                val bmp = makeThumb(item)
                if (bmp != null) {
                    cache.put(key, bmp)
                    img.post {
                        if (img.tag == key) {
                            img.scaleType = ImageView.ScaleType.CENTER_CROP
                            img.setImageBitmap(bmp)
                        }
                    }
                }
            }
        }
        return v
    }

    private fun makeThumb(item: FileItem): Bitmap? {
        try {
            return context.contentResolver.loadThumbnail(item.uri, Size(240, 240), null)
        } catch (_: Exception) {
        }
        if (item.mime.startsWith("video")) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, item.uri)
                return r.getFrameAtTime(1000000) ?: r.getFrameAtTime(0)
            } catch (_: Exception) {
            } finally {
                try {
                    r.release()
                } catch (_: Exception) {
                }
            }
        }
        return null
    }
}

// ---------- Background download service ----------

class DownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel(this)
        val n = build(this, "Starting download...", 0, true)
        startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIF_ID = 1
        private const val DONE_ID = 2
        private val count = AtomicInteger(0)

        private fun manager(ctx: Context): NotificationManager {
            return ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        }

        private fun createChannel(ctx: Context) {
            val nm = manager(ctx)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
                )
            }
        }

        private fun openAppIntent(ctx: Context): PendingIntent {
            val i = Intent(ctx, MainActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return PendingIntent.getActivity(
                ctx, 0, i,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        private fun build(
            ctx: Context,
            text: String,
            progress: Int,
            indeterminate: Boolean
        ): Notification {
            return NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Ze.Downloader")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openAppIntent(ctx))
                .setProgress(100, progress, indeterminate)
                .build()
        }

        fun begin(ctx: Context) {
            count.incrementAndGet()
            ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
        }

        fun update(ctx: Context, text: String, progress: Int) {
            try {
                manager(ctx).notify(NOTIF_ID, build(ctx, text, progress, false))
            } catch (_: Exception) {
            }
        }

        fun end(ctx: Context, resultText: String) {
            val left = count.decrementAndGet()
            if (left <= 0) count.set(0)
            // Small delay so the service has time to call startForeground first.
            Handler(Looper.getMainLooper()).postDelayed({
                if (count.get() <= 0) {
                    ctx.stopService(Intent(ctx, DownloadService::class.java))
                }
            }, 1000)
            try {
                createChannel(ctx)
                val n = NotificationCompat.Builder(ctx, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Ze.Downloader")
                    .setContentText(resultText)
                    .setAutoCancel(true)
                    .setContentIntent(openAppIntent(ctx))
                    .build()
                manager(ctx).notify(DONE_ID, n)
            } catch (_: Exception) {
            }
        }
    }
}
