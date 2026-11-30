package com.linepuppy.app.service

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pure port of the service tap state machine, so double-tap regressions are
 * caught without an instrumented device.
 */
class TapDetectorTest {

    sealed interface Result {
        data object SinglePending : Result
        data object DoubleTap : Result
        data object FiveTaps : Result
    }

    private class TapDetector(
        private val doubleTapGapMs: Long = 420L,
        private val rapidWindowMs: Long = 2000L,
        private val rapidCount: Int = 5,
    ) {
        private val taps = ArrayList<Long>()
        private var lastTapUp = -1L

        fun onTap(now: Long): Result {
            val gap = if (lastTapUp < 0) Long.MAX_VALUE else now - lastTapUp
            if (gap <= doubleTapGapMs) {
                lastTapUp = -1L
                taps.clear()
                return Result.DoubleTap
            }
            lastTapUp = now
            taps.add(now)
            taps.removeAll { now - it > rapidWindowMs }
            if (taps.size >= rapidCount) {
                taps.clear()
                lastTapUp = -1L
                return Result.FiveTaps
            }
            return Result.SinglePending
        }
    }

    @Test
    fun `two quick taps open chat`() {
        val detector = TapDetector()
        assertEquals(Result.SinglePending, detector.onTap(0))
        assertEquals(Result.DoubleTap, detector.onTap(200))
    }

    @Test
    fun `slow second tap stays a single`() {
        val detector = TapDetector()
        assertEquals(Result.SinglePending, detector.onTap(0))
        assertEquals(Result.SinglePending, detector.onTap(600))
    }

    @Test
    fun `three rapid taps still reach double first`() {
        val detector = TapDetector()
        assertEquals(Result.SinglePending, detector.onTap(0))
        assertEquals(Result.DoubleTap, detector.onTap(150))
        assertEquals(Result.SinglePending, detector.onTap(300))
    }

    @Test
    fun `five well-spaced taps within two seconds trigger dizzy`() {
        val detector = TapDetector()
        // Each gap is 500ms: above the double-tap threshold, inside 2 seconds.
        val results = (0 until 5).map { index -> detector.onTap(index * 500L) }
        assertEquals(Result.FiveTaps, results.last())
    }
}
