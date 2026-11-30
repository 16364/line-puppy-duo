package com.linepuppy.app.service

import com.linepuppy.app.model.PuppyState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test

class AutonomousBehaviorSchedulerTest {

    private fun scheduler() = AutonomousBehaviorScheduler(
        scope = CoroutineScope(Dispatchers.Unconfined),
        isUserIdle = { true },
        canAutoChange = { true },
        onStateSelected = {},
        batteryLevelProvider = { 100 },
    )

    @Test
    fun `night weights sleep at 70 percent`() {
        val scheduler = scheduler()
        assertEquals(PuppyState.SLEEP, scheduler.chooseState(23, 0))
        assertEquals(PuppyState.SLEEP, scheduler.chooseState(2, 69))
        assertEquals(PuppyState.IDLE, scheduler.chooseState(3, 70))
        assertEquals(PuppyState.IDLE, scheduler.chooseState(4, 89))
        assertEquals(PuppyState.WALK, scheduler.chooseState(5, 90))
    }

    @Test
    fun `daytime mixes idle walk and sleep`() {
        val scheduler = scheduler()
        assertEquals(PuppyState.IDLE, scheduler.chooseState(12, 0))
        assertEquals(PuppyState.IDLE, scheduler.chooseState(18, 39))
        assertEquals(PuppyState.WALK, scheduler.chooseState(12, 40))
        assertEquals(PuppyState.WALK, scheduler.chooseState(18, 79))
        assertEquals(PuppyState.SLEEP, scheduler.chooseState(12, 80))
    }

    @Test
    fun `six am is already daytime`() {
        val scheduler = scheduler()
        assertEquals(PuppyState.IDLE, scheduler.chooseState(6, 0))
    }
}
