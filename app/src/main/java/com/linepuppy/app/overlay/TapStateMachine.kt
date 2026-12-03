package com.linepuppy.app.overlay

/**
 * Pure-Kotlin tap state machine for the desktop pet.
 *
 * Three gestures share a single tap stream:
 *  - single tap -> play the character's reaction
 *  - double tap -> open the floating chat input
 *  - N-tap burst -> the "dizzy" reaction
 *
 * ## Why the double tap has to wait
 *
 * A double tap and the first two taps of a burst are *indistinguishable* at
 * the moment the second tap arrives: both are "two taps in quick succession".
 * The only way to tell them apart is to wait until the tap stream goes quiet.
 *
 * That is why the burst check runs on every tap (it can fire immediately once
 * the Nth tap lands) while the double tap is only confirmed when the stream
 * settles. The previous implementation reset the burst counter inside the
 * single-tap settle callback, which made the two windows overlap:
 * `DOUBLE_TAP_GAP_MS` (420ms) was larger than the settle delay (330ms), so
 * every tap that could have extended a burst had already been discarded.
 * The dizzy state was therefore unreachable on a real device.
 *
 * This class has no Android dependencies and is unit tested directly, so the
 * behaviour under test is the behaviour that ships.
 */
class TapStateMachine(
    private val doubleTapGapMs: Long = DEFAULT_DOUBLE_TAP_GAP_MS,
    private val rapidWindowMs: Long = DEFAULT_RAPID_TAP_WINDOW_MS,
    private val rapidCount: Int = DEFAULT_RAPID_TAP_COUNT,
) {

    sealed interface Event {
        /** More taps may still arrive; wait for the settle deadline. */
        data object Pending : Event

        /** Nothing to report. */
        data object None : Event

        /** A single tap settled; play the character's reaction. */
        data object SingleTap : Event

        /** A double tap settled; open the chat input. */
        data object DoubleTap : Event

        /** The burst threshold was reached; play the dizzy reaction. */
        data object Dizzy : Event
    }

    /**
     * Timestamps of the recent taps, oldest first. Only taps inside
     * [rapidWindowMs] are kept, so this stays short in practice.
     */
    private val taps = ArrayList<Long>(rapidCount + 1)

    /**
     * Timestamp of the newest tap that has not produced its single-tap
     * reaction yet. Kept separate from [taps] because the tap list survives a
     * settle (so a late second tap can still complete a double tap) while the
     * reaction itself must fire only once per tap.
     */
    private var unacknowledgedTapMs = -1L

    /** Record a tap and report whether the burst threshold was reached. */
    fun onTap(nowMs: Long): Event {
        prune(nowMs)
        taps += nowMs
        unacknowledgedTapMs = nowMs

        if (taps.size >= rapidCount) {
            reset()
            return Event.Dizzy
        }
        return Event.Pending
    }

    /**
     * Called when the tap stream has been quiet for one settle window.
     * Reports the double tap if exactly two taps landed inside the double-tap
     * window, otherwise delivers the pending single-tap reaction.
     */
    fun onSettle(nowMs: Long): Event {
        prune(nowMs)

        // Exactly two taps: a candidate double tap. Three or more taps mean
        // the user is machine-gunning towards the burst reaction, so the chat
        // input must not open.
        if (taps.size == 2) {
            val last = taps[1]
            val secondLast = taps[0]
            if (last - secondLast <= doubleTapGapMs) {
                reset()
                return Event.DoubleTap
            }
        }

        if (unacknowledgedTapMs >= 0L) {
            unacknowledgedTapMs = -1L
            return Event.SingleTap
        }
        return Event.None
    }

    /** Drop every recorded tap; used when the overlay is dismissed. */
    fun reset() {
        taps.clear()
        unacknowledgedTapMs = -1L
    }

    /** Number of taps currently inside the burst window. */
    fun burstSize(): Int = taps.size

    private fun prune(nowMs: Long) {
        while (taps.isNotEmpty() && nowMs - taps[0] > rapidWindowMs) {
            taps.removeAt(0)
        }
    }

    companion object {
        const val DEFAULT_DOUBLE_TAP_GAP_MS = 600L
        const val DEFAULT_RAPID_TAP_WINDOW_MS = 2000L
        const val DEFAULT_RAPID_TAP_COUNT = 5
    }
}
