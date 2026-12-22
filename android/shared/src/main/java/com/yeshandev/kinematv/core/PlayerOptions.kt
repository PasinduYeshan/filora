package com.yeshandev.kinematv.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The two values the player's Sync panel moves, each later (positive) or earlier (negative)
 * than the file says, in its own steps: subtitles by 0.25 s up to 10 s, and audio by 0.05 s up
 * to 2 s, since lip sync needs finer steps and a file is rarely off by more.
 */
enum class SyncKind(val stepMs: Long, val maxMs: Long) {
    Subtitles(250, 10_000),
    Audio(50, 2_000),
}

object SyncOffset {
    /** Held this many repeats, a remote's arrow (or a held button) moves [FAST_STEPS] steps at a time. */
    const val FAST_AFTER = 5
    const val FAST_STEPS = 4

    /** Steps for one press, or one repeat of a held one ([repeat] counts from 0). */
    fun stepsFor(repeat: Int): Int = if (repeat >= FAST_AFTER) FAST_STEPS else 1

    /** [offsetMs] moved by [steps] of [kind]'s step, kept in range and on its grid. */
    fun step(kind: SyncKind, offsetMs: Long, steps: Int): Long {
        val at = (offsetMs.toDouble() / kind.stepMs).roundToInt() + steps
        return (at * kind.stepMs).coerceIn(-kind.maxMs, kind.maxMs)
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

    /** What the offset does, in words: "As in the file", "Shown 0.50 s later", "Heard 0.15 s sooner". */
    fun describe(kind: SyncKind, offsetMs: Long): String {
        val amount = label(offsetMs).removePrefix("+").removePrefix("−")
        return when {
            amount == "0.00 s" -> "As in the file"
            kind == SyncKind.Subtitles -> if (offsetMs > 0) "Shown $amount later" else "Shown $amount earlier"
            else -> if (offsetMs > 0) "Heard $amount later" else "Heard $amount sooner"
        }
    }

    /** "Sync +0.50 s" for the player bar while anything is moved, the subtitles' value first; null when nothing is. */
    fun badge(subtitleMs: Long, audioMs: Long): String? = when {
        subtitleMs != 0L -> "Sync ${label(subtitleMs)}"
        audioMs != 0L -> "Sync ${label(audioMs)}"
        else -> null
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
