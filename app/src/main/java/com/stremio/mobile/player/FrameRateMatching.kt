package com.stremio.mobile.player

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Display-mode selection for "Frame Rate Matching".
 *
 * A mode is only acceptable when its refresh rate is a (near-)integer multiple of the video frame
 * rate, so playback is judder-free: 23.976 fps -> 23.976/47.952 Hz, 25 -> 25/50, 29.97 -> 59.94...
 * A mode that is merely "closest" (e.g. 23.976 fps -> 50 Hz) is never picked.
 */
object FrameRateMatching {
    /** Max distance (Hz) between the refresh rate and the nearest multiple of the frame rate. */
    const val TOLERANCE_HZ = 0.05f

    data class Mode(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

    /** Distance from [refreshRate] to the nearest integer multiple (>= 1) of [fps]. */
    fun multipleError(refreshRate: Float, fps: Float): Float {
        if (fps <= 0f || refreshRate <= 0f) return Float.MAX_VALUE
        val k = (refreshRate / fps).roundToInt()
        if (k < 1) return Float.MAX_VALUE
        return abs(refreshRate - k * fps)
    }

    fun isMatch(refreshRate: Float, fps: Float): Boolean = multipleError(refreshRate, fps) < TOLERANCE_HZ

    /**
     * Returns the mode to request, [active] when the current mode already fits (no switch), or
     * null when no supported mode fits (the caller should restore the system default).
     *
     * Only modes with the active resolution are considered unless [matchResolution] is true, in
     * which case a mode with exactly the video resolution is preferred; a lower resolution than
     * the active one is never chosen otherwise.
     */
    fun pickMode(
        modes: List<Mode>,
        active: Mode,
        videoWidth: Int,
        videoHeight: Int,
        fps: Float,
        matchResolution: Boolean,
    ): Mode? {
        if (fps <= 0f) return null
        fun best(candidates: List<Mode>): Mode? = candidates
            .filter { isMatch(it.refreshRate, fps) }
            .sortedWith(
                compareBy<Mode> { multipleError(it.refreshRate, fps) }
                    .thenByDescending { it.refreshRate }
            )
            .firstOrNull()

        if (matchResolution) {
            if (active.width == videoWidth && active.height == videoHeight && isMatch(active.refreshRate, fps)) {
                return active
            }
            best(modes.filter { it.width == videoWidth && it.height == videoHeight })?.let { return it }
        }
        if (isMatch(active.refreshRate, fps)) return active
        return best(modes.filter { it.width == active.width && it.height == active.height })
    }
}
