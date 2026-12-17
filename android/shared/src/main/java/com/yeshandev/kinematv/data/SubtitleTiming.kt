package com.yeshandev.kinematv.data

import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.BaseRenderer
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.extractor.text.CueDecoder
import androidx.media3.extractor.text.CuesWithTiming
import com.yeshandev.kinematv.core.SubtitleOffset

/**
 * Subtitle timing for one player: how much later (positive) or earlier (negative) its
 * subtitles show, in milliseconds. Set from the UI; the player's text renderer picks it up
 * at once, paused or playing.
 */
class SubtitleTiming {
    @Volatile var offsetMs: Long = 0
        set(value) {
            field = value
            listener?.let { (handler, refresh) -> handler.post(refresh) }
        }

    /** The renderer's thread and what it runs there when the offset changes. */
    @Volatile internal var listener: Pair<Handler, Runnable>? = null
}

/**
 * Builds the player's renderers with [inner], and puts [TimedTextRenderer] first for text, so
 * every subtitle track (in the file, or a file added later) follows [timing]. Media3 turns
 * subtitles into timed cues while it loads them; the few formats it still decodes while
 * playing (captions inside the video) stay with its own renderer, whose clock is moved instead.
 */
@UnstableApi
class SubtitleTimingRenderers(private val inner: RenderersFactory, private val timing: SubtitleTiming) : RenderersFactory {
    override fun createRenderers(
        eventHandler: Handler,
        videoRendererEventListener: VideoRendererEventListener,
        audioRendererEventListener: AudioRendererEventListener,
        textRendererOutput: TextOutput,
        metadataRendererOutput: MetadataOutput,
    ): Array<Renderer> {
        val built = inner.createRenderers(eventHandler, videoRendererEventListener, audioRendererEventListener, textRendererOutput, metadataRendererOutput)
        val out = ArrayList<Renderer>(built.size + 1)
        var added = false
        for (r in built) {
            if (r.trackType == C.TRACK_TYPE_TEXT) {
                if (!added) {
                    out += TimedTextRenderer(textRendererOutput, eventHandler.looper, timing)
                    added = true
                }
                out += ShiftedTextRenderer(r, timing)
            } else {
                out += r
            }
        }
        if (!added) out += TimedTextRenderer(textRendererOutput, eventHandler.looper, timing)
        return out.toTypedArray()
    }

    override fun createSecondaryRenderer(
        renderer: Renderer,
        eventHandler: Handler,
        videoRendererEventListener: VideoRendererEventListener,
        audioRendererEventListener: AudioRendererEventListener,
        textRendererOutput: TextOutput,
        metadataRendererOutput: MetadataOutput,
    ): Renderer? = inner.createSecondaryRenderer(
        renderer, eventHandler, videoRendererEventListener, audioRendererEventListener, textRendererOutput, metadataRendererOutput,
    )
}

@UnstableApi
private fun isTimedCues(format: Format) = format.sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES

/**
 * Shows timed cues (what Media3 makes of SRT, SSA, VTT, PGS and the rest) at their time plus
 * the offset. Every cue read stays until it is more than the largest offset behind, so a new
 * offset either way is shown from the cues already here, without waiting for the next line.
 */
@UnstableApi
private class TimedTextRenderer(private val output: TextOutput, outputLooper: Looper, private val timing: SubtitleTiming) :
    BaseRenderer(C.TRACK_TYPE_TEXT) {
    private val outputHandler = Handler(outputLooper)
    private val decoder = CueDecoder()
    private val buffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)
    private val holder = FormatHolder()
    /** Cues read so far, by start time. */
    private val cues = ArrayList<CuesWithTiming>()
    /** A new cue replaces the one before (bitmap formats), rather than showing beside it. */
    private var replacing = false
    private var inputEnded = false
    private var positionUs = C.TIME_UNSET
    /** What is on screen, and when that next changes, both for the clock moved by the offset. */
    private var shown: List<CuesWithTiming> = emptyList()
    private var nextChangeUs = C.TIME_END_OF_SOURCE
    private var shownForUs = C.TIME_UNSET
    private var dirty = true
    private val refresh = Runnable { if (state != Renderer.STATE_DISABLED && positionUs != C.TIME_UNSET) update(force = true) }

    override fun getName() = "TimedTextRenderer"

    override fun supportsFormat(format: Format): Int = RendererCapabilities.create(
        when {
            !isTimedCues(format) -> if (MimeTypes.isText(format.sampleMimeType)) C.FORMAT_UNSUPPORTED_SUBTYPE else C.FORMAT_UNSUPPORTED_TYPE
            format.cryptoType != C.CRYPTO_TYPE_NONE -> C.FORMAT_UNSUPPORTED_DRM
            else -> C.FORMAT_HANDLED
        },
    )

    override fun onEnabled(joining: Boolean, mayRenderStartOfStream: Boolean) {
        timing.listener = Handler(Looper.myLooper()!!) to refresh
    }

    override fun onStreamChanged(formats: Array<out Format>, startPositionUs: Long, offsetUs: Long, mediaPeriodId: MediaSource.MediaPeriodId) {
        replacing = formats.firstOrNull()?.cueReplacementBehavior == Format.CUE_REPLACEMENT_BEHAVIOR_REPLACE
    }

    override fun onPositionReset(positionUs: Long, joining: Boolean, sampleStreamIsResetToKeyFrame: Boolean) {
        cues.clear()
        inputEnded = false
        this.positionUs = positionUs
        show(emptyList())
        dirty = true
    }

    override fun onDisabled() {
        timing.listener = null
        cues.clear()
        positionUs = C.TIME_UNSET
        show(emptyList())
    }

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        this.positionUs = positionUs
        readAll()
        update(force = false)
    }

    override fun isReady() = true

    override fun isEnded() = inputEnded && nextChangeUs == C.TIME_END_OF_SOURCE

    /** Reads every sample loaded so far: a subtitle track is small, and reading ahead lets an earlier offset find its cue. */
    private fun readAll() {
        var read = 0
        while (!inputEnded && read < MAX_READS_PER_RENDER) {
            when (readSource(holder, buffer, 0)) {
                C.RESULT_BUFFER_READ -> {
                    read++
                    if (buffer.isEndOfStream) {
                        inputEnded = true
                    } else {
                        buffer.flip()
                        val data = checkNotNull(buffer.data)
                        add(decoder.decode(buffer.timeUs, data.array(), data.arrayOffset(), data.limit()))
                    }
                    buffer.clear()
                }
                C.RESULT_FORMAT_READ -> holder.format?.let { replacing = it.cueReplacementBehavior == Format.CUE_REPLACEMENT_BEHAVIOR_REPLACE }
                else -> return
            }
        }
    }

    private fun add(c: CuesWithTiming) {
        var i = cues.size
        while (i > 0 && cues[i - 1].startTimeUs > c.startTimeUs) i--
        cues.add(i, c)
        dirty = true
    }

    private fun CuesWithTiming.endsUs(): Long = if (durationUs == C.TIME_UNSET) Long.MAX_VALUE else endTimeUs

    /** Shows what is due at the clock moved by the offset, when that changed. */
    private fun update(force: Boolean) {
        val at = positionUs - timing.offsetMs * 1_000
        if (!force && !dirty && at == shownForUs) return
        if (!force && !dirty && at > shownForUs && at < nextChangeUs) {
            shownForUs = at
            return
        }
        dirty = false
        shownForUs = at
        prune(positionUs - (SubtitleOffset.MAX_MS + KEEP_EXTRA_MS) * 1_000)
        var next = C.TIME_END_OF_SOURCE
        val now = ArrayList<CuesWithTiming>()
        if (replacing) {
            // The latest cue that has started, until the next one starts or it ends.
            val last = cues.indexOfLast { it.startTimeUs <= at }
            if (last >= 0 && at < cues[last].endsUs()) now += cues[last]
            if (last >= 0 && cues[last].endsUs() != Long.MAX_VALUE && cues[last].endsUs() > at) next = cues[last].endsUs()
            cues.getOrNull(last + 1)?.let { next = minOf(next, it.startTimeUs) }
        } else {
            for (c in cues) {
                if (c.startTimeUs > at) {
                    next = minOf(next, c.startTimeUs)
                    break
                }
                val end = c.endsUs()
                if (at < end) {
                    now += c
                    if (end != Long.MAX_VALUE) next = minOf(next, end)
                }
            }
        }
        nextChangeUs = next
        if (now != shown) show(now)
    }

    /** Drops cues no offset can reach any more; with replacing cues, keeps the one still showing. */
    private fun prune(beforeUs: Long) {
        if (replacing) {
            val keepFrom = cues.indexOfLast { it.startTimeUs <= beforeUs }
            if (keepFrom > 0) cues.subList(0, keepFrom).clear()
        } else {
            cues.removeAll { it.endsUs() < beforeUs }
        }
    }

    private fun show(now: List<CuesWithTiming>) {
        shown = now
        val group = CueGroup(now.flatMap { it.cues }, (if (positionUs == C.TIME_UNSET) 0 else positionUs) - streamOffsetUs)
        outputHandler.post { output.onCues(group) }
    }

    companion object {
        private const val MAX_READS_PER_RENDER = 64
        /** Cues are kept a little longer than the largest offset reaches back. */
        private const val KEEP_EXTRA_MS = 2_000L
    }
}

/**
 * Media3's own text renderer, for captions it decodes while playing (inside the video). Told
 * a position [SubtitleTiming.offsetMs] behind the real one, so a caption due at t shows at
 * t + offset. Timed cues go to [TimedTextRenderer].
 */
@UnstableApi
private class ShiftedTextRenderer(private val renderer: Renderer, private val timing: SubtitleTiming) : ForwardingRenderer(renderer) {
    private fun shift(positionUs: Long): Long = (positionUs - timing.offsetMs * 1_000).coerceAtLeast(0)

    override fun getCapabilities(): RendererCapabilities = object : RendererCapabilities by renderer.capabilities {
        override fun supportsFormat(format: Format): Int =
            if (isTimedCues(format)) RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE) else renderer.capabilities.supportsFormat(format)
    }

    override fun enable(
        configuration: androidx.media3.exoplayer.RendererConfiguration,
        formats: Array<out Format>,
        stream: androidx.media3.exoplayer.source.SampleStream,
        positionUs: Long,
        joining: Boolean,
        mayRenderStartOfStream: Boolean,
        startPositionUs: Long,
        offsetUs: Long,
        mediaPeriodId: MediaSource.MediaPeriodId,
    ) = super.enable(configuration, formats, stream, shift(positionUs), joining, mayRenderStartOfStream, startPositionUs, offsetUs, mediaPeriodId)

    override fun resetPosition(positionUs: Long, sampleStreamIsResetToKeyFrame: Boolean) =
        super.resetPosition(shift(positionUs), sampleStreamIsResetToKeyFrame)

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) = super.render(shift(positionUs), elapsedRealtimeUs)

    override fun getDurationToProgressUs(positionUs: Long, elapsedRealtimeUs: Long): Long =
        super.getDurationToProgressUs(shift(positionUs), elapsedRealtimeUs)
}
