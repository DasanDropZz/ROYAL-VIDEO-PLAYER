package com.royal.videoplayer

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.setPadding
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

class MainActivity : ComponentActivity() {

    private var exoPlayer: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var statusText: TextView
    private lateinit var playPauseButton: Button

    private val videoPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            uri?.let { selectedUri ->
                try {
                    contentResolver.takePersistableUriPermission(
                        selectedUri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                    // The provider may not support persistable permissions.
                }
                playVideo(selectedUri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        buildInterface()
    }

    private fun makeButton(label: String, gold: Boolean = false): Button {
        return Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            setTextColor(if (gold) Color.BLACK else Color.WHITE)
            setBackgroundColor(if (gold) Color.rgb(215, 180, 106) else Color.rgb(34, 39, 49))
            minHeight = 44
            minimumHeight = 44
            setPadding(8, 4, 8, 4)
        }
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(8, 10, 15))
            setPadding(12)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "ROYAL VIDEO PLAYER"
            textSize = 17f
            setTextColor(Color.rgb(224, 190, 119))
            letterSpacing = 0.06f
            setPadding(8, 4, 8, 4)
        }

        val openButton = makeButton("＋ OPEN VIDEO", true).apply {
            setOnClickListener { videoPicker.launch(arrayOf("video/*")) }
        }

        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(openButton)

        playerView = PlayerView(this).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(Color.BLACK)
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val backButton = makeButton("↶ 10s").apply {
            setOnClickListener { exoPlayer?.seekBack() }
        }

        playPauseButton = makeButton("▶ PLAY", true).apply {
            setOnClickListener {
                val player = exoPlayer ?: return@setOnClickListener
                if (player.isPlaying) {
                    player.pause()
                } else {
                    if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                    player.play()
                }
                updatePlayButton()
            }
        }

        val stopButton = makeButton("■ STOP").apply {
            setOnClickListener {
                exoPlayer?.let { player ->
                    player.pause()
                    player.seekTo(0)
                }
                statusText.text = "Stopped"
                updatePlayButton()
            }
        }

        val forwardButton = makeButton("10s ↷").apply {
            setOnClickListener { exoPlayer?.seekForward() }
        }

        listOf(backButton, playPauseButton, stopButton, forwardButton).forEach { button ->
            controls.addView(
                button,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(5, 3, 5, 3)
                }
            )
        }

        statusText = TextView(this).apply {
            text = "Select a video to play offline"
            textSize = 11f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(4, 2, 4, 2)
        }

        root.addView(header)
        root.addView(
            playerView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        root.addView(controls)
        root.addView(statusText)
        setContentView(root)
    }

    private fun updatePlayButton() {
        playPauseButton.text = if (exoPlayer?.isPlaying == true) "Ⅱ PAUSE" else "▶ PLAY"
    }

    private fun playVideo(uri: Uri) {
        exoPlayer?.release()
        exoPlayer = ExoPlayer.Builder(this)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build().also { player ->
            playerView.player = player
            player.setMediaItem(MediaItem.fromUri(uri))
            player.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    updatePlayButton()
                }
            })
            player.prepare()
            player.playWhenReady = true
        }
        statusText.text = "Playing selected video"
        updatePlayButton()
    }

    override fun onStop() {
        super.onStop()
        playerView.player = null
        exoPlayer?.release()
        exoPlayer = null
    }
}
