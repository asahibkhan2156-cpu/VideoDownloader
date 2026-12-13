package com.example.videodownloader

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.text.TextUtils
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

sealed class PlayRow {
    class Header(val text: String) : PlayRow()
    class Download(val task: DownloadTask) : PlayRow()
    class Saved(val item: FileItem) : PlayRow()
}

class PlayAdapter(
    private val context: Context,
    private val rows: List<PlayRow>
) : BaseAdapter() {

    private class DlHolder(
        val thumb: ImageView,
        val title: TextView,
        val bar: ProgressBar,
        val info: TextView
    )

    private val cache = LruCache<String, Bitmap>(80)
    private val loading = HashSet<String>()
    private val pool = Executors.newFixedThreadPool(3)
    private val yellow = 0xFFFFCC1D.toInt()

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

    override fun getCount(): Int = rows.size

    override fun getItem(position: Int): Any = rows[position]

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getViewTypeCount(): Int = 3

    override fun getItemViewType(position: Int): Int {
        return when (rows[position]) {
            is PlayRow.Header -> 0
            is PlayRow.Download -> 1
            is PlayRow.Saved -> 2
        }
    }

    override fun isEnabled(position: Int): Boolean = rows[position] !is PlayRow.Header

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        return when (val row = rows[position]) {
            is PlayRow.Header -> headerView(row, convertView)
            is PlayRow.Download -> downloadView(row.task, convertView)
            is PlayRow.Saved -> savedView(row.item, convertView, parent)
        }
    }

    // ---------- Header ----------

    private fun headerView(row: PlayRow.Header, convertView: View?): View {
        val tv = (convertView as? TextView) ?: TextView(context).also {
            it.setTextColor(0xFFFFFFFF.toInt())
            it.textSize = 20f
            it.setTypeface(null, Typeface.BOLD)
            it.setPadding(dp(8), dp(16), dp(8), dp(8))
        }
        tv.text = row.text
        return tv
    }

    // ---------- Downloading row ----------

    private fun downloadView(t: DownloadTask, convertView: View?): View {
        val v: View
        val h: DlHolder
        if (convertView == null) {
            val root = LinearLayout(context)
            root.orientation = LinearLayout.HORIZONTAL
            root.gravity = Gravity.CENTER_VERTICAL
            root.setPadding(dp(8), dp(8), dp(8), dp(8))

            val img = ImageView(context)
            img.setBackgroundColor(0xFF222222.toInt())
            img.scaleType = ImageView.ScaleType.CENTER_CROP
            root.addView(img, LinearLayout.LayoutParams(dp(96), dp(64)))

            val col = LinearLayout(context)
            col.orientation = LinearLayout.VERTICAL
            val colLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            colLp.marginStart = dp(12)
            root.addView(col, colLp)

            val title = TextView(context)
            title.setTextColor(0xFFFFFFFF.toInt())
            title.textSize = 15f
            title.maxLines = 2
            title.ellipsize = TextUtils.TruncateAt.END
            col.addView(title)

            val bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
            bar.max = 100
            bar.progressTintList = ColorStateList.valueOf(yellow)
            val barLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6))
            barLp.topMargin = dp(8)
            col.addView(bar, barLp)

            val info = TextView(context)
            info.textSize = 13f
            val infoLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            infoLp.topMargin = dp(6)
            col.addView(info, infoLp)

            h = DlHolder(img, title, bar, info)
            root.tag = h
            v = root
        } else {
            v = convertView
            h = convertView.tag as DlHolder
        }

        h.title.text = t.title
        h.bar.progress = t.percent
        val text = when (t.status) {
            DownloadTask.WAITING -> "Waiting..."
            DownloadTask.PROCESSING -> "Saving file..."
            DownloadTask.FAILED -> "Failed. Tap to retry or remove"
            else -> {
                val parts = ArrayList<String>()
                if (t.speed.isNotEmpty()) parts.add(t.speed)
                parts.add("${t.percent}%")
                if (t.size.isNotEmpty()) parts.add(t.size)
                parts.joinToString("   |   ")
            }
        }
        h.info.text = text
        h.info.setTextColor(if (t.status == DownloadTask.FAILED) 0xFFFF6B6B.toInt() else yellow)

        val key = t.thumbUrl
        h.thumb.tag = key
        val cached = if (key != null) cache.get(key) else null
        if (cached != null) {
            h.thumb.setImageBitmap(cached)
        } else {
            h.thumb.setImageDrawable(null)
            if (key != null && loading.add(key)) {
                pool.execute {
                    val bmp = try {
                        URL(key).openStream().use { BitmapFactory.decodeStream(it) }
                    } catch (_: Exception) {
                        null
                    }
                    if (bmp != null) {
                        cache.put(key, bmp)
                        h.thumb.post {
                            if (h.thumb.tag == key) h.thumb.setImageBitmap(bmp)
                        }
                    }
                }
            }
        }
        return v
    }

    // ---------- Downloaded file row ----------

    private fun savedView(item: FileItem, convertView: View?, parent: ViewGroup): View {
        val v = convertView
            ?: LayoutInflater.from(context).inflate(R.layout.item_file, parent, false)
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
