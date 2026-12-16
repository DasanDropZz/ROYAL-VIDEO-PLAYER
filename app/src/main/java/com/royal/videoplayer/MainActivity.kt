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
import android.widget.ScrollView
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
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = Color.rgb(8, 10, 16)
        window.navigationBarColor = Color.rgb(8, 10, 16)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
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

    private fun buildInterface() {
        // VLC-inspired layout: a clear toolbar and a dedicated File menu.
        val statusBarHeight = resources.getIdentifier("status_bar_height", "dimen", "android")
            .takeIf { it > 0 }?.let { resources.getDimensionPixelSize(it) } ?: (24 * resources.displayMetrics.density).toInt()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            // Explicit safe-area spacing prevents the toolbar hiding behind Android status icons.
            setPadding(10, statusBarHeight + 8, 10, 10)
        }
        val scroller = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            addView(page)
        }

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(PANEL)
            setPadding(12, 4, 8, 4)
        }
        toolbar.addView(label("ROYAL PLAYER", 19f, GOLD),
            LinearLayout.LayoutParams(0, 54, 1f))
        val fileMenuButton = button("FILE  ▾", true).apply {
            textSize = 14f
            minHeight = 44
            minimumHeight = 44
            setOnClickListener { showFileMenu(this) }
        }
        toolbar.addView(fileMenuButton, LinearLayout.LayoutParams(104, 48))
        page.addView(toolbar, LinearLayout.LayoutParams(-1, 58))

        page.addView(label("VIDEO / AUDIO PLAYER", 12f, MUTED).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, 34))

        playerView = PlayerView(this).apply {
            useController = true
            controllerAutoShow = true
            controllerShowTimeoutMs = 4000
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(Color.BLACK)
            setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT)
        }
        page.addView(playerView, LinearLayout.LayoutParams(-1, 230))

        val transport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(PANEL)
            setPadding(4, 6, 4, 6)
        }
        val backButton = button("↶ 10s").apply {
            setOnClickListener { player?.let { p -> p.seekTo((p.currentPosition - 10_000).coerceAtLeast(0)) } }
        }
        transport.addView(backButton, LinearLayout.LayoutParams(0, 48, 1f))
        playButton = button("▶ PLAY", true).apply {
            textSize = 14f
            setOnClickListener {
                player?.let { p ->
                    if (p.isPlaying) p.pause() else p.play()
                    refreshPlayButton()
                }
            }
        }
        transport.addView(playButton, LinearLayout.LayoutParams(0, 48, 1.25f))
        transport.addView(button("■ STOP").apply {
            setOnClickListener {
                player?.stop()
                player?.seekTo(0)
                refreshPlayButton()
                status.text = "STOPPED"
            }
        }, LinearLayout.LayoutParams(0, 48, 1f))
        transport.addView(button("10s ↷").apply {
            setOnClickListener { player?.let { p -> p.seekTo((p.currentPosition + 10_000).coerceAtMost(p.duration.coerceAtLeast(0))) } }
        }, LinearLayout.LayoutParams(0, 48, 1f))
        page.addView(transport, LinearLayout.LayoutParams(-1, 60))

        status = label("READY  •  Choose a video or audio file", 12f, GOLD).apply {
            gravity = Gravity.CENTER
            setPadding(4, 12, 4, 12)
        }
        page.addView(status, LinearLayout.LayoutParams(-1, -2))

        val soundCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PANEL)
            setPadding(12)
        }
        soundCard.addView(label("SOUND SETTINGS", 16f, GOLD))
        soundCard.addView(label("VIRTUAL 3D SURROUND", 12f, Color.WHITE))
        surroundLabel = label("Effect strength  •  $surroundLevel%", 11f, MUTED)
        soundCard.addView(surroundLabel)
        soundCard.addView(SeekBar(this).apply {
            max = 100
            progress = surroundLevel
            setOnSeekBarChangeListener(seekListener { value ->
                surroundLevel = value
                surroundLabel.text = "Effect strength  •  $value%"
                applyAudioEffects()
            })
        })
        soundCard.addView(label("BASS ENHANCER", 12f, Color.WHITE))
        bassLabel = label("Bass level  •  $bassLevel%", 11f, MUTED)
        soundCard.addView(bassLabel)
        soundCard.addView(SeekBar(this).apply {
            max = 100
            progress = bassLevel
            setOnSeekBarChangeListener(seekListener { value ->
                bassLevel = value
                bassLabel.text = "Bass level  •  $value%"
                applyAudioEffects()
            })
        })
        soundCard.addView(button("RESET SOUND").apply {
            setOnClickListener {
                surroundLevel = 0
                bassLevel = 0
                surroundLabel.text = "Effect strength  •  0%"
                bassLabel.text = "Bass level  •  0%"
                applyAudioEffects()
            }
        }, LinearLayout.LayoutParams(-1, 48))
        soundCard.addView(button("EXPORT SPATIAL WAV", true).apply {
            setOnClickListener {
                if (selectedAudioUri == null) status.text = "Open an audio file first to export."
                else exportPicker.launch("ROYAL_SPATIAL_AUDIO.wav")
            }
        }, LinearLayout.LayoutParams(-1, 48))
        page.addView(soundCard, LinearLayout.LayoutParams(-1, -2))
        setContentView(scroller)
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
