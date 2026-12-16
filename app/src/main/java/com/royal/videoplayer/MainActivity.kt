package com.royal.videoplayer

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.setPadding
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

class MainActivity : ComponentActivity() {

    private var exoPlayer: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var statusText: TextView

    private val videoPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            uri?.let { selectedUri ->
                try {
                    contentResolver.takePersistableUriPermission(
                        selectedUri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                    // Some document providers do not offer persistable permissions.
                }
                playVideo(selectedUri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(8, 10, 15))
            setPadding(20)
        }

        val title = TextView(this).apply {
            text = "ROYAL VIDEO PLAYER"
            textSize = 23f
            setTextColor(Color.rgb(224, 190, 119))
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
            setPadding(8, 18, 8, 6)
        }

        val subtitle = TextView(this).apply {
            text = "YOUR OFFLINE CINEMA"
            textSize = 11f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            letterSpacing = 0.20f
            setPadding(8, 0, 8, 18)
        }

        playerView = PlayerView(this).apply {
            useController = true
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(Color.BLACK)
        }

        val openButton = Button(this).apply {
            text = "OPEN VIDEO"
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.rgb(215, 180, 106))
            textSize = 14f
            setOnClickListener {
                videoPicker.launch(arrayOf("video/*"))
            }
        }

        statusText = TextView(this).apply {
            text = "Choose a video stored on your device to start playing."
            textSize = 12f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(8, 12, 8, 8)
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(
            playerView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        root.addView(
            openButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 18
            }
        )
        root.addView(statusText)
        setContentView(root)
    }

    private fun playVideo(uri: Uri) {
        exoPlayer?.release()
        exoPlayer = ExoPlayer.Builder(this).build().also { player ->
            playerView.player = player
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.playWhenReady = true
        }
        statusText.text = "Playing selected video"
    }

    override fun onStop() {
        super.onStop()
        playerView.player = null
        exoPlayer?.release()
        exoPlayer = null
    }
}
