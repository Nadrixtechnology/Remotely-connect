package com.example.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import com.example.data.UsbChipInfo
import com.example.data.UsbDriverType
import java.io.Closeable

/**
 * Multi-chip Android UsbManager UART driver supporting CP210x, CH340/CH341/CH9102,
 * FTDI FT232/FT2232, and Espressif native USB CDC-ACM / USB-Serial/JTAG.
 */
class UsbSerialConnection(
    val device: UsbDevice,
    val driverType: UsbDriverType,
    private val connection: UsbDeviceConnection,
    private val usbInterface: UsbInterface,
    private val readEndpoint: UsbEndpoint,
    private val writeEndpoint: UsbEndpoint
) : Closeable {

    private var currentDtr = false
    private var currentRts = false

    fun initialize(baudRate: Int) {
        when (driverType) {
            UsbDriverType.CP210X -> {
                connection.controlTransfer(0x41, 0x00, 0x0001, usbInterface.id, null, 0, 500) // IFC_ENABLE
                setBaudRate(baudRate)
                connection.controlTransfer(0x41, 0x03, 0x0800, usbInterface.id, null, 0, 500) // 8N1
            }
            UsbDriverType.CH34X -> {
                connection.controlTransfer(0x40, 0xA1, 0x0000, 0x0000, null, 0, 500) // Serial init
                connection.controlTransfer(0x40, 0x9A, 0x2518, 0x00C3, null, 0, 500) // 8N1
                setBaudRate(baudRate)
            }
            UsbDriverType.FTDI -> {
                connection.controlTransfer(0x40, 0x00, 0x0000, 0x0000, null, 0, 500) // Reset
                connection.controlTransfer(0x40, 0x04, 0x0008, 0x0000, null, 0, 500) // 8N1
                setBaudRate(baudRate)
            }
            UsbDriverType.CDC_ACM -> {
                setBaudRate(baudRate)
                setControlLines(dtr = false, rts = false)
            }
        }
    }

    fun setBaudRate(baudRate: Int) {
        when (driverType) {
            UsbDriverType.CP210X -> {
                val data = byteArrayOf(
                    (baudRate and 0xFF).toByte(),
                    ((baudRate shr 8) and 0xFF).toByte(),
                    ((baudRate shr 16) and 0xFF).toByte(),
                    ((baudRate shr 24) and 0xFF).toByte()
                )
                connection.controlTransfer(0x41, 0x1E, 0x0000, usbInterface.id, data, 4, 500)
            }
            UsbDriverType.CH34X -> {
                // CH340 baud rate register divisor table (12MHz clock base)
                val (factor, prescaler) = when (baudRate) {
                    921600 -> 0xF307 to 0x0000
                    460800 -> 0xF307 to 0x0000
                    230400 -> 0xE603 to 0x0000
                    115200 -> 0xCC03 to 0x0000
                    57600 -> 0x9803 to 0x0000
                    9600 -> 0xB202 to 0x0000
                    else -> 0xCC03 to 0x0000
                }
                connection.controlTransfer(0x40, 0x9A, 0x1312, factor, null, 0, 500)
                connection.controlTransfer(0x40, 0x9A, 0x0F2C, prescaler, null, 0, 500)
            }
            UsbDriverType.FTDI -> {
                val divisor = (3_000_000 / baudRate).coerceAtLeast(1)
                connection.controlTransfer(0x40, 0x03, divisor, 0x0000, null, 0, 500)
            }
            UsbDriverType.CDC_ACM -> {
                val lineCoding = byteArrayOf(
                    (baudRate and 0xFF).toByte(),
                    ((baudRate shr 8) and 0xFF).toByte(),
                    ((baudRate shr 16) and 0xFF).toByte(),
                    ((baudRate shr 24) and 0xFF).toByte(),
                    0x00, // 1 stop bit
                    0x00, // no parity
                    0x08  // 8 data bits
                )
                connection.controlTransfer(0x21, 0x20, 0x0000, 0x0000, lineCoding, lineCoding.size, 500)
            }
        }
    }

    fun setControlLines(dtr: Boolean, rts: Boolean) {
        currentDtr = dtr
        currentRts = rts
        when (driverType) {
            UsbDriverType.CP210X -> {
                var value = 0x0300 // mask DTR + RTS
                if (dtr) value = value or 0x0001
                if (rts) value = value or 0x0002
                connection.controlTransfer(0x41, 0x07, value, usbInterface.id, null, 0, 500)
            }
            UsbDriverType.CH34X -> {
                var value = 0
                if (!dtr) value = value or 0x20
                if (!rts) value = value or 0x40
                connection.controlTransfer(0x40, 0xA4, value.inv() and 0xFF, 0x0000, null, 0, 500)
            }
            UsbDriverType.FTDI -> {
                var value = 0x0300
                if (dtr) value = value or 0x0001
                if (rts) value = value or 0x0002
                connection.controlTransfer(0x40, 0x01, value, 0x0000, null, 0, 500)
            }
            UsbDriverType.CDC_ACM -> {
                var value = 0
                if (dtr) value = value or 0x01
                if (rts) value = value or 0x02
                connection.controlTransfer(0x21, 0x22, value, 0x0000, null, 0, 500)
            }
        }
    }

    fun write(data: ByteArray, timeoutMs: Int = 1000): Int {
        var offset = 0
        val maxChunk = writeEndpoint.maxPacketSize.coerceAtLeast(64)
        while (offset < data.size) {
            val count = (data.size - offset).coerceAtMost(maxChunk)
            val chunk = data.copyOfRange(offset, offset + count)
            val written = connection.bulkTransfer(writeEndpoint, chunk, chunk.size, timeoutMs)
            if (written < 0) return if (offset == 0) -1 else offset
            offset += written
        }
        return offset
    }

    fun read(buffer: ByteArray, timeoutMs: Int = 300): Int {
        val raw = connection.bulkTransfer(readEndpoint, buffer, buffer.size, timeoutMs)
        if (raw <= 0) return 0
        if (driverType == UsbDriverType.FTDI) {
            // Strip 2-byte FTDI modem status header
            return if (raw <= 2) 0 else {
                System.arraycopy(buffer, 2, buffer, 0, raw - 2)
                raw - 2
            }
        }
        return raw
    }

    fun purgeInput() {
        val scratch = ByteArray(512)
        while (read(scratch, 25) > 0) {
            // Drain stale bootloader boot logs
        }
    }

    override fun close() {
        try {
            connection.releaseInterface(usbInterface)
        } catch (_: Exception) {
        }
        try {
            connection.close()
        } catch (_: Exception) {
        }
    }
}

object UsbSerialDetector {

    fun scanDevices(usbManager: UsbManager): List<UsbChipInfo> {
        return usbManager.deviceList.values.mapNotNull { device ->
            val driver = identifyDriver(device) ?: return@mapNotNull null
            UsbChipInfo(
                deviceKey = device.deviceName,
                deviceName = device.deviceName,
                vendorId = device.vendorId,
                productId = device.productId,
                driverType = driver,
                productLabel = device.productName?.takeIf { it.isNotBlank() } ?: driver.label,
                hasPermission = usbManager.hasPermission(device)
            )
        }.sortedBy { it.deviceName }
    }

    fun identifyDriver(device: UsbDevice): UsbDriverType? {
        return when (device.vendorId) {
            0x10C4 -> UsbDriverType.CP210X // Silicon Labs CP2102/CP2104/CP2102N
            0x1A86 -> UsbDriverType.CH34X  // WCH CH340/CH341/CH9102/CH343
            0x0403 -> UsbDriverType.FTDI   // FTDI FT232R/FT2232
            0x303A -> UsbDriverType.CDC_ACM // Espressif Native USB-Serial/JTAG & CDC
            else -> {
                for (i in 0 until device.interfaceCount) {
                    val iface = device.getInterface(i)
                    if (iface.interfaceClass == UsbConstants.USB_CLASS_COMM ||
                        iface.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA
                    ) {
                        return UsbDriverType.CDC_ACM
                    }
                }
                null
            }
        }
    }

    fun openDevice(usbManager: UsbManager, device: UsbDevice): UsbSerialConnection? {
        val driver = identifyDriver(device) ?: return null
        val connection = usbManager.openDevice(device) ?: return null

        var chosenInterface: UsbInterface? = null
        var inEp: UsbEndpoint? = null
        var outEp: UsbEndpoint? = null

        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            var candidateIn: UsbEndpoint? = null
            var candidateOut: UsbEndpoint? = null
            for (e in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(e)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN) candidateIn = ep
                    else candidateOut = ep
                }
            }
            if (candidateIn != null && candidateOut != null) {
                chosenInterface = iface
                inEp = candidateIn
                outEp = candidateOut
                break
            }
        }

        if (chosenInterface == null || inEp == null || outEp == null) {
            connection.close()
            return null
        }

        if (!connection.claimInterface(chosenInterface, true)) {
            connection.close()
            return null
        }

        return UsbSerialConnection(device, driver, connection, chosenInterface, inEp, outEp)
    }
}
