package com.yeshandev.kinematv.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerOptionsTest {
    @Test fun offsetStepsByQuarterSeconds() {
        assertEquals(250L, SubtitleOffset.step(0, 1))
        assertEquals(-250L, SubtitleOffset.step(0, -1))
        assertEquals(1_000L, SubtitleOffset.step(750, 1))
        // Off the grid (never set by the app, but kept safe): back onto it.
        assertEquals(500L, SubtitleOffset.step(260, 1))
    }

    @Test fun offsetStaysInRange() {
        assertEquals(SubtitleOffset.MAX_MS, SubtitleOffset.step(SubtitleOffset.MAX_MS, 1))
        assertEquals(-SubtitleOffset.MAX_MS, SubtitleOffset.step(-SubtitleOffset.MAX_MS, -1))
        var o = 0L
        repeat(100) { o = SubtitleOffset.step(o, 1) }
        assertEquals(10_000L, o)
    }

    @Test fun offsetLabels() {
        assertEquals("0.00 s", SubtitleOffset.label(0))
        assertEquals("+0.50 s", SubtitleOffset.label(500))
        assertEquals("−1.25 s", SubtitleOffset.label(-1_250))
        assertEquals("+10.00 s", SubtitleOffset.label(10_000))
        assertEquals("+0.25 s", SubtitleOffset.label(250))
    }

    @Test fun offsetInWords() {
        assertEquals("As in the file", SubtitleOffset.describe(0))
        assertEquals("0.50 s later", SubtitleOffset.describe(500))
        assertEquals("1.25 s earlier", SubtitleOffset.describe(-1_250))
    }

    @Test fun fitKeepsTheWholePicture() {
        // A 2.39:1 film on a 16:9 screen: full width, bars above and below.
        val (w, h) = PictureFit.Fit.size(2.39f, 1920f, 1080f)
        assertEquals(1920f, w, 0.5f)
        assertEquals(803.3f, h, 0.5f)
        // A 4:3 picture: full height, bars at the sides.
        val (w2, h2) = PictureFit.Fit.size(4f / 3, 1920f, 1080f)
        assertEquals(1440f, w2, 0.5f)
        assertEquals(1080f, h2, 0.5f)
    }

    @Test fun fillCoversTheScreen() {
        val (w, h) = PictureFit.Fill.size(2.39f, 1920f, 1080f)
        assertEquals(2581.2f, w, 0.5f)
        assertEquals(1080f, h, 0.5f)
        val (w2, h2) = PictureFit.Fill.size(4f / 3, 1920f, 1080f)
        assertEquals(1920f, w2, 0.5f)
        assertEquals(1440f, h2, 0.5f)
        // Same shape as the screen: nothing to crop.
        val (w3, h3) = PictureFit.Fill.size(16f / 9, 1920f, 1080f)
        assertEquals(1920f, w3, 0.5f)
        assertEquals(1080f, h3, 0.5f)
    }

    @Test fun zoomRemovesBarsInsideA16By9Frame() {
        // A 2.39:1 film inside a 16:9 file: zoomed, the picture's own height covers the screen.
        val (w, h) = PictureFit.Zoom.size(16f / 9, 1920f, 1080f)
        val pictureHeight = h * (16f / 9) / 2.39f
        assertEquals(1920f * PictureFit.ZOOM, w, 0.5f)
        assert(pictureHeight >= 1080f) { "picture height $pictureHeight" }
    }
}
