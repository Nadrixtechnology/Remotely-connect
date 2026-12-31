package com.example.usb

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.example.data.FlashStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FlashState(
    val stage: FlashStage = FlashStage.IDLE,
    val progress: Float = 0f,
    val detectedChip: String = "",
    val logs: List<String> = emptyList(),
    val errorMessage: String? = null
)

/**
 * ESP32 ROM Serial Bootloader protocol implementation over SLIP framing.
 * Handles DTR/RTS auto-reset into download mode, SYNC handshake, chip magic ID reading,
 * SPI flash attach, full erase_flash, firmware binary chunk writing, and hard reset.
 */
class Esp32SlipFlasher {

    private val _state = MutableStateFlow(FlashState())
    val state: StateFlow<FlashState> = _state.asStateFlow()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun resetLogs() {
        _state.value = FlashState()
    }

    fun appendLog(message: String) {
        val stamp = timeFormat.format(Date())
        val updated = (_state.value.logs + "[$stamp] $message").takeLast(160)
        _state.value = _state.value.copy(logs = updated)
    }

    suspend fun eraseFlashOnly(
        usbManager: UsbManager,
        device: UsbDevice,
        baudRate: Int
    ): Boolean = withContext(Dispatchers.IO) {
        var serial: UsbSerialConnection? = null
        try {
            _state.value = FlashState(stage = FlashStage.CONNECTING_BOOTLOADER, progress = 0.08f)
            appendLog("Opening USB serial interface (${device.deviceName})...")
            serial = UsbSerialDetector.openDevice(usbManager, device)
                ?: return@withContext fail("Unable to claim USB bulk endpoints.")

            serial.initialize(115200)
            appendLog("Driver active: ${serial.driverType.label} @ 115200 baud")
            enterBootloader(serial)

            _state.value = _state.value.copy(stage = FlashStage.SYNCING, progress = 0.22f)
            if (!syncBootloader(serial)) {
                return@withContext fail("Bootloader SYNC failed. Hold BOOT button and retry.")
            }
            appendLog("SLIP SYNC acknowledged by ESP32 ROM bootloader.")

            _state.value = _state.value.copy(stage = FlashStage.DETECTING_CHIP, progress = 0.35f)
            val chipName = detectChipType(serial)
            _state.value = _state.value.copy(detectedChip = chipName)
            appendLog("Chip detected: $chipName")

            if (baudRate > 115200) {
                if (changeBaudRate(serial, baudRate, 115200)) {
                    appendLog("Switched flash baud rate to $baudRate")
                }
            }

            sendCommand(serial, CMD_SPI_ATTACH, ByteArray(8), timeoutMs = 1500)
            _state.value = _state.value.copy(stage = FlashStage.ERASING, progress = 0.55f)
            appendLog("Executing ERASE_FLASH (full chip erase)...")
            val eraseResp = sendCommand(serial, CMD_ERASE_FLASH, ByteArray(0), timeoutMs = 15000)
            if (eraseResp == null) {
                return@withContext fail("ERASE_FLASH timed out or rejected by ROM bootloader.")
            }
            _state.value = _state.value.copy(stage = FlashStage.DONE, progress = 1f)
            appendLog("Flash memory erased cleanly.")
            true
        } catch (e: Exception) {
            fail(e.message ?: "Unexpected USB erase error")
        } finally {
            serial?.close()
        }
    }

    suspend fun flashFirmware(
        usbManager: UsbManager,
        device: UsbDevice,
        firmwareBytes: ByteArray,
        baudRate: Int,
        flashFreqMhz: Int,
        eraseFirst: Boolean,
        flashOffset: Int = 0x10000
    ): Boolean = withContext(Dispatchers.IO) {
        if (firmwareBytes.isEmpty()) {
            return@withContext fail("No firmware .bin file loaded.")
        }
        var serial: UsbSerialConnection? = null
        try {
            _state.value = FlashState(stage = FlashStage.CONNECTING_BOOTLOADER, progress = 0.05f)
            appendLog("Loaded binary: ${firmwareBytes.size} bytes (offset 0x${flashOffset.toString(16)})")
            appendLog("Target settings: ${baudRate} baud, ${flashFreqMhz}MHz flash")

            serial = UsbSerialDetector.openDevice(usbManager, device)
                ?: return@withContext fail("Unable to open USB OTG serial port.")

            serial.initialize(115200)
            enterBootloader(serial)

            _state.value = _state.value.copy(stage = FlashStage.SYNCING, progress = 0.12f)
            if (!syncBootloader(serial)) {
                return@withContext fail("SYNC timeout. Confirm USB OTG cable & hold BOOT pin.")
            }
            appendLog("ROM bootloader SLIP link established.")

            _state.value = _state.value.copy(stage = FlashStage.DETECTING_CHIP, progress = 0.18f)
            val chipName = detectChipType(serial)
            _state.value = _state.value.copy(detectedChip = chipName)
            appendLog("Verified hardware target: $chipName")

            sendCommand(serial, CMD_SPI_ATTACH, ByteArray(8), timeoutMs = 1500)

            if (baudRate > 115200) {
                if (changeBaudRate(serial, baudRate, 115200)) {
                    appendLog("Negotiated optimal baud rate: $baudRate")
                }
            }

            if (eraseFirst) {
                _state.value = _state.value.copy(stage = FlashStage.ERASING, progress = 0.25f)
                appendLog("Erasing existing flash sectors...")
                val eraseOk = sendCommand(serial, CMD_ERASE_FLASH, ByteArray(0), timeoutMs = 18000) != null
                if (!eraseOk) {
                    appendLog("Warning: ERASE_FLASH returned no ACK, continuing with sector erase on begin.")
                } else {
                    appendLog("Existing flash cleared.")
                }
            }

            val blockSize = 0x400 // 1024 bytes per ESP32 ROM flash packet
            val numBlocks = (firmwareBytes.size + blockSize - 1) / blockSize
            val eraseSize = numBlocks * blockSize

            _state.value = _state.value.copy(stage = FlashStage.FLASHING, progress = 0.30f)
            appendLog("Sending FLASH_BEGIN ($numBlocks blocks, $eraseSize bytes)...")

            val beginPayload = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(eraseSize)
                putInt(numBlocks)
                putInt(blockSize)
                putInt(flashOffset)
            }.array()

            val beginResp = sendCommand(serial, CMD_FLASH_BEGIN, beginPayload, timeoutMs = 10000)
                ?: return@withContext fail("FLASH_BEGIN failed.")

            if (beginResp.status != 0) {
                return@withContext fail("FLASH_BEGIN rejected (code 0x${beginResp.status.toString(16)})")
            }

            for (seq in 0 until numBlocks) {
                val start = seq * blockSize
                val end = (start + blockSize).coerceAtMost(firmwareBytes.size)
                val block = ByteArray(blockSize) { 0xFF.toByte() }
                System.arraycopy(firmwareBytes, start, block, 0, end - start)

                val checksum = computeChecksum(block)
                val packet = ByteBuffer.allocate(16 + block.size).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(block.size)
                    putInt(seq)
                    putInt(0)
                    putInt(0)
                    put(block)
                }.array()

                val dataResp = sendCommand(serial, CMD_FLASH_DATA, packet, checksum = checksum, timeoutMs = 3000)
                if (dataResp == null || dataResp.status != 0) {
                    return@withContext fail("FLASH_DATA failed at block $seq/$numBlocks.")
                }

                val pct = 0.30f + (0.62f * (seq + 1).toFloat() / numBlocks.toFloat())
                _state.value = _state.value.copy(progress = pct)
                if (seq == 0 || seq == numBlocks - 1 || seq % 16 == 0) {
                    appendLog("Writing 0x${(flashOffset + start).toString(16)} (${seq + 1}/$numBlocks)")
                }
            }

            _state.value = _state.value.copy(stage = FlashStage.VERIFYING, progress = 0.95f)
            appendLog("Finalizing flash & rebooting ESP32...")
            val endPayload = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(0).array()
            sendCommand(serial, CMD_FLASH_END, endPayload, timeoutMs = 2000)
            hardReset(serial)

            _state.value = _state.value.copy(stage = FlashStage.DONE, progress = 1f)
            appendLog("Flash complete. ESP32 booted into new firmware!")
            true
        } catch (e: Exception) {
            fail(e.message ?: "USB flashing failed.")
        } finally {
            serial?.close()
        }
    }

    /**
     * Standard esptool classic DTR/RTS reset pulse sequence to enter ROM bootloader.
     */
    private suspend fun enterBootloader(serial: UsbSerialConnection) {
        appendLog("Triggering DTR/RTS auto-reset sequence...")
        serial.setControlLines(dtr = false, rts = true)
        delay(100)
        serial.setControlLines(dtr = true, rts = false)
        delay(50)
        serial.setControlLines(dtr = false, rts = false)
        delay(120)
        serial.purgeInput()
    }

    private suspend fun hardReset(serial: UsbSerialConnection) {
        serial.setControlLines(dtr = false, rts = true)
        delay(100)
        serial.setControlLines(dtr = false, rts = false)
    }

    private suspend fun syncBootloader(serial: UsbSerialConnection): Boolean {
        val syncData = ByteArray(36) { index ->
            when (index) {
                0 -> 0x07
                1 -> 0x07
                2 -> 0x12
                3 -> 0x20
                else -> 0x55
            }
        }
        repeat(7) {
            val resp = sendCommand(serial, CMD_SYNC, syncData, timeoutMs = 350)
            if (resp != null && resp.command == CMD_SYNC) {
                // Drain extra sync echoes
                delay(40)
                serial.purgeInput()
                return true
            }
            delay(80)
        }
        return false
    }

    private fun detectChipType(serial: UsbSerialConnection): String {
        val regPayload = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(CHIP_DETECT_MAGIC_REG_ADDR)
            .array()
        val resp = sendCommand(serial, CMD_READ_REG, regPayload, timeoutMs = 600) ?: return "ESP32 (Unknown)"
        return when (resp.value) {
            0x00F01D83 -> "ESP32-D0WDQ6"
            0x000007C6 -> "ESP32-S2"
            0x00000009 -> "ESP32-S3"
            0x6921506F, 0x1B31506F -> "ESP32-C3"
            0x2CE0806F -> "ESP32-C6"
            else -> "ESP32 (ID 0x${resp.value.toString(16)})"
        }
    }

    private suspend fun changeBaudRate(
        serial: UsbSerialConnection,
        newBaud: Int,
        oldBaud: Int
    ): Boolean {
        val payload = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(newBaud)
            putInt(oldBaud)
        }.array()
        val resp = sendCommand(serial, CMD_CHANGE_BAUDRATE, payload, timeoutMs = 800) ?: return false
        delay(50)
        serial.setBaudRate(newBaud)
        delay(50)
        serial.purgeInput()
        return resp.status == 0
    }

    private fun computeChecksum(data: ByteArray): Int {
        var cs = 0xEF
        for (b in data) {
            cs = cs xor (b.toInt() and 0xFF)
        }
        return cs and 0xFF
    }

    private data class SlipResponse(val command: Int, val value: Int, val status: Int)

    private fun sendCommand(
        serial: UsbSerialConnection,
        opcode: Int,
        data: ByteArray,
        checksum: Int = 0,
        timeoutMs: Int = 1000
    ): SlipResponse? {
        val header = ByteBuffer.allocate(8 + data.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(0x00) // request direction
            put(opcode.toByte())
            putShort(data.size.toShort())
            putInt(checksum)
            put(data)
        }.array()

        val encoded = slipEncode(header)
        if (serial.write(encoded, timeoutMs) < 0) return null

        val deadline = System.currentTimeMillis() + timeoutMs
        val rawBuffer = ByteArray(512)
        val frameStream = ByteArrayOutputStream()
        var inFrame = false
        var escaping = false

        while (System.currentTimeMillis() < deadline) {
            val readCount = serial.read(rawBuffer, 150)
            for (i in 0 until readCount) {
                val b = rawBuffer[i].toInt() and 0xFF
                when {
                    b == SLIP_END -> {
                        if (inFrame && frameStream.size() >= 8) {
                            val decoded = frameStream.toByteArray()
                            if (decoded[0].toInt() == 0x01) { // response direction
                                val bb = ByteBuffer.wrap(decoded).order(ByteOrder.LITTLE_ENDIAN)
                                bb.get() // direction
                                val cmd = bb.get().toInt() and 0xFF
                                val size = bb.short.toInt() and 0xFFFF
                                val value = bb.int
                                val status = if (size >= 2 && decoded.size >= 10) {
                                    decoded[8].toInt() and 0xFF
                                } else 0
                                if (cmd == opcode) {
                                    return SlipResponse(cmd, value, status)
                                }
                            }
                        }
                        frameStream.reset()
                        inFrame = true
                        escaping = false
                    }
                    !inFrame -> Unit
                    escaping -> {
                        when (b) {
                            SLIP_ESC_END -> frameStream.write(SLIP_END)
                            SLIP_ESC_ESC -> frameStream.write(SLIP_ESC)
                            else -> frameStream.write(b)
                        }
                        escaping = false
                    }
                    b == SLIP_ESC -> escaping = true
                    else -> frameStream.write(b)
                }
            }
        }
        return null
    }

    private fun slipEncode(payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(payload.size + 16)
        out.write(SLIP_END)
        for (byte in payload) {
            when (val b = byte.toInt() and 0xFF) {
                SLIP_END -> {
                    out.write(SLIP_ESC)
                    out.write(SLIP_ESC_END)
                }
                SLIP_ESC -> {
                    out.write(SLIP_ESC)
                    out.write(SLIP_ESC_ESC)
                }
                else -> out.write(b)
            }
        }
        out.write(SLIP_END)
        return out.toByteArray()
    }

    private fun fail(message: String): Boolean {
        appendLog("ERROR: $message")
        _state.value = _state.value.copy(stage = FlashStage.ERROR, errorMessage = message)
        return false
    }

    companion object {
        private const val SLIP_END = 0xC0
        private const val SLIP_ESC = 0xDB
        private const val SLIP_ESC_END = 0xDC
        private const val SLIP_ESC_ESC = 0xDD

        private const val CMD_FLASH_BEGIN = 0x02
        private const val CMD_FLASH_DATA = 0x03
        private const val CMD_FLASH_END = 0x04
        private const val CMD_SYNC = 0x08
        private const val CMD_READ_REG = 0x0A
        private const val CMD_SPI_ATTACH = 0x0D
        private const val CMD_CHANGE_BAUDRATE = 0x0F
        private const val CMD_ERASE_FLASH = 0xD0

        private const val CHIP_DETECT_MAGIC_REG_ADDR = 0x40001000
    }
}
