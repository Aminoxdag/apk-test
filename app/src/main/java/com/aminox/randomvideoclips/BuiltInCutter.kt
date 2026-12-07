package com.aminox.randomvideoclips

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.nio.ByteBuffer

/** Fallback engine (no Termux): MediaExtractor + MediaMuxer, stream copy without re-encoding. */
object BuiltInCutter {

    fun readDurationUs(url: String): Long {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(url, emptyMap())
            var duration = 0L
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.containsKey(MediaFormat.KEY_DURATION)) {
                    duration = maxOf(duration, f.getLong(MediaFormat.KEY_DURATION))
                }
            }
            if (duration <= 0L) {
                throw IllegalStateException("لم أستطع قراءة مدة الفيديو. تأكد أن الرابط مباشر ويدعم HTTP Range.")
            }
            return duration
        } finally {
            extractor.release()
        }
    }

    fun cut(
        ctx: Context,
        url: String,
        startUs: Long,
        clipUs: Long,
        fileName: String,
        isCancelled: () -> Boolean
    ) {
        val resolver = ctx.contentResolver
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var uri: Uri? = null
        var pfd: ParcelFileDescriptor? = null
        try {
            extractor.setDataSource(url, emptyMap())

            var videoTrack = -1
            var audioTrack = -1
            var maxInput = 0
            var rotation = 0
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoTrack < 0) {
                    videoTrack = i
                    if (f.containsKey(MediaFormat.KEY_ROTATION)) rotation = f.getInteger(MediaFormat.KEY_ROTATION)
                } else if (mime.startsWith("audio/") && audioTrack < 0) {
                    audioTrack = i
                } else {
                    continue
                }
                if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    maxInput = maxOf(maxInput, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
            }
            if (videoTrack < 0 && audioTrack < 0) {
                throw IllegalStateException("لم يتم العثور على مسارات صوت أو فيديو مدعومة.")
            }

            // 1) find the real key-frame time using the primary track only
            val primary = if (videoTrack >= 0) videoTrack else audioTrack
            extractor.selectTrack(primary)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val baseUs = extractor.sampleTime
            if (baseUs < 0) throw IllegalStateException("تعذّر الانتقال إلى موضع القص.")

            // 2) add the other track and re-seek to that exact point
            val secondary = if (primary == videoTrack) audioTrack else -1
            if (secondary >= 0) {
                extractor.selectTrack(secondary)
                extractor.seekTo(baseUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            val values = ContentValues()
            values.put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            values.put(MediaStore.Downloads.MIME_TYPE, "video/mp4")
            values.put(MediaStore.Downloads.RELATIVE_PATH, "Download/MEGA Downloads")
            values.put(MediaStore.Downloads.IS_PENDING, 1)
            val outUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("تعذّر إنشاء ملف الإخراج.")
            uri = outUri
            val outPfd = resolver.openFileDescriptor(outUri, "rw")
                ?: throw IllegalStateException("تعذّر فتح ملف الإخراج.")
            pfd = outPfd

            val m = MediaMuxer(outPfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            if (rotation == 90 || rotation == 180 || rotation == 270) m.setOrientationHint(rotation)

            val muxIndex = HashMap<Int, Int>()
            muxIndex[primary] = m.addTrack(extractor.getTrackFormat(primary))
            if (secondary >= 0) muxIndex[secondary] = m.addTrack(extractor.getTrackFormat(secondary))
            m.start()
            muxerStarted = true

            val bufSize = maxInput.coerceIn(2 * 1024 * 1024, 16 * 1024 * 1024)
            val buffer = ByteBuffer.allocate(bufSize)
            val info = MediaCodec.BufferInfo()
            val limit = baseUs + clipUs

            while (!isCancelled()) {
                val track = extractor.sampleTrackIndex
                if (track < 0) break
                val t = extractor.sampleTime
                if (t < 0 || t >= limit) break
                val out = muxIndex[track]
                if (t < baseUs || out == null) {
                    extractor.advance()
                    continue
                }
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.set(0, size, t - baseUs, extractor.sampleFlags)
                m.writeSampleData(out, buffer, info)
                extractor.advance()
            }

            val aborted = isCancelled()
            m.stop()
            muxerStarted = false
            m.release()
            muxer = null
            outPfd.close()
            pfd = null

            if (aborted) {
                resolver.delete(outUri, null, null)
            } else {
                val done = ContentValues()
                done.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(outUri, done, null, null)
            }
        } catch (e: Exception) {
            if (muxerStarted) {
                try { muxer?.stop() } catch (ignored: Exception) {}
            }
            try { pfd?.close() } catch (ignored: Exception) {}
            pfd = null
            try { uri?.let { resolver.delete(it, null, null) } } catch (ignored: Exception) {}
            throw e
        } finally {
            try { muxer?.release() } catch (ignored: Exception) {}
            try { pfd?.close() } catch (ignored: Exception) {}
            extractor.release()
        }
    }
}
