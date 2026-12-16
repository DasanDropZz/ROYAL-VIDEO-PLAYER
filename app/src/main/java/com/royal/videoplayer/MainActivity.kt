package com.royal.videoplayer

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.TextUtils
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
    private lateinit var timeline: SeekBar
    private lateinit var currentTimeLabel: TextView
    private lateinit var durationLabel: TextView
    private lateinit var mediaTitle: TextView
    private var isSeekingByUser = false
    private lateinit var emptyState: TextView
    private lateinit var controlsDock: LinearLayout
    private lateinit var controlsTopBar: LinearLayout
    private val controlsHandler = Handler(Looper.getMainLooper())
    private val hideControlsTask = Runnable { hidePlayerControls() }
    private val progressTask = object : Runnable { override fun run() { updateTimeline(); controlsHandler.postDelayed(this, 250L) } }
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


    private lateinit var fileTitle: TextView
    private lateinit var timeLabel: TextView
    private lateinit var durationLabel: TextView
    private lateinit var timeline: SeekBar
    private lateinit var volumeSlider: SeekBar
    private var userSeeking = false
    private var subtitlesEnabled = true
    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressTask = object : Runnable {
        override fun run() {
            updateTimeline()
            progressHandler.postDelayed(this, 250L)
        }
    }

    private fun buildInterface() {
        status = label("", 10f, Color.rgb(190, 230, 240))
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 8, 12, 8)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(9, 39, 51), Color.rgb(10, 20, 31), Color.rgb(4, 9, 16))
            )
        }

        // Floating glass toolbar inspired by the reference player.
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassBackground(24f)
            setPadding(8, 4, 8, 4)
        }
        toolbar.addView(button("‹").apply {
            textSize = 25f
            background = glassButton()
            setOnClickListener { player?.seekTo(0) }
        }, LinearLayout.LayoutParams(44, 42).apply { marginEnd = 7 })
        toolbar.addView(button("＋ OPEN").apply {
            textSize = 11f
            background = glassButton(true)
            setOnClickListener { showOpenMenu(this) }
        }, LinearLayout.LayoutParams(78, 42).apply { marginEnd = 8 })
        fileTitle = label("ROYAL PLAYER  •  Select media", 12f, Color.rgb(220, 244, 248)).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        }
        toolbar.addView(fileTitle, LinearLayout.LayoutParams(0, 42, 1f))
        toolbar.addView(button("SAVE").apply {
            textSize = 10f
            background = glassButton()
            setOnClickListener { saveCurrentMedia() }
        }, LinearLayout.LayoutParams(58, 42).apply { marginStart = 7 })
        toolbar.addView(button("SHARE").apply {
            textSize = 10f
            background = glassButton()
            setOnClickListener { shareCurrentMedia() }
        }, LinearLayout.LayoutParams(62, 42).apply { marginStart = 6 })
        root.addView(toolbar, LinearLayout.LayoutParams(-1, 52))
        
        val screenFrame = FrameLayout(this).apply {
            background = glassBackground(24f)
            setPadding(2)
        }
        playerView = PlayerView(this).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(Color.BLACK)
            setResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT)
        }
        emptyState = label("ROYAL PLAYER\n\n＋ OPEN  •  Choose a video or audio file", 18f, Color.rgb(185, 230, 240)).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            background = glassBackground(22f)
        }
        screenFrame.addView(playerView, FrameLayout.LayoutParams(-1, -1))
        screenFrame.addView(emptyState, FrameLayout.LayoutParams(-1, -1))
        root.addView(screenFrame, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            topMargin = 8
            bottomMargin = 8
        })

        // One separate glass transport panel with a live, animated seek cursor.
        controlsDock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassBackground(24f)
            setPadding(12, 7, 12, 8)
        }
        val timelineRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        timeLabel = label("00:00", 11f, Color.rgb(210, 238, 244))
        durationLabel = label("00:00", 11f, Color.rgb(170, 200, 210)).apply { gravity = Gravity.CENTER }
        timelineRow.addView(timeLabel, LinearLayout.LayoutParams(48, 30))
        timeline = SeekBar(this).apply {
            max = 1000
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val d = player?.duration ?: 0L
                        if (d > 0) timeLabel.text = formatTime(d * progress / 1000L)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) { userSeeking = true; showPlayerControls() }
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val d = player?.duration ?: 0L
                    if (d > 0) player?.seekTo(d * (seekBar?.progress ?: 0) / 1000L)
                    userSeeking = false
                    showPlayerControls()
                }
            })
        }
        timelineRow.addView(timeline, LinearLayout.LayoutParams(0, 34, 1f))
        timelineRow.addView(durationLabel, LinearLayout.LayoutParams(48, 30))
        controlsDock.addView(timelineRow, LinearLayout.LayoutParams(-1, 34))

        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun addControl(text: String, width: Int = 54, action: () -> Unit) {
            controlsRow.addView(button(text).apply {
                textSize = 12f
                background = glassButton()
                setOnClickListener { action(); showPlayerControls() }
            }, LinearLayout.LayoutParams(width, 46).apply { marginEnd = 6 })
        }
        addControl("⏮", 48) { player?.let { p -> p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L)) } }
        playButton = button("▶").apply {
            textSize = 19f
            background = glassButton(true)
            setOnClickListener {
                player?.let { if (it.isPlaying) it.pause() else it.play() }
                refreshPlayButton()
                showPlayerControls()
            }
        }
        controlsRow.addView(playButton, LinearLayout.LayoutParams(62, 48).apply { marginEnd = 6 })
        addControl("⏭", 48) {
            player?.let { p ->
                val d = p.duration
                p.seekTo(if (d > 0) (p.currentPosition + 10_000L).coerceAtMost(d) else p.currentPosition + 10_000L)
            }
        }
        addControl("CC", 48) { toggleSubtitles() }
        addControl("☷", 48) { showQueue() }
        addControl("⋯", 48) { showPlaybackMenu(itAnchor = controlsRow) }
        val volumeBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        volumeBox.addView(label("🔊", 12f), LinearLayout.LayoutParams(28, 36))
        volumeSlider = SeekBar(this).apply {
            max = 100
            progress = 100
            setOnSeekBarChangeListener(seekListener { value -> player?.volume = value / 100f })
        }
        volumeBox.addView(volumeSlider, LinearLayout.LayoutParams(0, 36, 1f))
        controlsRow.addView(volumeBox, LinearLayout.LayoutParams(0, 46, 1f))
        controlsDock.addView(controlsRow, LinearLayout.LayoutParams(-1, 50))
        root.addView(controlsDock, LinearLayout.LayoutParams(-1, 96))

        setContentView(root)
        screenFrame.setOnClickListener { showPlayerControls() }
        playerView.setOnClickListener { showPlayerControls() }
        emptyState.setOnClickListener { showOpenMenu(it) }
        showPlayerControls()
        progressHandler.removeCallbacks(progressTask)
        progressHandler.post(progressTask)
    }

    private fun formatTime(ms: Long): String {
        if (ms < 0L || ms == androidx.media3.common.C.TIME_UNSET) return "00:00"
        val total = ms / 1000L
        return String.format(java.util.Locale.US, "%02d:%02d", total / 60L, total % 60L)
    }

    private fun updateTimeline() {
        val p = player ?: return
        val duration = p.duration
        val current = p.currentPosition
        if (!userSeeking) {
            timeline.progress = if (duration > 0L) ((current * 1000L) / duration).toInt().coerceIn(0, 1000) else 0
            timeLabel.text = formatTime(current)
        }
        durationLabel.text = formatTime(duration)
        refreshPlayButton()
    }

    private fun showOpenMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add("Open Video").setOnMenuItemClickListener { videoPicker.launch("video/*"); true }
        menu.menu.add("Open Audio").setOnMenuItemClickListener { audioPicker.launch(arrayOf("audio/*")); true }
        menu.show()
    }

    private fun saveCurrentMedia() {
        val uri = selectedMediaUri ?: run { status.text = "Open a media file first"; return }
        copyUriToClipboard(uri, "ROYAL PLAYER SAVED MEDIA")
        Toast.makeText(this, "Media link saved to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun shareCurrentMedia() {
        val uri = selectedMediaUri ?: run { status.text = "Open a media file first"; return }
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = contentResolver.getType(uri) ?: "*/*"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(android.content.Intent.createChooser(intent, "Share media"))
    }

    private fun toggleSubtitles() {
        val p = player ?: run { status.text = "Open a video first"; return }
        subtitlesEnabled = !subtitlesEnabled
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, !subtitlesEnabled)
            .build()
        status.text = if (subtitlesEnabled) "Subtitles enabled when available" else "Subtitles hidden"
    }

    private fun showQueue() {
        val title = fileTitle.text.toString()
        android.app.AlertDialog.Builder(this)
            .setTitle("PLAYING NOW")
            .setMessage(title)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showPlaybackMenu(itAnchor: View) {
        val menu = PopupMenu(this, itAnchor)
        menu.menu.add("Open Video").setOnMenuItemClickListener { videoPicker.launch("video/*"); true }
        menu.menu.add("Open Audio").setOnMenuItemClickListener { audioPicker.launch(arrayOf("audio/*")); true }
        menu.menu.add("Reset sound effects").setOnMenuItemClickListener {
            surroundLevel = 0
            bassLevel = 0
            applyAudioEffects()
            true
        }
        menu.show()
    }

    private fun showPlayerControls() {
        if (!::controlsDock.isInitialized) return
        controlsTopBar.visibility = View.VISIBLE
        controlsDock.visibility = View.VISIBLE
        controlsDock.animate().alpha(1f).setDuration(180).start()
        controlsHandler.removeCallbacks(hideControlsTask)
        controlsHandler.postDelayed(hideControlsTask, 5_000L)
    }

    private fun hidePlayerControls() {
        if (!::controlsDock.isInitialized || !::controlsTopBar.isInitialized) return
        controlsTopBar.visibility = View.GONE
        controlsDock.animate().alpha(0f).setDuration(220).withEndAction { controlsDock.visibility = View.GONE }.start()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) showPlayerControls()
        return super.dispatchTouchEvent(ev)
    }


    private fun formatTime(ms: Long): String {
        if (ms < 0 || ms == androidx.media3.common.C.TIME_UNSET) return "00:00"
        val total = ms / 1000L
        return if (total >= 3600L) String.format("%d:%02d:%02d", total / 3600L, (total % 3600L) / 60L, total % 60L)
        else String.format("%02d:%02d", total / 60L, total % 60L)
    }

    private fun updateTimeline() {
        val p = player ?: return
        val duration = p.duration
        if (duration > 0) {
            if (!isSeekingByUser) timeline.progress = ((p.currentPosition * 1000L) / duration).toInt().coerceIn(0, 1000)
            currentTimeLabel.text = formatTime(p.currentPosition)
            durationLabel.text = formatTime(duration)
        } else {
            if (!isSeekingByUser) timeline.progress = 0
            currentTimeLabel.text = formatTime(p.currentPosition)
            durationLabel.text = "00:00"
        }
    }

    private fun shareCurrentMedia() {
        val uri = selectedMediaUri ?: run { status.text = "Open a video first."; return }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = contentResolver.getType(uri) ?: "video/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Share video"))
    }

    private fun showVolumePopup(anchor: View) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 12, 18, 12)
            background = glassBackground(18f)
        }
        panel.addView(label("VOLUME", 12f, Color.WHITE))
        val seek = SeekBar(this).apply { max = 100; progress = ((player?.volume ?: 1f) * 100).toInt() }
        seek.setOnSeekBarChangeListener(seekListener { player?.volume = it / 100f })
        panel.addView(seek, LinearLayout.LayoutParams(220, 40))
        android.widget.PopupWindow(panel, -2, -2, true).apply {
            isOutsideTouchable = true
            elevation = 14f
            showAsDropDown(anchor)
        }
    }

    private fun showQueuePopup(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add("Open another video").setOnMenuItemClickListener { videoPicker.launch("video/*"); true }
        menu.menu.add("Open audio file").setOnMenuItemClickListener { audioPicker.launch(arrayOf("audio/*")); true }
        menu.menu.add("Current media info").setOnMenuItemClickListener {
            status.text = selectedMediaUri?.lastPathSegment ?: "No media loaded"; true
        }
        menu.show()
    }

    private fun showPlayerMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add("Open video").setOnMenuItemClickListener { videoPicker.launch("video/*"); true }
        menu.menu.add("Open audio").setOnMenuItemClickListener { audioPicker.launch(arrayOf("audio/*")); true }
        menu.menu.add("Share current media").setOnMenuItemClickListener { shareCurrentMedia(); true }
        menu.menu.add("Export spatial WAV").setOnMenuItemClickListener {
            if (selectedAudioUri == null) status.text = "Open an audio file first."
            else exportPicker.launch("ROYAL_SPATIAL_AUDIO.wav")
            true
        }
        menu.show()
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
        if (::mediaTitle.isInitialized) mediaTitle.text = uri.lastPathSegment ?: "Now Playing"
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
            if (player?.isPlaying == true) "Ⅱ" else "▶"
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
        controlsHandler.removeCallbacks(progressTask)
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
