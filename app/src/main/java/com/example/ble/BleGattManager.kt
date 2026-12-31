package com.example.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import com.example.data.BleConnectionState
import com.example.service.CommandBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Stealth BLE GATT client manager.
 * Uses BluetoothLeScanner with ScanFilter targeting the saved ESP32 Service UUID
 * and connects strictly over TRANSPORT_LE (so Android never shows a BT Classic icon).
 * On connection + service discovery, sends "ACK_CONNECTED" so the ESP32 latches
 * both onboard LED (GPIO 2) and external Status LED (GPIO 4) SOLID ON.
 */
class BleGattManager(
    private val context: Context,
    private val onCommandReceived: (String) -> Unit,
    private val onDeviceConnected: (name: String, mac: String, serviceUuid: String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private var activeGatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var targetServiceUuid: UUID = UUID.fromString(BleConstants.DEFAULT_SERVICE_UUID)
    private var targetWriteUuid: UUID = UUID.fromString(BleConstants.DEFAULT_WRITE_CHAR_UUID)
    private var targetNotifyUuid: UUID = UUID.fromString(BleConstants.DEFAULT_NOTIFY_CHAR_UUID)

    private var isScanning = false
    private var autoReconnectEnabled = true
    private var reconnectJob: Job? = null
    private var rssiPollJob: Job? = null
    private var reconnectAttempts = 0
    private var stoppedByUser = false

    fun configureUuids(serviceUuid: String, writeUuid: String, notifyUuid: String) {
        targetServiceUuid = parseUuidOrDefault(serviceUuid, BleConstants.DEFAULT_SERVICE_UUID)
        targetWriteUuid = parseUuidOrDefault(writeUuid, BleConstants.DEFAULT_WRITE_CHAR_UUID)
        targetNotifyUuid = parseUuidOrDefault(notifyUuid, BleConstants.DEFAULT_NOTIFY_CHAR_UUID)
    }

    fun setAutoReconnect(enabled: Boolean) {
        autoReconnectEnabled = enabled
        if (!enabled) {
            reconnectJob?.cancel()
        }
    }

    fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun startZeroTouchScan() {
        stoppedByUser = false
        if (!hasBlePermissions()) {
            CommandBus.updateTelemetry {
                it.copy(state = BleConnectionState.MISSING_PERMISSION, lastUpdatedMs = System.currentTimeMillis())
            }
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            CommandBus.updateTelemetry {
                it.copy(state = BleConnectionState.BLUETOOTH_OFF, lastUpdatedMs = System.currentTimeMillis())
            }
            scheduleReconnect()
            return
        }
        if (activeGatt != null && CommandBus.bleTelemetry.value.state == BleConnectionState.CONNECTED) {
            return
        }
        val scanner = adapter.bluetoothLeScanner ?: run {
            scheduleReconnect()
            return
        }
        if (isScanning) return

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(targetServiceUuid))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0)
            .build()

        try {
            isScanning = true
            CommandBus.updateTelemetry {
                it.copy(
                    state = BleConnectionState.SCANNING,
                    ledSolidOn = false,
                    lastUpdatedMs = System.currentTimeMillis()
                )
            }
            scanner.startScan(listOf(filter), settings, scanCallback)
        } catch (_: Exception) {
            isScanning = false
            CommandBus.updateTelemetry {
                it.copy(state = BleConnectionState.DISCONNECTED, lastUpdatedMs = System.currentTimeMillis())
            }
            scheduleReconnect()
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (!isScanning) return
        try {
            if (hasBlePermissions()) {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
            }
        } catch (_: Exception) {
        } finally {
            isScanning = false
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect(byUser: Boolean = false) {
        stoppedByUser = byUser
        reconnectJob?.cancel()
        rssiPollJob?.cancel()
        stopScan()
        try {
            activeGatt?.disconnect()
            activeGatt?.close()
        } catch (_: Exception) {
        }
        activeGatt = null
        writeCharacteristic = null
        CommandBus.updateTelemetry {
            it.copy(
                state = BleConnectionState.DISCONNECTED,
                ledSolidOn = false,
                rssi = 0,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun sendWritePayload(payload: String): Boolean {
        val gatt = activeGatt ?: return false
        val characteristic = writeCharacteristic ?: return false
        if (!hasBlePermissions()) return false
        val bytes = payload.toByteArray(Charsets.UTF_8)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(
                    characteristic,
                    bytes,
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                ) == 0
            } else {
                @Suppress("DEPRECATION")
                characteristic.value = bytes
                @Suppress("DEPRECATION")
                characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(characteristic)
            }
        } catch (_: Exception) {
            false
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            stopScan()
            reconnectAttempts = 0
            connectToDevice(device, result.rssi)
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
            CommandBus.updateTelemetry {
                it.copy(state = BleConnectionState.DISCONNECTED, lastUpdatedMs = System.currentTimeMillis())
            }
            scheduleReconnect()
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectToDevice(device: BluetoothDevice, initialRssi: Int) {
        if (!hasBlePermissions()) return
        val deviceName = try {
            device.name ?: "ESP32-Remote"
        } catch (_: Exception) {
            "ESP32-Remote"
        }
        CommandBus.updateTelemetry {
            it.copy(
                state = BleConnectionState.CONNECTING,
                deviceName = deviceName,
                macAddress = device.address ?: "",
                rssi = initialRssi,
                ledSolidOn = false,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
        activeGatt?.close()
        activeGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                reconnectAttempts = 0
                try {
                    gatt.requestMtu(BleConstants.TARGET_MTU)
                } catch (_: Exception) {
                    gatt.discoverServices()
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                rssiPollJob?.cancel()
                writeCharacteristic = null
                try {
                    gatt.close()
                } catch (_: Exception) {
                }
                if (activeGatt == gatt) activeGatt = null
                CommandBus.updateTelemetry {
                    it.copy(
                        state = BleConnectionState.DISCONNECTED,
                        ledSolidOn = false,
                        rssi = 0,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
                if (autoReconnectEnabled && !stoppedByUser) {
                    scheduleReconnect()
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            gatt.discoverServices()
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                gatt.disconnect()
                return
            }
            val service = gatt.getService(targetServiceUuid)
            if (service == null) {
                gatt.disconnect()
                return
            }
            writeCharacteristic = service.getCharacteristic(targetWriteUuid)
            val notifyChar = service.getCharacteristic(targetNotifyUuid)
            if (notifyChar != null) {
                gatt.setCharacteristicNotification(notifyChar, true)
                val cccd = notifyChar.getDescriptor(BleConstants.CCCD_UUID)
                if (cccd != null) {
                    val enableValue = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(cccd, enableValue)
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = enableValue
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(cccd)
                    }
                } else {
                    completeHandshake(gatt)
                }
            } else {
                completeHandshake(gatt)
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (descriptor.uuid == BleConstants.CCCD_UUID) {
                completeHandshake(gatt)
            }
        }

        @Suppress("DEPRECATION")
        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                handleIncomingBytes(characteristic.value)
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingBytes(value)
        }

        override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                CommandBus.updateTelemetry {
                    it.copy(rssi = rssi, lastUpdatedMs = System.currentTimeMillis())
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun completeHandshake(gatt: BluetoothGatt) {
        // Send ACK_CONNECTED so ESP32 immediately sets GPIO 2 + Status LED SOLID ON
        val ackSent = sendWritePayload(BleConstants.CMD_ACK_CONNECTED)
        val deviceName = try {
            gatt.device.name ?: "ESP32-Remote"
        } catch (_: Exception) {
            "ESP32-Remote"
        }
        val mac = gatt.device.address ?: ""
        CommandBus.updateTelemetry {
            it.copy(
                state = BleConnectionState.CONNECTED,
                deviceName = deviceName,
                macAddress = mac,
                ledSolidOn = ackSent,
                lastPacket = if (ackSent) "TX: ACK_CONNECTED" else "Connected",
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
        onDeviceConnected(deviceName, mac, targetServiceUuid.toString())
        startRssiPolling(gatt)
    }

    private fun handleIncomingBytes(bytes: ByteArray?) {
        val text = bytes?.toString(Charsets.UTF_8)?.trim().orEmpty()
        if (text.isEmpty()) return
        CommandBus.updateTelemetry {
            it.copy(lastPacket = "RX: $text", lastUpdatedMs = System.currentTimeMillis())
        }
        onCommandReceived(text)
    }

    @SuppressLint("MissingPermission")
    private fun startRssiPolling(gatt: BluetoothGatt) {
        rssiPollJob?.cancel()
        rssiPollJob = scope.launch {
            while (activeGatt == gatt && CommandBus.bleTelemetry.value.state == BleConnectionState.CONNECTED) {
                delay(4000L)
                try {
                    if (hasBlePermissions()) {
                        gatt.readRemoteRssi()
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private fun scheduleReconnect() {
        if (!autoReconnectEnabled || stoppedByUser) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            reconnectAttempts = (reconnectAttempts + 1).coerceAtMost(5)
            val delayMs = (BleConstants.RECONNECT_MIN_DELAY_MS * reconnectAttempts)
                .coerceAtMost(BleConstants.RECONNECT_MAX_DELAY_MS)
            delay(delayMs)
            startZeroTouchScan()
        }
    }

    private fun parseUuidOrDefault(candidate: String, fallback: String): UUID {
        return try {
            UUID.fromString(candidate.trim())
        } catch (_: Exception) {
            UUID.fromString(fallback)
        }
    }
}
