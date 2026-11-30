package com.linepuppy.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Battery + screen-on monitor for proactive bubbles.
 *
 * Low battery fires once per "below 20% and unplugged" episode.
 * Sedentary fires once per continuous 45-minute screen-on period.
 */
class DeviceStateMonitor(
    context: Context,
    private val scope: CoroutineScope,
    private val onLowBattery: () -> Unit,
    private val onSedentaryReminder: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private var ticker: Job? = null
    private var registered = false

    private var screenOn = false
    private var screenOnStartMs = 0L
    private var lowBatteryNotified = false
    private var started = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> handleBattery(intent)
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    screenOnStartMs = SystemClock.elapsedRealtime()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    screenOnStartMs = 0L
                }
            }
        }
    }

    fun start() {
        if (started) return
        started = true

        runCatching {
            val sticky = appContext.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            )
            if (sticky != null) handleBattery(sticky)
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        // These are protected system broadcasts; EXPORTED is required for
        // system UID delivery on recent Android versions.
        registered = runCatching {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            true
        }.getOrDefault(false)

        screenOn = powerManager?.isInteractive == true
        screenOnStartMs = SystemClock.elapsedRealtime()

        ticker = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                if (!screenOn) continue
                val elapsed = SystemClock.elapsedRealtime() - screenOnStartMs
                if (elapsed >= SEDENTARY_MS) {
                    // Reset the window so the reminder repeats every 45 minutes
                    // while the screen stays continuously on.
                    screenOnStartMs = SystemClock.elapsedRealtime()
                    onSedentaryReminder()
                }
            }
        }
    }

    fun stop() {
        ticker?.cancel()
        ticker = null
        if (registered) {
            runCatching { appContext.unregisterReceiver(receiver) }
            registered = false
        }
        started = false
    }

    private fun handleBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return
        val percent = level * 100 / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        if (percent < LOW_BATTERY_THRESHOLD && !charging) {
            if (!lowBatteryNotified) {
                lowBatteryNotified = true
                onLowBattery()
            }
        } else if (percent >= LOW_BATTERY_THRESHOLD || charging) {
            lowBatteryNotified = false
        }
    }

    private companion object {
        const val LOW_BATTERY_THRESHOLD = 20
        const val SEDENTARY_MS = 45L * 60L * 1000L
        const val TICK_MS = 60L * 1000L
    }
}
