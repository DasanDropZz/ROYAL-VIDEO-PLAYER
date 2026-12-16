package com.royal.videoplayer

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.Toast
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.setPadding
import androidx.core.view.WindowCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import android.media.audiofx.BassBoost
import android.media.audiofx.Virtualizer
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private var virtualizer: Virtualizer? = null
    private var bassBoost: BassBoost? = null
    private var selectedAudioUri: Uri? = null
    private var selectedMediaUri: Uri? = null
    private lateinit var playerView: PlayerView
    private lateinit var status: TextView
    private lateinit var playButton: Button
    private lateinit var surroundLabel: TextView
    private lateinit var bassLabel: TextView
    private lateinit var emptyState: TextView
    private lateinit var controlsDock: LinearLayout
    private lateinit var brandHeader: TextView
    private val controlsHandler = Handler(Looper.getMainLooper())
    private val hideControlsTask = Runnable { hidePlayerControls() }
    private val exportExecutor = Executors.newSingleThreadExecutor()
    private var surroundLevel = 65
    private var bassLevel = 35

    private val videoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { playMedia(it, false) }
    }
    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            selectedAudioUri = it
            playMedia(it, true)
        }
    }
    private val exportPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { output ->
        val input = selectedAudioUri
        if (output != null && input != null) exportAudio(input, output)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
        buildInterface()
    }

    private fun label(value: String, size: Float = 12f, color: Int = Color.WHITE): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun button(value: String, gold: Boolean = false): Button =
        Button(this).apply {
            text = value
            textSize = 11f
            isAllCaps = false
            setTextColor(if (gold) Color.rgb(15, 15, 18) else Color.WHITE)
            setBackgroundColor(if (gold) GOLD else PANEL)
            minHeight = 36
            minimumHeight = 36
            setPadding(4, 1, 4, 1)
        }

    private fun hideSystemBars() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun glassBackground(radius: Float = 24f): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.argb(205, 42, 66, 82), Color.argb(185, 18, 25, 36), Color.argb(210, 12, 18, 28))
        ).apply {
            cornerRadius = radius
            setStroke((1.2f * resources.displayMetrics.density).toInt().coerceAtLeast(1), Color.argb(110, 170, 220, 235))
        }

    private fun buildInterface() {
        // Premium glass-style horizontal player inspired by the supplied reference.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 12, 18, 10)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(8, 31, 43), Color.rgb(9, 17, 27), Color.rgb(4, 8, 14))
            )
        }

        brandHeader = label("ROYAL  •  MEDIA PLAYER", 13f, Color.rgb(185, 225, 235)).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.18f
        }
        root.addView(brandHeader, LinearLayout.LayoutParams(-1, 26))

        val screenFrame = FrameLayout(this).apply {
            background = glassBackground(26f)
            setPadding(3)
        }
        playerView = PlayerView(this).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(Color.BLACK)
            setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT)
        }
        emptyState = label("ROYAL PLAYER\n\nChoose FILE to open a video or audio", 17f, Color.rgb(180, 220, 230)).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setLineSpacing(5f, 1f)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(15, 42, 54), Color.rgb(8, 15, 25))
            ).apply { cornerRadius = 22f }
        }
        screenFrame.addView(playerView, FrameLayout.LayoutParams(-1, -1))
        // Floating hint sits over the video surface until a file is opened.
        screenFrame.addView(emptyState, FrameLayout.LayoutParams(-1, -1))
        root.addView(screenFrame, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            bottomMargin = 10
        })

        controlsDock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 6, 8, 5)
        }
        val dock = controlsDock

        fun panel(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = glassBackground(18f)
            setPadding(7, 5, 7, 5)
        }
        fun gap() { dock.addView(View(this), LinearLayout.LayoutParams(1, 5)) }

        status = label("NOTHING PLAYING  •  Open a file to begin", 12f, Color.rgb(190, 230, 240)).apply {
            gravity = Gravity.CENTER
            maxLines = 1
        }
        val statusPanel = panel()
        statusPanel.addView(status, LinearLayout.LayoutParams(-1, 30))
        dock.addView(statusPanel, LinearLayout.LayoutParams(-1, 40))
        gap()

        val filePanel = panel()
        filePanel.addView(button("OPEN VIDEO", true).apply {
            textSize = 13f
            background = glassButton(true)
            setOnClickListener { videoPicker.launch("video/*") }
        }, LinearLayout.LayoutParams(0, 52, 1f).apply { marginEnd = 7 })
        filePanel.addView(button("OPEN AUDIO").apply {
            textSize = 13f
            background = glassButton()
            setOnClickListener { audioPicker.launch(arrayOf("audio/*")) }
        }, LinearLayout.LayoutParams(0, 52, 1f).apply { marginEnd = 7 })
        filePanel.addView(button("SAVE WAV").apply {
            textSize = 13f
            background = glassButton()
            setOnClickListener {
                if (selectedAudioUri == null) status.text = "Open an audio file first to export WAV."
                else exportPicker.launch("ROYAL_SPATIAL_AUDIO.wav")
            }
        }, LinearLayout.LayoutParams(0, 52, 1f).apply { marginEnd = 7 })
        filePanel.addView(button("MORE  ⋮").apply {
            textSize = 13f
            background = glassButton()
            setOnClickListener { showFileMenu(this) }
        }, LinearLayout.LayoutParams(0, 52, 0.8f))
        dock.addView(filePanel, LinearLayout.LayoutParams(-1, 62))
        gap()

        val transportPanel = panel()
        transportPanel.addView(button("⏮  BACK").apply {
            textSize = 12f
            background = glassButton()
            setOnClickListener { player?.let { p -> p.seekTo((p.currentPosition - 10_000).coerceAtLeast(0)) } }
        }, LinearLayout.LayoutParams(0, 54, 1f).apply { marginEnd = 8 })
        playButton = button("▶  PLAY").apply {
            textSize = 14f
            background = glassButton(true)
            setOnClickListener {
                player?.let { p ->
                    if (p.isPlaying) p.pause() else p.play()
                    refreshPlayButton()
                }
            }
        }
        transportPanel.addView(playButton, LinearLayout.LayoutParams(0, 54, 1.15f).apply { marginEnd = 8 })
        transportPanel.addView(button("■  STOP").apply {
            textSize = 12f
            background = glassButton()
            setOnClickListener {
                player?.stop()
                player?.seekTo(0)
                refreshPlayButton()
                status.text = "STOPPED"
            }
        }, LinearLayout.LayoutParams(0, 54, 1f).apply { marginEnd = 8 })
        transportPanel.addView(button("FORWARD  ⏭").apply {
            textSize = 12f
            background = glassButton()
            setOnClickListener {
                player?.let { p ->
                    val target = if (p.duration > 0) (p.currentPosition + 10_000).coerceAtMost(p.duration) else p.currentPosition + 10_000
                    p.seekTo(target)
                }
            }
        }, LinearLayout.LayoutParams(0, 54, 1f))
        dock.addView(transportPanel, LinearLayout.LayoutParams(-1, 64))
        gap()

        val soundPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassBackground(18f)
            setPadding(10, 4, 10, 4)
        }
        val surroundRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        surroundLabel = label("VIRTUAL SURROUND  $surroundLevel%", 11f, Color.rgb(190, 225, 235))
        surroundRow.addView(surroundLabel, LinearLayout.LayoutParams(190, 30))
        surroundRow.addView(SeekBar(this).apply {
            max = 100
            progress = surroundLevel
            setOnSeekBarChangeListener(seekListener { value ->
                surroundLevel = value
                surroundLabel.text = "VIRTUAL SURROUND  $value%"
                applyAudioEffects()
            })
        }, LinearLayout.LayoutParams(0, 34, 1f))
        soundPanel.addView(surroundRow, LinearLayout.LayoutParams(-1, 34))

        val bassRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bassLabel = label("BASS ENHANCER  $bassLevel%", 11f, Color.rgb(190, 225, 235))
        bassRow.addView(bassLabel, LinearLayout.LayoutParams(190, 30))
        bassRow.addView(SeekBar(this).apply {
            max = 100
            progress = bassLevel
            setOnSeekBarChangeListener(seekListener { value ->
                bassLevel = value
                bassLabel.text = "BASS ENHANCER  $value%"
                applyAudioEffects()
            })
        }, LinearLayout.LayoutParams(0, 34, 1f))
        soundPanel.addView(bassRow, LinearLayout.LayoutParams(-1, 34))
        dock.addView(soundPanel, LinearLayout.LayoutParams(-1, 78))

        root.addView(dock, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        playerView.setOnClickListener { showPlayerControls() }
        screenFrame.setOnClickListener { showPlayerControls() }
        emptyState.setOnClickListener { showPlayerControls() }
        showPlayerControls()
    }

    private fun showPlayerControls() {
        if (!::controlsDock.isInitialized || !::brandHeader.isInitialized) return
        controlsDock.visibility = View.VISIBLE
        brandHeader.visibility = View.VISIBLE
        controlsHandler.removeCallbacks(hideControlsTask)
        controlsHandler.postDelayed(hideControlsTask, 5_000L)
    }

    private fun hidePlayerControls() {
        if (!::controlsDock.isInitialized || !::brandHeader.isInitialized) return
        controlsDock.visibility = View.GONE
        brandHeader.visibility = View.GONE
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) showPlayerControls()
        return super.dispatchTouchEvent(ev)
    }

    private fun glassButton(primary: Boolean = false): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (primary)
                intArrayOf(Color.rgb(110, 196, 211), Color.rgb(48, 115, 140))
            else
                intArrayOf(Color.argb(175, 75, 104, 120), Color.argb(175, 24, 40, 54))
        ).apply {
            cornerRadius = 18f
            setStroke(1, Color.argb(115, 195, 235, 245))
        }

    private fun showFileMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add("Open Video").setOnMenuItemClickListener {
            videoPicker.launch("video/*")
            true
        }
        menu.menu.add("Open Audio").setOnMenuItemClickListener {
            audioPicker.launch(arrayOf("audio/*"))
            true
        }
        menu.menu.add("Save / Export WAV").setOnMenuItemClickListener {
            val input = selectedAudioUri
            if (input == null) {
                status.text = "Open an audio file first to save as WAV."
            } else {
                exportPicker.launch("ROYAL_SPATIAL_AUDIO.wav")
            }
            true
        }
        menu.menu.add("Cut current selection").setOnMenuItemClickListener {
            val uri = selectedMediaUri
            if (uri == null) {
                status.text = "No media selected to cut."
            } else {
                copyUriToClipboard(uri, "ROYAL PLAYER CUT")
                player?.stop()
                playerView.player = null
                status.text = "Selection cut from player and copied to clipboard. Original file is unchanged."
            }
            true
        }
        menu.menu.add("Copy current file").setOnMenuItemClickListener {
            val uri = selectedMediaUri
            if (uri == null) status.text = "Open a media file first to copy it."
            else {
                copyUriToClipboard(uri, "ROYAL PLAYER MEDIA")
                status.text = "Media reference copied to clipboard."
            }
            true
        }
        menu.show()
    }

    private fun copyUriToClipboard(uri: Uri, label: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newUri(contentResolver, label, uri))
        Toast.makeText(this, "Copied media reference", Toast.LENGTH_SHORT).show()
    }

    private fun seekListener(onProgress: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            if (fromUser) onProgress(progress)
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
        override fun onStopTrackingTouch(seekBar: SeekBar?) {}
    }

    private fun playMedia(uri: Uri, isAudio: Boolean) {
        selectedMediaUri = uri
        if (isAudio) selectedAudioUri = uri
        // Remove the startup placeholder so the actual video surface is visible.
        emptyState.visibility = View.GONE
        playerView.visibility = View.VISIBLE
        releaseEffects()
        player?.release()
        player = ExoPlayer.Builder(this)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build().also { p ->
                playerView.player = p
                p.setMediaItem(MediaItem.fromUri(uri))
                p.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) = refreshPlayButton()
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        status.text = "PLAYBACK ERROR  •  ${error.errorCodeName}"
                    }
                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        attachAudioEffects(audioSessionId)
                    }
                })
                p.prepare()
                p.playWhenReady = true
                if (p.audioSessionId != 0) attachAudioEffects(p.audioSessionId)
            }
        status.text = if (isAudio) "AUDIO PLAYING  •  Virtual surround ready" else "VIDEO PLAYING  •  Sound engine ready"
        refreshPlayButton()
    }

    private fun attachAudioEffects(sessionId: Int) {
        releaseEffects()
        try {
            virtualizer = Virtualizer(0, sessionId).apply {
                setStrength((surroundLevel * 10).toShort())
                enabled = surroundLevel > 0
            }
        } catch (_: Exception) { status.text = "Device virtual surround effect unavailable" }
        try {
            bassBoost = BassBoost(0, sessionId).apply {
                setStrength((bassLevel * 10).toShort())
                enabled = bassLevel > 0
            }
        } catch (_: Exception) { }
    }

    private fun applyAudioEffects() {
        try {
            virtualizer?.let {
                it.setStrength((surroundLevel * 10).toShort())
                it.enabled = surroundLevel > 0
            }
            bassBoost?.let {
                it.setStrength((bassLevel * 10).toShort())
                it.enabled = bassLevel > 0
            }
        } catch (_: Exception) {
            status.text = "Some audio effects are not supported by this device."
        }
    }

    private fun refreshPlayButton() {
        if (::playButton.isInitialized) playButton.text =
            if (player?.isPlaying == true) "Ⅱ  PAUSE" else "▶  PLAY"
    }

    private fun exportAudio(input: Uri, output: Uri) {
        status.text = "EXPORTING  •  Processing spatial stereo audio..."
        exportExecutor.execute {
            try {
                PcmSpatialExporter.export(this, input, output, surroundLevel / 100f)
                runOnUiThread { status.text = "EXPORT COMPLETE  •  Spatial WAV saved" }
            } catch (e: Exception) {
                runOnUiThread { status.text = "EXPORT FAILED  •  ${e.message ?: "Unsupported audio"}" }
            }
        }
    }

    private fun releaseEffects() {
        try { virtualizer?.release() } catch (_: Exception) {}
        try { bassBoost?.release() } catch (_: Exception) {}
        virtualizer = null
        bassBoost = null
    }

    override fun onStop() {
        super.onStop()
        playerView.player = null
        releaseEffects()
        player?.release()
        player = null
    }

    override fun onDestroy() {
        controlsHandler.removeCallbacks(hideControlsTask)
        exportExecutor.shutdown()
        super.onDestroy()
    }

    companion object {
        private val BG = Color.rgb(8, 10, 16)
        private val PANEL = Color.rgb(24, 28, 38)
        private val GOLD = Color.rgb(224, 188, 112)
        private val MUTED = Color.rgb(153, 161, 176)
    }
}
