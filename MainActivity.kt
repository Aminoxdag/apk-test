package com.aminox.vlcpro

import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {

    private lateinit var videoView: VideoView
    private lateinit var controlsOverlay: LinearLayout
    private lateinit var urlInput: EditText
    private lateinit var seekBar: SeekBar
    private lateinit var currentTimeText: TextView
    private lateinit var durationTimeText: TextView
    private lateinit var playPauseBtn: Button

    private val handler = Handler(Looper.getMainLooper())
    private var isLandscapeFullscreen = false
    private var isUserSeeking = false

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            urlInput.setText(it.toString())
            playUri(it)
        }
    }

    private val progressRunnable = object : Runnable {
        override fun run() {
            if (!isUserSeeking && videoView.duration > 0) {
                val current = videoView.currentPosition
                val total = videoView.duration
                seekBar.max = total
                seekBar.progress = current
                currentTimeText.text = formatMs(current)
                durationTimeText.text = formatMs(total)
            }
            playPauseBtn.text = if (videoView.isPlaying) "إيقاف" else "تشغيل"
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdgeDark()
        setContentView(R.layout.activity_main)

        videoView = findViewById(R.id.videoView)
        controlsOverlay = findViewById(R.id.controlsOverlay)
        urlInput = findViewById(R.id.urlInput)
        seekBar = findViewById(R.id.seekBar)
        currentTimeText = findViewById(R.id.currentTimeText)
        durationTimeText = findViewById(R.id.durationTimeText)
        playPauseBtn = findViewById(R.id.playPauseBtn)

        val playUrlBtn: Button = findViewById(R.id.playUrlBtn)
        val pickFileBtn: Button = findViewById(R.id.pickFileBtn)
        val rewindBtn: Button = findViewById(R.id.rewindBtn)
        val forwardBtn: Button = findViewById(R.id.forwardBtn)
        val fullscreenBtn: Button = findViewById(R.id.fullscreenBtn)

        playUrlBtn.setOnClickListener {
            val raw = urlInput.text.toString().trim()
            if (raw.isEmpty()) {
                Toast.makeText(this, "أدخل رابط فيديو أولاً", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            playUri(Uri.parse(raw))
        }

        pickFileBtn.setOnClickListener {
            pickVideoLauncher.launch("video/*")
        }

        playPauseBtn.setOnClickListener {
            if (videoView.isPlaying) {
                videoView.pause()
                playPauseBtn.text = "تشغيل"
            } else {
                videoView.start()
                playPauseBtn.text = "إيقاف"
            }
        }

        rewindBtn.setOnClickListener {
            val target = (videoView.currentPosition - 10_000).coerceAtLeast(0)
            videoView.seekTo(target)
        }

        forwardBtn.setOnClickListener {
            val maxPos = if (videoView.duration > 0) videoView.duration else videoView.currentPosition + 10_000
            val target = (videoView.currentPosition + 10_000).coerceAtMost(maxPos)
            videoView.seekTo(target)
        }

        fullscreenBtn.setOnClickListener {
            toggleFullscreenAndOrientation()
        }

        videoView.setOnClickListener {
            controlsOverlay.visibility =
                if (controlsOverlay.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        videoView.setOnPreparedListener { mp ->
            mp.isLooping = false
            seekBar.max = videoView.duration
            durationTimeText.text = formatMs(videoView.duration)
            videoView.start()
            playPauseBtn.text = "إيقاف"
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    currentTimeText.text = formatMs(progress)
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {
                isUserSeeking = true
            }

            override fun onStopTrackingTouch(sb: SeekBar?) {
                isUserSeeking = false
                videoView.seekTo(sb?.progress ?: 0)
            }
        })

        handler.post(progressRunnable)
    }

    private fun playUri(uri: Uri) {
        try {
            videoView.setVideoURI(uri)
            videoView.requestFocus()
            controlsOverlay.visibility = View.VISIBLE
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر تشغيل الفيديو", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleFullscreenAndOrientation() {
        isLandscapeFullscreen = !isLandscapeFullscreen
        if (isLandscapeFullscreen) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            hideSystemBars()
            controlsOverlay.visibility = View.GONE
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            showSystemBars()
            controlsOverlay.visibility = View.VISIBLE
        }
    }

    private fun enableEdgeToEdgeDark() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun showSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
    }

    private fun formatMs(ms: Int): String {
        val totalSec = (ms.coerceAtLeast(0)) / 1000
        val mins = totalSec / 60
        val secs = totalSec % 60
        return String.format("%02d:%02d", mins, secs)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(progressRunnable)
    }
}

