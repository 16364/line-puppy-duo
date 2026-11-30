package com.linepuppy.app.overlay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-local state for the control panel. The service is the source of truth. */
object PetOverlayRuntime {
    private val _isRunning = MutableStateFlow(false)
    val isRunning = _isRunning.asStateFlow()

    internal fun markRunning(running: Boolean) {
        _isRunning.value = running
    }
}
