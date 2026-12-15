package com.yeshandev.kinematv.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * How much later (positive) or earlier (negative) subtitles show than the file says, in
 * steps of 0.25 s up to 10 s either way. Kept in milliseconds so steps add up exactly.
 */
object SubtitleOffset {
    const val STEP_MS = 250L
    const val MAX_MS = 10_000L

    /** [offsetMs] moved by [steps] of 0.25 s, kept in range and on the 0.25 s grid. */
    fun step(offsetMs: Long, steps: Int): Long {
        val at = (offsetMs.toDouble() / STEP_MS).roundToInt() + steps
        return (at * STEP_MS).coerceIn(-MAX_MS, MAX_MS)
    }

    /** "+0.50 s", "−1.25 s" (a real minus sign), or "0.00 s". */
    fun label(offsetMs: Long): String {
        val hundredths = (abs(offsetMs) / 10.0).roundToInt()
        val sign = when {
            hundredths == 0 -> ""
            offsetMs > 0 -> "+"
            else -> "−"
        }
        return "$sign${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')} s"
    }

    /** What the offset does, in words: "As in the file", "0.50 s later", "1.25 s earlier". */
    fun describe(offsetMs: Long): String = when {
        label(offsetMs) == "0.00 s" -> "As in the file"
        offsetMs > 0 -> label(offsetMs).removePrefix("+") + " later"
        else -> label(offsetMs).removePrefix("−") + " earlier"
    }
}

/** How the picture meets the screen. */
enum class PictureFit(val label: String, val detail: String) {
    /** The whole picture, with bars where its shape differs from the screen's. */
    Fit("Fit", "The whole picture"),
    /** Covers the screen, cropping the picture's edges. */
    Fill("Fill", "Fills the screen, crops the edges"),
    /** Fill and then closer, for black bars that are part of the video itself. */
    Zoom("Zoom", "Also crops black bars inside the video");

    /**
     * The picture's size on a [screenW] × [screenH] screen for a picture [aspect] wide
     * (width / height), centred; larger than the screen when cropped.
     */
    fun size(aspect: Float, screenW: Float, screenH: Float): Pair<Float, Float> {
        val wider = aspect > screenW / screenH
        val fit = if (wider) screenW to screenW / aspect else screenH * aspect to screenH
        if (this == Fit) return fit
        val cover = if (wider) screenH * aspect to screenH else screenW to screenW / aspect
        val zoom = if (this == Zoom) ZOOM else 1f
        return cover.first * zoom to cover.second * zoom
    }

    companion object {
        /** A 2.39:1 film inside a 16:9 frame, enlarged until its own bars leave a 16:9 screen. */
        const val ZOOM = 1.345f
    }
}
