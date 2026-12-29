package com.lex90s.videodownloader

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

/**
 * Plays one video from the library, full screen. Tap the picture to show or
 * hide the controls. It uses Media3, Google's free video player for Android.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private lateinit var screen: PlayerView
    private var player: ExoPlayer? = null

    // Where playback was, so leaving the app and coming back carries on from there.
    private var position = 0L
    private var playing = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        position = savedInstanceState?.getLong(POSITION) ?: 0L
        playing = savedInstanceState?.getBoolean(PLAYING) ?: true
        title = intent.getStringExtra(EXTRA_TITLE)

        screen = PlayerView(this).apply {
            setBackgroundColor(Color.BLACK)
            setShowNextButton(false)
            setShowPreviousButton(false)
        }
        setContentView(screen)

        // Hide the clock and buttons at the edges. Swipe from an edge to see them.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, screen).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onStart() {
        super.onStart()
        val video = intent.data ?: return finish()
        player = ExoPlayer.Builder(this).build().also {
            // Pause other apps' music, and pause when headphones are unplugged.
            it.setAudioAttributes(AudioAttributes.DEFAULT, true)
            it.setHandleAudioBecomingNoisy(true)
            it.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    // Don't let the phone go to sleep in the middle of a video.
                    val keepOn = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    if (isPlaying) window.addFlags(keepOn) else window.clearFlags(keepOn)
                }

                override fun onPlayerError(error: PlaybackException) = openElsewhere()
            })
            it.setMediaItem(MediaItem.fromUri(video), position)
            it.playWhenReady = playing
            it.prepare()
            screen.player = it
        }
    }

    override fun onStop() {
        player?.let {
            position = it.currentPosition
            playing = it.playWhenReady
            it.release()
        }
        player = null
        screen.player = null
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(POSITION, player?.currentPosition ?: position)
        outState.putBoolean(PLAYING, player?.playWhenReady ?: playing)
    }

    /** For the rare video this player can't handle: let the phone's own player try. */
    private fun openElsewhere() {
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(intent.data, "video/mp4")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "This video can't be played.", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    companion object {
        const val EXTRA_TITLE = "title"
        private const val POSITION = "position"
        private const val PLAYING = "playing"
    }
}
