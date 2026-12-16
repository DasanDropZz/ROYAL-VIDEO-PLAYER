package com.royal.videoplayer

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.setPadding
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
        // Familiar portrait-first player layout. The whole page scrolls on short screens.
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(12)
        }
        val scroller = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            addView(page)
        }

        page.addView(label("ROYAL VIDEO PLAYER", 22f, GOLD), LinearLayout.LayoutParams(-1, 48))

        val openVideo = button("OPEN VIDEO", true).apply {
            textSize = 15f
            minHeight = 52
            minimumHeight = 52
            setOnClickListener { videoPicker.launch("video/*") }
        }
        page.addView(openVideo, LinearLayout.LayoutParams(-1, 56))

        val openAudio = button("OPEN AUDIO").apply {
            textSize = 14f
            minHeight = 48
            minimumHeight = 48
            setOnClickListener { audioPicker.launch(arrayOf("audio/*")) }
        }
        page.addView(openAudio, LinearLayout.LayoutParams(-1, 52))

        playerView = PlayerView(this).apply {
            useController = true
            controllerAutoShow = true
            controllerShowTimeoutMs = 4000
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(Color.BLACK)
            setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT)
        }
        page.addView(playerView, LinearLayout.LayoutParams(-1, 260))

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

    private fun seekListener(onProgress: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            if (fromUser) onProgress(progress)
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
        override fun onStopTrackingTouch(seekBar: SeekBar?) {}
    }

    private fun playMedia(uri: Uri, isAudio: Boolean) {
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
