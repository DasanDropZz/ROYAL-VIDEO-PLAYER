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

    private val videoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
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
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        // Keep Android status and navigation bars visible; never force immersive full-screen.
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
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(6)
            clipChildren = false
            clipToPadding = false
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(2, 0, 2, 4)
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(label("ROYAL", 17f, GOLD))
        brand.addView(label("VIDEO PLAYER", 8f, MUTED))
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 0.8f))
        header.addView(button("OPEN VIDEO", true).apply {
            setOnClickListener { videoPicker.launch(arrayOf("video/*")) }
        }, LinearLayout.LayoutParams(0, 38, 1.15f))
        header.addView(button("OPEN AUDIO").apply {
            setOnClickListener { audioPicker.launch(arrayOf("audio/*")) }
        }, LinearLayout.LayoutParams(0, 38, 1.15f))
        root.addView(header)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 10f
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        playerView = PlayerView(this).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(Color.BLACK)
        }
        left.addView(playerView, LinearLayout.LayoutParams(-1, 0, 1f))

        val transport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(1, 2, 1, 1)
            setBackgroundColor(BG)
        }
        transport.addView(button("↶ 10s").apply { setOnClickListener { player?.seekBack() } },
            LinearLayout.LayoutParams(0, -2, 1f))
        playButton = button("▶ PLAY", true).apply {
            setOnClickListener {
                val p = player ?: return@setOnClickListener
                if (p.isPlaying) p.pause() else {
                    if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
                    p.play()
                }
                refreshPlayButton()
            }
        }
        transport.addView(playButton, LinearLayout.LayoutParams(0, -2, 1.2f))
        transport.addView(button("■ STOP").apply {
            setOnClickListener { player?.pause(); player?.seekTo(0); refreshPlayButton() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        transport.addView(button("10s ↷").apply { setOnClickListener { player?.seekForward() } },
            LinearLayout.LayoutParams(0, -2, 1f))
        left.addView(transport)
        body.addView(left, LinearLayout.LayoutParams(0, -1, 7f))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PANEL)
            setPadding(8)
        }
        panel.addView(label("ROYAL SOUND ENGINE", 14f, GOLD))
        panel.addView(label("VIRTUAL 3D SURROUND", 11f, Color.WHITE))
        surroundLabel = label("Effect strength  •  $surroundLevel%", 10f, MUTED)
        panel.addView(surroundLabel)
        panel.addView(SeekBar(this).apply {
            max = 100
            progress = surroundLevel
            setOnSeekBarChangeListener(seekListener { value ->
                surroundLevel = value
                surroundLabel.text = "Effect strength  •  $value%"
                applyAudioEffects()
            })
        })
        panel.addView(label("BASS ENHANCER", 11f, Color.WHITE))
        bassLabel = label("Bass level  •  $bassLevel%", 10f, MUTED)
        panel.addView(bassLabel)
        panel.addView(SeekBar(this).apply {
            max = 100
            progress = bassLevel
            setOnSeekBarChangeListener(seekListener { value ->
                bassLevel = value
                bassLabel.text = "Bass level  •  $value%"
                applyAudioEffects()
            })
        })
        panel.addView(button("RESET SOUND").apply {
            setOnClickListener {
                surroundLevel = 0
                bassLevel = 0
                surroundLabel.text = "Effect strength  •  0%"
                bassLabel.text = "Bass level  •  0%"
                applyAudioEffects()
            }
        })
        panel.addView(button("EXPORT 3D WAV", true).apply {
            setOnClickListener {
                if (selectedAudioUri == null) status.text = "Open an audio file first to export."
                else exportPicker.launch("ROYAL_SPATIAL_AUDIO.wav")
            }
        })
        panel.addView(label("Exports processed stereo WAV", 9f, MUTED))
        // Controls remain reachable on short landscape screens instead of being clipped.
        val panelScroll = ScrollView(this).apply {
            isFillViewport = false
            setBackgroundColor(PANEL)
            addView(panel)
        }
        body.addView(panelScroll, LinearLayout.LayoutParams(0, -1, 3f))
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))

        status = label("READY  •  Open a video or audio file", 10f, GOLD).apply {
            gravity = Gravity.CENTER
            setPadding(4, 7, 4, 2)
        }
        root.addView(status)
        setContentView(root)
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
