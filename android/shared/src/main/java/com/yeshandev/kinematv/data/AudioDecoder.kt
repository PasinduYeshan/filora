package com.yeshandev.kinematv.data

import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import com.yeshandev.kinematv.model.SourceRules

/**
 * The DTS and TrueHD decoder inside the app (FFmpeg, in android/ffmpeg). The player turns to
 * it for sound the device can neither decode nor pass on to a receiver. It is built for ARM
 * only; on any other processor it isn't there, and the player does without.
 */
@OptIn(UnstableApi::class)
object AudioDecoder {
    fun decodes(mime: String): Boolean = FfmpegLibrary.supportsFormat(mime)

    private val dtsAndTrueHd by lazy { decodes(MimeTypes.AUDIO_DTS) && decodes(MimeTypes.AUDIO_TRUEHD) }

    /** True when the built-in player can play a release's sound; [text] as in [SourceRules.builtInAudio]. */
    fun plays(text: String): Boolean = SourceRules.builtInAudio(text) || dtsAndTrueHd
}
