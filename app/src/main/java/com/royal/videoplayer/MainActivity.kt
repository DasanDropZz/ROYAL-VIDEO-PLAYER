package com.royal.videoplayer

import android.graphics.Color
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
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

    private fun buildInterface() {
        // Landscape full-screen player. Every app control stays in the bottom dock.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        playerView = PlayerView(this).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(Color.BLACK)
            setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT)
        }
        root.addView(playerView, LinearLayout.LayoutParams(-1, 0, 1f))

        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(8, 5, 8, 6)
        }

        status = label("READY  •  Open a video or audio file", 11f, GOLD).apply {
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
        }
        dock.addView(status, LinearLayout.LayoutParams(-1, 24))

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(PANEL)
            setPadding(4, 3, 4, 3)
        }
        controls.addView(button("FILE ▾", true).apply {
            textSize = 12f
            setOnClickListener { showFileMenu(this) }
        }, LinearLayout.LayoutParams(76, 44))

        controls.addView(button("↶10").apply {
            setOnClickListener { player?.let { p -> p.seekTo((p.currentPosition - 10_000).coerceAtLeast(0)) } }
        }, LinearLayout.LayoutParams(0, 44, 0.8f))

        playButton = button("▶").apply {
            textSize = 17f
            setOnClickListener {
                player?.let { p ->
                    if (p.isPlaying) p.pause() else p.play()
                    refreshPlayButton()
                }
            }
        }
        controls.addView(playButton, LinearLayout.LayoutParams(0, 44, 0.9f))

        controls.addView(button("■").apply {
            textSize = 16f
            setOnClickListener {
                player?.stop()
                player?.seekTo(0)
                refreshPlayButton()
                status.text = "STOPPED"
            }
        }, LinearLayout.LayoutParams(0, 44, 0.8f))

        controls.addView(button("10↷").apply {
            setOnClickListener { player?.let { p ->
                val target = if (p.duration > 0) (p.currentPosition + 10_000).coerceAtMost(p.duration) else p.currentPosition + 10_000
                p.seekTo(target)
            } }
        }, LinearLayout.LayoutParams(0, 44, 0.8f))

        controls.addView(button("RESET").apply {
            setOnClickListener {
                surroundLevel = 0
                bassLevel = 0
                surroundLabel.text = "SURROUND 0%"
                bassLabel.text = "BASS 0%"
                applyAudioEffects()
            }
        }, LinearLayout.LayoutParams(0, 44, 0.8f))

        controls.addView(button("SAVE WAV", true).apply {
            setOnClickListener {
                if (selectedAudioUri == null) status.text = "Open an audio file first to export WAV."
                else exportPicker.launch("ROYAL_SPATIAL_AUDIO.wav")
            }
        }, LinearLayout.LayoutParams(0, 44, 1.1f))
        dock.addView(controls, LinearLayout.LayoutParams(-1, 50))

        val soundRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 2, 4, 0)
        }
        surroundLabel = label("SURROUND $surroundLevel%", 10f, GOLD)
        soundRow.addView(surroundLabel, LinearLayout.LayoutParams(92, 28))
        soundRow.addView(SeekBar(this).apply {
            max = 100
            progress = surroundLevel
            setOnSeekBarChangeListener(seekListener { value ->
                surroundLevel = value
                surroundLabel.text = "SURROUND $value%"
                applyAudioEffects()
            })
        }, LinearLayout.LayoutParams(0, 30, 1f))

        bassLabel = label("BASS $bassLevel%", 10f, GOLD)
        soundRow.addView(bassLabel, LinearLayout.LayoutParams(66, 28))
        soundRow.addView(SeekBar(this).apply {
            max = 100
            progress = bassLevel
            setOnSeekBarChangeListener(seekListener { value ->
                bassLevel = value
                bassLabel.text = "BASS $value%"
                applyAudioEffects()
            })
        }, LinearLayout.LayoutParams(0, 30, 1f))
        dock.addView(soundRow, LinearLayout.LayoutParams(-1, 32))

        root.addView(dock, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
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
            if (player?.isPlaying == true) "Ⅱ PAUSE" else "▶ PLAY"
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
