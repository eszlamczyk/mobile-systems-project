package pl.edu.agh.student.mobiletuner.audio

import kotlin.math.abs

/**
 * Decides that a string is tuned: the stabilized reading stays live and within
 * [IN_TUNE_CENTS] of the target for [holdSeconds] in a row.
 *
 * DSP thread only.
 */
class InTuneDetector(hopsPerSecond: Double, holdSeconds: Double = HOLD_SECONDS) {
    private val holdHops = maxOf(1, (hopsPerSecond * holdSeconds).toInt())
    private var hops = 0

    /** Starts a new streak, for example when the target note changes. */
    fun reset() {
        hops = 0
    }

    /** True exactly once per streak, on the hop it reaches the hold time. */
    fun update(reading: PitchStabilizer.Reading?): Boolean {
        if (reading == null || !reading.isLive || abs(reading.cents) > IN_TUNE_CENTS) {
            hops = 0
            return false
        }
        hops++
        return hops == holdHops
    }

    companion object {
        const val IN_TUNE_CENTS = 5f
        const val HOLD_SECONDS = 1.5
    }
}
