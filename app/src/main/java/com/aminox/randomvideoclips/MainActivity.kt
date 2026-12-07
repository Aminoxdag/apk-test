package com.aminox.randomvideoclips

import android.app.Activity
import android.content.ContentValues
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.random.Random

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var urlInput: EditText
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var startButton: Button
    @Volatile private var cancelled = false

    private val ranges = listOf(0.0 to 0.20, 0.30 to 0.45, 0.45 to 0.60, 0.60 to 0.80, 0.80 to 0.95)
    private val clipSeconds = 60L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
            setPadding(22, 28, 22, 20)
            setBackgroundColor(0xFFF5F6F8.toInt())
        }
        val title = TextView(this).apply {
            text = "إنشاء مقاطع عشوائية"
            textSize = 24f
            setTextColor(0xFF17191E.toInt())
            gravity = Gravity.RIGHT
        }
        root.addView(title, matchWrap())
        val subtitle = TextView(this).apply {
            text = "أدخل رابط MP4 مباشر لإنشاء خمسة مقاطع، مدة كل منها 60 ثانية."
            textSize = 14f
            setTextColor(0xFF626873.toInt())
            gravity = Gravity.RIGHT
            setPadding(0, 8, 0, 18)
        }
        root.addView(subtitle, matchWrap())
        urlInput = EditText(this).apply {
            hint = "ألصق رابط الفيديو المباشر هنا"
            textSize = 14f
            setSingleLine(false)
            minLines = 3
            gravity = Gravity.TOP or Gravity.RIGHT
            setPadding(14, 12, 14, 12)
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        root.addView(urlInput, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        val info = TextView(this).apply {
            text = "النطاقات: 0–20%، 30–45%، 45–60%، 60–80%، 80–95%\nمكان الحفظ: Download/MEGA Downloads"
            textSize = 13f
            setTextColor(0xFF555B66.toInt())
            gravity = Gravity.RIGHT
            setPadding(0, 16, 0, 16)
        }
        root.addView(info, matchWrap())
        startButton = Button(this).apply {
            text = "بدء إنشاء المقاطع"
            setOnClickListener { begin() }
        }
        root.addView(startButton, matchWrap())
        val cancelButton = Button(this).apply {
            text = "إيقاف العملية"
            setOnClickListener { cancelled = true; status.text = "جارٍ إيقاف العملية بعد المقطع الحالي..." }
        }
        root.addView(cancelButton, matchWrap())
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 5
            progress = 0
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, 18).apply { topMargin = 14 })
        status = TextView(this).apply {
            text = "جاهز"
            textSize = 14f
            setTextColor(0xFF20242B.toInt())
            gravity = Gravity.RIGHT
            setPadding(0, 14, 0, 0)
        }
        root.addView(status, matchWrap())
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun begin() {
        val url = urlInput.text.toString().trim()
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            Toast.makeText(this, "أدخل رابط فيديو صحيحاً يبدأ بـ http أو https", Toast.LENGTH_LONG).show()
            return
        }
        cancelled = false
        progress.progress = 0
        startButton.isEnabled = false
        status.text = "جارٍ فحص الفيديو..."
        executor.execute {
            try {
                val durationUs = readDuration(url)
                if (durationUs <= clipSeconds * 1_000_000L) throw IllegalStateException("مدة الفيديو يجب أن تكون أطول من 60 ثانية.")
                var completed = 0
                for ((index, range) in ranges.withIndex()) {
                    if (cancelled) break
                    val minStart = (durationUs * range.first).toLong()
                    var maxStart = (durationUs * range.second).toLong()
                    val latestStart = durationUs - clipSeconds * 1_000_000L
                    if (maxStart > latestStart) maxStart = latestStart
                    if (minStart > maxStart) continue
                    val chosen = Random.nextLong(minStart, maxStart + 1)
                    val name = "Clip_${index + 1}_60s_${System.currentTimeMillis()}.mp4"
                    main.post { status.text = "المقطع ${index + 1} من 5 — جارٍ القص..." }
                    cutClip(url, chosen, name)
                    completed++
                    main.post { progress.progress = completed; status.text = "اكتمل المقطع $completed من 5" }
                }
                main.post {
                    status.text = if (cancelled) "تم الإيقاف. المقاطع المكتملة: $completed" else "اكتملت العملية. تم إنشاء $completed مقاطع."
                    startButton.isEnabled = true
                }
            } catch (e: Exception) {
                main.post {
                    status.text = "تعذّر إكمال العملية: ${e.message ?: "خطأ غير معروف"}"
                    startButton.isEnabled = true
                }
            }
        }
    }

    private fun readDuration(url: String): Long {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(url, emptyMap())
            var duration = 0L
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    duration = maxOf(duration, format.getLong(MediaFormat.KEY_DURATION))
                }
            }
            if (duration <= 0L) throw IllegalStateException("لم أستطع قراءة مدة الفيديو. تأكد أن الرابط مباشر ويدعم طلبات HTTP Range.")
            return duration
        } finally {
            extractor.release()
        }
    }

    private fun cutClip(url: String, requestedStartUs: Long, fileName: String) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var uri: android.net.Uri? = null
        var pfd: android.os.ParcelFileDescriptor? = null
        try {
            extractor.setDataSource(url, emptyMap())
            val trackMap = HashMap<Int, Int>()
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    extractor.selectTrack(i)
                    trackMap[i] = i
                }
            }
            if (trackMap.isEmpty()) throw IllegalStateException("لم يتم العثور على مسارات صوت أو فيديو مدعومة.")
            extractor.seekTo(requestedStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val baseUs = extractor.sampleTime
            if (baseUs < 0) throw IllegalStateException("تعذّر الانتقال إلى موضع القص.")
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "video/mp4")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/MEGA Downloads")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("تعذّر إنشاء ملف الإخراج.")
            pfd = contentResolver.openFileDescriptor(uri, "w")
                ?: throw IllegalStateException("تعذّر فتح ملف الإخراج.")
            muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrackMap = HashMap<Int, Int>()
            for (i in trackMap.keys) muxTrackMap[i] = muxer.addTrack(extractor.getTrackFormat(i))
            muxer.start()
            val buffer = ByteBuffer.allocate(8 * 1024 * 1024)
            val info = android.media.MediaCodec.BufferInfo()
            while (!cancelled && extractor.sampleTrackIndex >= 0) {
                val time = extractor.sampleTime
                if (time < 0 || time - baseUs >= clipSeconds * 1_000_000L) break
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = (time - baseUs).coerceAtLeast(0L)
                info.flags = extractor.sampleFlags
                val outTrack = muxTrackMap[extractor.sampleTrackIndex]
                if (outTrack != null && size > 0) muxer.writeSampleData(outTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
            muxer.release()
            muxer = null
            pfd.close()
            pfd = null
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            contentResolver.update(uri, done, null, null)
        } catch (e: Exception) {
            try { muxer?.stop() } catch (_: Exception) {}
            try { uri?.let { contentResolver.delete(it, null, null) } } catch (_: Exception) {}
            throw e
        } finally {
            try { muxer?.release() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
            extractor.release()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }
}
