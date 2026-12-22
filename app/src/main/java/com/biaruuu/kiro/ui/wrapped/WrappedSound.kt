package com.biaruuu.kiro.ui.wrapped

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import com.biaruuu.kiro.R

internal enum class Sfx(val res: Int, val volume: Float) {
    WHOOSH(R.raw.wrapped_whoosh, 0.7f),
    IMPACT(R.raw.wrapped_impact, 0.9f),
    TICK(R.raw.wrapped_tick, 0.35f),
    POP(R.raw.wrapped_pop, 0.55f),
    SPARKLE(R.raw.wrapped_sparkle, 0.6f),
    RISER(R.raw.wrapped_riser, 0.7f),
}

/**
 * The story's background music and effects. The sounds are Kiro's own (made for Wrapped).
 * Every call is safe: a phone that can't play them just stays quiet.
 */
internal class WrappedSound(context: Context, muted: Boolean) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attributes).build()
    private val ids = Sfx.entries.associateWith { pool.load(app, it.res, 1) }
    private val music: MediaPlayer? = try {
        MediaPlayer.create(app, R.raw.wrapped_music, attributes, manager?.generateAudioSessionId() ?: 0)?.apply {
            isLooping = true
            setVolume(0.55f, 0.55f)
        }
    } catch (_: Exception) {
        null
    }
    private var focus: AudioFocusRequest? = null
    private var running = false

    var muted = muted
        set(value) {
            field = value
            update()
        }

    /** True while the story is on screen and not paused. */
    var playing = false
        set(value) {
            field = value
            update()
        }

    private fun update() {
        val want = playing && !muted
        if (want == running) return
        running = want
        try {
            if (want) {
                if (focus == null) {
                    // Other music pauses while Wrapped plays and comes back afterwards.
                    focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes)
                        .build().also { manager?.requestAudioFocus(it) }
                }
                music?.start()
                pool.autoResume()
            } else {
                music?.pause()
                pool.autoPause()
                if (muted) abandon()
            }
        } catch (_: Exception) {
        }
    }

    fun play(sfx: Sfx) {
        if (!running) return
        ids[sfx]?.let { pool.play(it, sfx.volume, sfx.volume, 1, 0, 1f) }
    }

    private fun abandon() {
        focus?.let { manager?.abandonAudioFocusRequest(it) }
        focus = null
    }

    fun release() {
        running = false
        try {
            music?.release()
            pool.release()
            abandon()
        } catch (_: Exception) {
        }
    }
}
