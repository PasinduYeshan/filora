package com.yeshandev.kinematv.data

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink

/** How much later (positive) or sooner (negative) the sound is heard than the picture, in ms. Set from any thread. */
class AudioDelay {
    @Volatile var offsetMs: Long = 0
}

/**
 * Moves the sound against the picture. The player times its pictures (and subtitles) by the
 * audio output's position, so reporting that position [AudioDelay.offsetMs] ahead shows the
 * picture that much ahead of the sound, which is the sound heard later; behind, sooner. A
 * change takes effect at once: the picture skips ahead, or holds until the sound catches up.
 */
@UnstableApi
class AudioDelaySink(sink: AudioSink, private val delay: AudioDelay) : ForwardingAudioSink(sink) {
    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val at = super.getCurrentPositionUs(sourceEnded)
        if (at == AudioSink.CURRENT_POSITION_NOT_SET) return at
        return at + delay.offsetMs * 1_000
    }
}

/** The default renderers with the sound moved by [delay]. */
@UnstableApi
class AudioDelayRenderersFactory(context: Context, private val delay: AudioDelay) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        AudioDelaySink(checkNotNull(super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)), delay)
}
