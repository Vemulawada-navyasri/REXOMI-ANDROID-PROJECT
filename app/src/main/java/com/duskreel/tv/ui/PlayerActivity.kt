package com.duskreel.tv.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.duskreel.tv.data.MediaItem
import com.duskreel.tv.data.Store
import java.util.Locale

/** Native playback with android.media.MediaPlayer rendering into a SurfaceView. */
class PlayerActivity : BaseActivity(), SurfaceHolder.Callback {

    private var item: MediaItem? = null
    private var season = 0
    private var episode = 0

    private var player: MediaPlayer? = null
    private var holder: SurfaceHolder? = null
    private var prepared = false
    private var completed = false
    private var wantPlay = true
    private var position = 0
    private var duration = 0
    private var seekTarget = -1
    private var windowed = false
    private var videoWidth = 0
    private var videoHeight = 0
    private var ticks = 0

    private lateinit var root: FrameLayout
    private lateinit var surface: SurfaceView
    private lateinit var spinner: ProgressBar
    private lateinit var controls: LinearLayout
    private lateinit var errorPanel: LinearLayout
    private lateinit var errorText: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var time: TextView
    private lateinit var playButton: Button
    private lateinit var audioButton: Button
    private lateinit var sizeButton: Button

    private val handler = Handler(Looper.getMainLooper())
    private val hide = Runnable { if (wantPlay && !completed && prepared) controls.visibility = View.GONE }
    private val prepareTimeout = Runnable { if (!prepared) fail("The video took too long to load.") }
    private val ticker = object : Runnable {
        override fun run() {
            updatePosition()
            if (++ticks % 10 == 0) saveProgress() // every five seconds
            handler.postDelayed(this, 500)
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause()
    }
    private var focusRequest: AudioFocusRequest? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        item = intent.item()
        season = intent.getIntExtra("season", 0)
        episode = intent.getIntExtra("episode", 0)
        val current = item
        if (current != null && app.profileId != null && !intent.getBooleanExtra("restart", false)) {
            app.store.progress(profileId, current, season, episode)
                ?.takeIf { Store.isResumable(it.positionMs, it.durationMs) }
                ?.let { position = it.positionMs.toInt() }
        }
        savedInstanceState?.let { position = it.getInt("position", position) }
        buildViews()
    }

    private fun buildViews() {
        root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        surface = SurfaceView(this)
        surface.holder.addCallback(this)
        root.addView(surface, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        root.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) surface.post { fitVideo() }
        }

        spinner = ProgressBar(this)
        root.addView(spinner, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER))

        val label = intent.getStringExtra("label").orEmpty()
        val title = listOf(item?.title ?: "Player test", label).filter { it.isNotEmpty() }.joinToString("  •  ")
        time = text("0:00 / 0:00", 18f)
        seekBar = SeekBar(this).apply {
            isFocusable = true
            keyProgressIncrement = SEEK_STEP
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    if (fromUser) { seek(value); showControls() }
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        }
        playButton = button("Pause") { toggle() }
        audioButton = button("Audio") { chooseAudio() }
        sizeButton = button("Windowed") { windowed = !windowed; applyWindowMode() }
        controls = column().apply {
            setPadding(dp(SAFE_H), dp(16), dp(SAFE_H), dp(SAFE_V))
            setBackgroundColor(0xCC0E0C1D.toInt())
            add(text(title, 22f, bold = true, lines = 1))
            add(text("Sample video: every title plays the same reference file.", 14f, Palette.MUTED))
            add(seekBar, MATCH, top = 8)
            add(time, top = 2)
            add(row().apply {
                add(button("−10 s") { seekBy(-SEEK_STEP) }, end = 12)
                add(playButton, end = 12)
                add(button("+10 s") { seekBy(SEEK_STEP) }, end = 12)
                add(button("Start over") { seek(0); play() }, end = 12)
                add(audioButton, end = 12)
                add(sizeButton)
            }, top = 10)
        }
        root.addView(controls, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        errorText = text("", 20f).apply { gravity = Gravity.CENTER }
        val retry = button("Retry") { errorPanel.visibility = View.GONE; start() }
        errorPanel = column().apply {
            gravity = Gravity.CENTER
            setBackgroundColor(Palette.BG)
            visibility = View.GONE
            add(errorText)
            add(row().apply { add(retry, end = 16); add(button("Back") { finish() }) }, top = 20)
        }
        root.addView(errorPanel, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)
        playButton.requestFocus()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        this.holder = holder
        start()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        saveProgress()
        release()
        this.holder = null
    }

    private fun start() {
        val target = holder ?: return
        release()
        spinner.visibility = View.VISIBLE
        val media = MediaPlayer()
        player = media
        try {
            media.setAudioAttributes(attributes())
            media.setDisplay(target)
            media.setOnPreparedListener { onPrepared(it) }
            media.setOnVideoSizeChangedListener { _, w, h -> videoWidth = w; videoHeight = h; fitVideo() }
            media.setOnSeekCompleteListener { seekTarget = -1; updatePosition() }
            media.setOnCompletionListener {
                completed = true
                wantPlay = false
                position = duration
                saveProgress()
                playButton.text = "Replay"
                showControls()
                playButton.requestFocus()
            }
            media.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) spinner.visibility = View.VISIBLE
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) spinner.visibility = View.GONE
                false
            }
            media.setOnErrorListener { _, what, extra ->
                fail("The video could not be played (error $what / $extra). Check the network connection.")
                true
            }
            media.setDataSource(VIDEO_URL)
            media.prepareAsync()
            handler.postDelayed(prepareTimeout, 30_000)
        } catch (e: Exception) {
            fail("The video could not be opened: ${e.userMessage()}")
        }
    }

    private fun onPrepared(media: MediaPlayer) {
        handler.removeCallbacks(prepareTimeout)
        prepared = true
        spinner.visibility = View.GONE
        duration = media.duration.coerceAtLeast(0)
        seekBar.max = duration
        seekBar.keyProgressIncrement = SEEK_STEP
        if (position >= duration) position = 0
        if (position > 0) {
            seek(position)
            Toast.makeText(this, "Resumed at ${clock(position)}", Toast.LENGTH_SHORT).show()
        }
        audioButton.text = when (val count = audioTracks().size) {
            0 -> "Audio: none"
            1 -> "Audio: 1 track"
            else -> "Audio: $count tracks"
        }
        if (wantPlay) play() else pause()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    private fun fail(message: String) {
        saveProgress()
        release()
        spinner.visibility = View.GONE
        controls.visibility = View.GONE
        errorText.text = message
        errorPanel.visibility = View.VISIBLE
        (errorPanel.getChildAt(1) as LinearLayout).getChildAt(0).requestFocus()
    }

    private fun release() {
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(prepareTimeout)
        player?.release()
        player = null
        prepared = false
        seekTarget = -1
    }

    private fun play() {
        val media = player ?: return
        wantPlay = true
        if (!prepared) return
        if (!requestFocus()) return
        if (completed) { completed = false; seek(0) }
        media.start()
        playButton.text = "Pause"
        showControls()
    }

    private fun pause() {
        wantPlay = false
        val media = player ?: return
        if (!prepared) return
        if (media.isPlaying) media.pause()
        playButton.text = "Play"
        saveProgress()
        showControls()
    }

    private fun toggle() = if (player?.isPlaying == true) pause() else play()

    private fun seekBy(delta: Int) = seek((if (seekTarget >= 0) seekTarget else position) + delta)

    private fun seek(target: Int) {
        val media = player ?: return
        if (!prepared) return
        val to = target.coerceIn(0, duration)
        seekTarget = to
        position = to
        if (to < duration) completed = false
        // SEEK_CLOSEST lands on the requested time rather than the previous key frame.
        if (Build.VERSION.SDK_INT >= 26) media.seekTo(to.toLong(), MediaPlayer.SEEK_CLOSEST) else media.seekTo(to)
        showTime()
        showControls()
    }

    private fun updatePosition() {
        val media = player ?: return
        if (!prepared) return
        if (seekTarget < 0 && !completed) position = media.currentPosition
        showTime()
    }

    private fun showTime() {
        seekBar.progress = position
        time.text = "${clock(position)} / ${clock(duration)}"
    }

    private fun clock(ms: Int): String {
        val s = ms / 1000
        return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    }

    private fun saveProgress() {
        val current = item ?: return
        val id = app.profileId ?: return
        if (!prepared) return
        app.store.saveProgress(id, current, season, episode, position.toLong(), duration.toLong())
    }

    private fun audioTracks(): List<Int> {
        val media = player ?: return emptyList()
        return runCatching {
            media.trackInfo.withIndex()
                .filter { it.value.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO }
                .map { it.index }
        }.getOrDefault(emptyList())
    }

    private fun chooseAudio() {
        val media = player ?: return
        if (!prepared) return
        val tracks = audioTracks()
        if (tracks.size < 2) {
            val reason = if (tracks.isEmpty()) "This video reports no audio track."
            else "This video has only one audio track, so there is nothing to switch to."
            Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
            return
        }
        val info = media.trackInfo
        val names = tracks.mapIndexed { n, index ->
            val language = info[index].language
            "Track ${n + 1}" + if (language.isNullOrEmpty() || language == "und") "" else " ($language)"
        }
        val selected = tracks.indexOf(media.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO))
        android.app.AlertDialog.Builder(this)
            .setTitle("Audio track")
            .setSingleChoiceItems(names.toTypedArray(), selected) { dialog, which ->
                runCatching { media.selectTrack(tracks[which]) }
                    .onFailure { Toast.makeText(this, "This device could not switch tracks.", Toast.LENGTH_LONG).show() }
                dialog.dismiss()
            }
            .show()
    }

    private fun applyWindowMode() {
        sizeButton.text = if (windowed) "Fullscreen" else "Windowed"
        surface.post { fitVideo() }
    }

    /** Letterboxes the video inside the screen, or inside a smaller frame in windowed mode. */
    private fun fitVideo() {
        if (videoWidth <= 0 || videoHeight <= 0 || root.width == 0) return
        val scale = if (windowed) 0.55f else 1f
        val boxWidth = root.width * scale
        val boxHeight = root.height * scale
        val ratio = minOf(boxWidth / videoWidth, boxHeight / videoHeight)
        surface.layoutParams = FrameLayout.LayoutParams(
            (videoWidth * ratio).toInt(), (videoHeight * ratio).toInt(),
            if (windowed) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.CENTER
        ).apply { topMargin = if (windowed) dp(SAFE_V) else 0 }
    }

    private fun showControls() {
        if (errorPanel.visibility == View.VISIBLE) return
        controls.visibility = View.VISIBLE
        handler.removeCallbacks(hide)
        handler.postDelayed(hide, 5_000)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (errorPanel.visibility == View.VISIBLE) return super.dispatchKeyEvent(event)
        val down = event.action == KeyEvent.ACTION_DOWN
        // Dedicated media keys work whether or not the controls are visible.
        val media: (() -> Unit)? = when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> ::toggle
            KeyEvent.KEYCODE_MEDIA_PLAY -> ::play
            KeyEvent.KEYCODE_MEDIA_PAUSE -> ::pause
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { { seekBy(SEEK_STEP) } }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { { seekBy(-SEEK_STEP) } }
            KeyEvent.KEYCODE_MEDIA_STOP -> ::finish
            else -> null
        }
        if (media != null) {
            if (down) media()
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (controls.visibility != View.VISIBLE) {
            val handled = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { if (down) seekBy(-SEEK_STEP); true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { if (down) seekBy(SEEK_STEP); true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (down) { showControls(); playButton.requestFocus() }
                    true
                }
                else -> false
            }
            if (handled) return true
        } else if (down) {
            showControls() // keep them up while the viewer is navigating
        }
        return super.dispatchKeyEvent(event)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (controls.visibility == View.VISIBLE && player?.isPlaying == true) {
            controls.visibility = View.GONE
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onPause() {
        updatePosition()
        pause()
        abandonFocus()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("position", position)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        release()
        super.onDestroy()
    }

    private fun attributes() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()

    private fun requestFocus(): Boolean {
        val manager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val result = if (Build.VERSION.SDK_INT >= 26) {
            val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes())
                .setOnAudioFocusChangeListener(focusListener)
                .build().also { focusRequest = it }
            manager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        val manager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) {
            focusRequest?.let { manager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(focusListener)
        }
    }

    companion object {
        const val VIDEO_URL = "https://samplelib.com/mp4/sample-30s.mp4"
        private const val SEEK_STEP = 10_000
    }
}
