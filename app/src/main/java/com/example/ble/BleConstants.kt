package com.example.ble

import java.util.UUID

object BleConstants {
    const val DEFAULT_SERVICE_UUID = "4fafc201-1fb5-459e-8fcc-c5c9c331914b"
    const val DEFAULT_WRITE_CHAR_UUID = "beb5483e-36e1-4688-b7f5-ea07361b26a8"
    const val DEFAULT_NOTIFY_CHAR_UUID = "a8985200-513e-465c-a61e-6c260292f89e"
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // Protocol payloads synchronized with esp32_remote.ino
    const val CMD_ACK_CONNECTED = "ACK_CONNECTED"
    const val CMD_ACK_PING = "ACK_PING"
    const val CMD_LED_TEST = "LED_TEST"
    const val CMD_BTN_HOME = "BTN_HOME"

    const val TARGET_MTU = 247
    const val RECONNECT_MIN_DELAY_MS = 1200L
    const val RECONNECT_MAX_DELAY_MS = 5000L
}
