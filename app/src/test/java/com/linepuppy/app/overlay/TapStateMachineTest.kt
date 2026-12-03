package com.linepuppy.app.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regression tests for the real tap state machine.
 *
 * These used to live in `service/TapDetectorTest.kt` against a hand-written
 * "pure port" of the service logic. The port did not model the single-tap
 * settle callback that clears the burst counter, so the test suite stayed
 * green while the dizzy reaction was unreachable on a real device.
 *
 * These tests now drive `TapStateMachine` -- the class the service actually
 * uses -- so the behaviour under test is the behaviour that ships.
 */
class TapStateMachineTest {

    private val settleMs = 260L

    /** Drive a tap and let the settle window elapse. */
    private fun TapStateMachine.tapAt(nowMs: Long): TapStateMachine.Event {
        val tapEvent = onTap(nowMs)
        if (tapEvent != TapStateMachine.Event.Pending) return tapEvent
        return onSettle(nowMs + settleMs)
    }

    @Test
    fun `single tap settles as a single tap`() {
        val machine = TapStateMachine()
        assertEquals(TapStateMachine.Event.SingleTap, machine.tapAt(0L))
    }

    @Test
    fun `two quick taps settle as a double tap`() {
        val machine = TapStateMachine()
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(0L))
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(200L))
        assertEquals(TapStateMachine.Event.DoubleTap, machine.onSettle(200L + settleMs))
    }

    @Test
    fun `a slow second tap stays two single taps`() {
        val machine = TapStateMachine()
        assertEquals(TapStateMachine.Event.SingleTap, machine.tapAt(0L))
        // Well outside the double-tap window.
        assertEquals(TapStateMachine.Event.SingleTap, machine.tapAt(5_000L))
    }

    @Test
    fun `five rapid taps trigger the dizzy reaction`() {
        val machine = TapStateMachine()
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(0L))
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(120L))
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(240L))
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(360L))
        // The fifth tap fires immediately, no settle needed.
        assertEquals(TapStateMachine.Event.Dizzy, machine.onTap(480L))
    }

    @Test
    fun `the dizzy reaction needs five taps inside the burst window`() {
        val machine = TapStateMachine()
        machine.onTap(0L)
        machine.onTap(120L)
        machine.onTap(240L)
        machine.onTap(360L)
        // The fifth tap lands outside the two second window, so the oldest tap
        // is pruned and the burst never completes.
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(2_500L))
        assertEquals(TapStateMachine.Event.SingleTap, machine.onSettle(2_500L + settleMs))
    }

    @Test
    fun `a double tap that arrives after the settle still opens the chat`() {
        val machine = TapStateMachine()
        // First tap settles on its own (slow double tap).
        assertEquals(TapStateMachine.Event.SingleTap, machine.tapAt(0L))
        // Second tap lands inside the double-tap window but after the first
        // settle callback already fired.
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(300L))
        assertEquals(TapStateMachine.Event.DoubleTap, machine.onSettle(300L + settleMs))
    }

    @Test
    fun `three quick taps are a burst rather than a double tap`() {
        val machine = TapStateMachine()
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(0L))
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(150L))
        assertEquals(TapStateMachine.Event.Pending, machine.onTap(300L))
        // Three taps never open the chat input; the pet just reacts.
        assertEquals(TapStateMachine.Event.SingleTap, machine.onSettle(300L + settleMs))
    }

    @Test
    fun `reset clears the burst`() {
        val machine = TapStateMachine()
        machine.onTap(0L)
        machine.onTap(120L)
        machine.onTap(240L)
        machine.onTap(360L)
        machine.reset()
        // The counter started over, so the next tap is only the first one.
        assertEquals(TapStateMachine.Event.SingleTap, machine.tapAt(500L))
    }
}
