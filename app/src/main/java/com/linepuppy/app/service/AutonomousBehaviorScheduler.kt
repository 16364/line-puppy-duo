package com.linepuppy.app.service

import com.linepuppy.app.model.PuppyState
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Coroutine-based idle behavior scheduler.
 *
 * It never owns the view: the service passes predicates and a state consumer,
 * so the scheduler is easy to test and its lifetime is tied to the service
 * scope. The optional bubble callback is the hand-off point for Phase 3.
 */
class AutonomousBehaviorScheduler(
    private val scope: CoroutineScope,
    private val isUserIdle: () -> Boolean,
    private val canAutoChange: () -> Boolean,
    private val onStateSelected: (PuppyState) -> Unit,
    private val batteryLevelProvider: () -> Int,
) {
    var onAutonomousBubbleEvent: ((eventType: String) -> Unit)? = null

    private val random = Random.Default
    private var job: Job? = null
    private var lowBatteryNotified = false

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                delay(random.nextInt(MIN_INTERVAL_MS, MAX_INTERVAL_MS + 1).toLong())
                if (!isUserIdle() || !canAutoChange()) continue

                onStateSelected(chooseState(LocalTime.now().hour, random.nextInt(100)))

                val battery = batteryLevelProvider()
                if (battery in 0 until LOW_BATTERY_THRESHOLD && !lowBatteryNotified) {
                    lowBatteryNotified = true
                    onAutonomousBubbleEvent?.invoke(EVENT_LOW_BATTERY)
                } else if (battery > LOW_BATTERY_THRESHOLD) {
                    lowBatteryNotified = false
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /**
     * Pure decision function: 70% sleep at night, otherwise a gentle mix.
     * [roll] is 0..99, making the weights testable without waiting.
     */
    fun chooseState(hour: Int, roll: Int): PuppyState {
        val night = hour >= NIGHT_START_HOUR || hour < NIGHT_END_HOUR
        return if (night) {
            when {
                roll < 70 -> PuppyState.SLEEP
                roll < 90 -> PuppyState.IDLE
                else -> PuppyState.WALK
            }
        } else {
            when {
                roll < 40 -> PuppyState.IDLE
                roll < 80 -> PuppyState.WALK
                else -> PuppyState.SLEEP
            }
        }
    }

    companion object {
        const val EVENT_LOW_BATTERY = "LOW_BATTERY"
        const val LOW_BATTERY_THRESHOLD = 20
        private const val NIGHT_START_HOUR = 23
        private const val NIGHT_END_HOUR = 6
        private const val MIN_INTERVAL_MS = 8_000
        private const val MAX_INTERVAL_MS = 15_000
    }
}
