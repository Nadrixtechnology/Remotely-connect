package com.example.service

import com.example.data.BleConnectionState
import com.example.data.RemoteCommandEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class BleTelemetry(
    val state: BleConnectionState = BleConnectionState.DISCONNECTED,
    val deviceName: String = "",
    val macAddress: String = "",
    val rssi: Int = 0,
    val ledSolidOn: Boolean = false,
    val lastPacket: String = "",
    val lastUpdatedMs: Long = 0L,
    val serviceRunning: Boolean = false
)

/**
 * Low-latency in-process event hub connecting BleControlService,
 * RemoteControlAccessibilityService, and AdminDashboard UI.
 */
object CommandBus {
    private val _incomingCommands = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 32)
    val incomingCommands: SharedFlow<Pair<String, String>> = _incomingCommands.asSharedFlow()

    private val _commandEvents = MutableStateFlow<List<RemoteCommandEvent>>(emptyList())
    val commandEvents: StateFlow<List<RemoteCommandEvent>> = _commandEvents.asStateFlow()

    private val _bleTelemetry = MutableStateFlow(BleTelemetry())
    val bleTelemetry: StateFlow<BleTelemetry> = _bleTelemetry.asStateFlow()

    private val _accessibilityActive = MutableStateFlow(false)
    val accessibilityActive: StateFlow<Boolean> = _accessibilityActive.asStateFlow()

    fun emitCommand(command: String, source: String = "BLE") {
        val cleaned = command.trim()
        if (cleaned.isNotEmpty()) {
            _incomingCommands.tryEmit(cleaned to source)
        }
    }

    fun recordEvent(event: RemoteCommandEvent) {
        val updated = (listOf(event) + _commandEvents.value).take(50)
        _commandEvents.value = updated
    }

    fun clearEvents() {
        _commandEvents.value = emptyList()
    }

    fun updateTelemetry(transform: (BleTelemetry) -> BleTelemetry) {
        _bleTelemetry.value = transform(_bleTelemetry.value)
    }

    fun setAccessibilityActive(active: Boolean) {
        _accessibilityActive.value = active
    }
}
