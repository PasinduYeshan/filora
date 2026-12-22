package com.yeshandev.kinematv.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerOptionsTest {
    private val subs = SyncKind.Subtitles
    private val audio = SyncKind.Audio

    @Test fun subtitlesStepByQuarterSeconds() {
        assertEquals(250L, SyncOffset.step(subs, 0, 1))
        assertEquals(-250L, SyncOffset.step(subs, 0, -1))
        assertEquals(1_000L, SyncOffset.step(subs, 750, 1))
        // Off the grid (never set by the app, but kept safe): back onto it.
        assertEquals(500L, SyncOffset.step(subs, 260, 1))
    }

    @Test fun audioStepsByTwentiethsOfASecond() {
        assertEquals(50L, SyncOffset.step(audio, 0, 1))
        assertEquals(-150L, SyncOffset.step(audio, -100, -1))
        assertEquals(200L, SyncOffset.step(audio, 0, SyncOffset.FAST_STEPS))
    }

    @Test fun eachStaysInItsRange() {
        assertEquals(subs.maxMs, SyncOffset.step(subs, subs.maxMs, 1))
        assertEquals(-subs.maxMs, SyncOffset.step(subs, -subs.maxMs, -1))
        var o = 0L
        repeat(100) { o = SyncOffset.step(subs, o, 1) }
        assertEquals(10_000L, o)
        assertEquals(2_000L, SyncOffset.step(audio, 1_990, 4))
        assertEquals(-2_000L, SyncOffset.step(audio, -2_000, -1))
    }

    @Test fun holdingMovesFaster() {
        assertEquals(1, SyncOffset.stepsFor(0))
        assertEquals(1, SyncOffset.stepsFor(SyncOffset.FAST_AFTER - 1))
        assertEquals(SyncOffset.FAST_STEPS, SyncOffset.stepsFor(SyncOffset.FAST_AFTER))
    }

    @Test fun offsetLabels() {
        assertEquals("0.00 s", SyncOffset.label(0))
        assertEquals("+0.50 s", SyncOffset.label(500))
        assertEquals("−1.25 s", SyncOffset.label(-1_250))
        assertEquals("+10.00 s", SyncOffset.label(10_000))
        assertEquals("+0.05 s", SyncOffset.label(50))
    }

    @Test fun offsetInWords() {
        assertEquals("As in the file", SyncOffset.describe(subs, 0))
        assertEquals("Shown 0.50 s later", SyncOffset.describe(subs, 500))
        assertEquals("Shown 1.25 s earlier", SyncOffset.describe(subs, -1_250))
        assertEquals("As in the file", SyncOffset.describe(audio, 0))
        assertEquals("Heard 0.15 s sooner", SyncOffset.describe(audio, -150))
        assertEquals("Heard 0.20 s later", SyncOffset.describe(audio, 200))
    }

    @Test fun badgeShowsOnlyWhenMoved() {
        assertEquals(null, SyncOffset.badge(0, 0))
        assertEquals("Sync +0.50 s", SyncOffset.badge(500, -150))
        assertEquals("Sync −0.15 s", SyncOffset.badge(0, -150))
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
