package com.stremio.mobile.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameRateMatchingTest {
    private val m1080p60 = FrameRateMatching.Mode(1, 1920, 1080, 60f)
    private val m1080p50 = FrameRateMatching.Mode(2, 1920, 1080, 50f)
    private val m1080p24 = FrameRateMatching.Mode(3, 1920, 1080, 24f)
    private val m1080p23 = FrameRateMatching.Mode(4, 1920, 1080, 23.976f)
    private val m1080p5994 = FrameRateMatching.Mode(5, 1920, 1080, 59.94f)
    private val m720p50 = FrameRateMatching.Mode(6, 1280, 720, 50f)
    private val m720p60 = FrameRateMatching.Mode(7, 1280, 720, 60f)

    @Test
    fun `only integer multiples match`() {
        assertTrue(FrameRateMatching.isMatch(50f, 25f))
        assertTrue(FrameRateMatching.isMatch(59.94f, 29.97f))
        assertTrue(FrameRateMatching.isMatch(23.976f, 23.976f))
        assertFalse(FrameRateMatching.isMatch(50f, 23.976f))
        assertFalse(FrameRateMatching.isMatch(60f, 23.976f))
        assertFalse(FrameRateMatching.isMatch(60f, 25f))
    }

    @Test
    fun `23_976 fps never switches to 50 Hz`() {
        val picked = FrameRateMatching.pickMode(
            modes = listOf(m1080p50, m1080p60),
            active = m1080p60,
            videoWidth = 1920, videoHeight = 1080, fps = 23.976f,
            matchResolution = false,
        )
        assertNull(picked)
    }

    @Test
    fun `exact rate is preferred over a close one`() {
        val picked = FrameRateMatching.pickMode(
            modes = listOf(m1080p60, m1080p24, m1080p23),
            active = m1080p60,
            videoWidth = 1920, videoHeight = 1080, fps = 23.976f,
            matchResolution = false,
        )
        assertEquals(m1080p23, picked)
    }

    @Test
    fun `active mode is kept when it already fits`() {
        val picked = FrameRateMatching.pickMode(
            modes = listOf(m1080p5994, m1080p60, m1080p50),
            active = m1080p60,
            videoWidth = 1920, videoHeight = 1080, fps = 30f,
            matchResolution = false,
        )
        assertEquals(m1080p60, picked)
    }

    @Test
    fun `frame rate only never changes resolution`() {
        val picked = FrameRateMatching.pickMode(
            modes = listOf(m1080p60, m720p50, m720p60),
            active = m1080p60,
            videoWidth = 1280, videoHeight = 720, fps = 25f,
            matchResolution = false,
        )
        assertNull(picked)
    }

    @Test
    fun `resolution matching prefers the video resolution`() {
        val picked = FrameRateMatching.pickMode(
            modes = listOf(m1080p60, m1080p50, m720p50, m720p60),
            active = m1080p60,
            videoWidth = 1280, videoHeight = 720, fps = 25f,
            matchResolution = true,
        )
        assertEquals(m720p50, picked)
    }
}
