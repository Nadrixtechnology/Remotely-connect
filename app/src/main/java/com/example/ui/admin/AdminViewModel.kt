package com.example.ui.admin

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ble.BleConstants
import com.example.data.AliasManager
import com.example.data.AppAlias
import com.example.data.AppPreferencesRepository
import com.example.data.ButtonMapping
import com.example.data.ConnectivityMode
import com.example.data.CoverMode
import com.example.data.DisplayOption
import com.example.data.Esp32Board
import com.example.data.FirmwareConfig
import com.example.data.LaunchableApp
import com.example.data.MacroActionType
import com.example.data.ProvisionedDevice
import com.example.data.RemoteCommandEvent
import com.example.data.SecurePinStore
import com.example.data.UsbChipInfo
import com.example.firmware.Esp32CodeGenerator
import com.example.service.BleControlService
import com.example.service.BleTelemetry
import com.example.service.CommandBus
import com.example.usb.Esp32SlipFlasher
import com.example.usb.FlashState
import com.example.usb.UsbSerialDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class AdminViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val prefsRepo = AppPreferencesRepository(appContext)
    val pinStore = SecurePinStore(appContext)
    private val usbManager = appContext.getSystemService(Context.USB_SERVICE) as UsbManager
    private val flasher = Esp32SlipFlasher()

    val activeAlias: StateFlow<AppAlias> = prefsRepo.activeAliasFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppAlias.CALCULATOR)

    val coverMode: StateFlow<CoverMode> = prefsRepo.coverModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CoverMode.CALCULATOR)

    val customHtml: StateFlow<String> = prefsRepo.customHtmlFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            AppPreferencesRepository.DEFAULT_CUSTOM_HTML
        )

    val firmwareConfig: StateFlow<FirmwareConfig> = prefsRepo.firmwareConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FirmwareConfig())

    val provisionedDevice: StateFlow<ProvisionedDevice> = prefsRepo.provisionedDeviceFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProvisionedDevice())

    val autoReconnect: StateFlow<Boolean> = prefsRepo.autoReconnectFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val bootAutoStart: StateFlow<Boolean> = prefsRepo.bootAutoStartFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val notifTitle: StateFlow<String> = prefsRepo.notifTitleFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val notifBody: StateFlow<String> = prefsRepo.notifBodyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Ready in background")

    val bleTelemetry: StateFlow<BleTelemetry> = CommandBus.bleTelemetry
    val commandEvents: StateFlow<List<RemoteCommandEvent>> = CommandBus.commandEvents
    val accessibilityActive: StateFlow<Boolean> = CommandBus.accessibilityActive
    val flashState: StateFlow<FlashState> = flasher.state

    private val _usbDevices = MutableStateFlow<List<UsbChipInfo>>(emptyList())
    val usbDevices: StateFlow<List<UsbChipInfo>> = _usbDevices.asStateFlow()

    private val _selectedFirmwareName = MutableStateFlow<String?>(null)
    val selectedFirmwareName: StateFlow<String?> = _selectedFirmwareName.asStateFlow()

    private val _selectedFirmwareBytes = MutableStateFlow<ByteArray?>(null)
    val selectedFirmwareBytes: StateFlow<ByteArray?> = _selectedFirmwareBytes.asStateFlow()

    private val _eraseBeforeFlash = MutableStateFlow(true)
    val eraseBeforeFlash: StateFlow<Boolean> = _eraseBeforeFlash.asStateFlow()

    private val _launchableApps = MutableStateFlow<List<LaunchableApp>>(emptyList())
    val launchableApps: StateFlow<List<LaunchableApp>> = _launchableApps.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _pinDigitsPreview = MutableStateFlow(pinStore.getPinDigitsOnly())
    val pinDigitsPreview: StateFlow<String> = _pinDigitsPreview.asStateFlow()

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    flasher.appendLog(
                        if (granted) "USB OTG permission granted." else "USB OTG permission denied."
                    )
                    refreshUsbDevices()
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    refreshUsbDevices()
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(
            appContext,
            usbReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        refreshUsbDevices()
        viewModelScope.launch(Dispatchers.IO) {
            _launchableApps.value = AliasManager.queryLaunchableApps(appContext)
        }
    }

    override fun onCleared() {
        try {
            appContext.unregisterReceiver(usbReceiver)
        } catch (_: Exception) {
        }
        super.onCleared()
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun matchesPin(candidate: String): Boolean = pinStore.matchesUnlockSequence(candidate)

    fun updateSecretPin(newPinDigits: String): Boolean {
        val ok = pinStore.setSecretSequence(newPinDigits)
        if (ok) {
            _pinDigitsPreview.value = pinStore.getPinDigitsOnly()
            _toastMessage.value = "Secret unlock PIN updated (EncryptedSharedPreferences)."
        } else {
            _toastMessage.value = "PIN must be 4–12 numeric digits."
        }
        return ok
    }

    // ===== Dynamic Identity & Cover =====

    fun switchAppAlias(alias: AppAlias) {
        viewModelScope.launch {
            AliasManager.switchAlias(appContext, alias)
            prefsRepo.setActiveAlias(alias)
            _toastMessage.value = "Launcher identity switched to ${alias.displayName}."
        }
    }

    fun setCoverMode(mode: CoverMode) {
        viewModelScope.launch {
            prefsRepo.setCoverMode(mode)
            _toastMessage.value = "Cover UI set to ${mode.label}."
        }
    }

    fun saveCustomHtml(html: String) {
        viewModelScope.launch {
            prefsRepo.setCustomHtml(html)
            _toastMessage.value = "Custom HTML/CSS/JS cover saved."
        }
    }

    fun updateStealthNotification(title: String, body: String) {
        viewModelScope.launch {
            prefsRepo.setStealthNotification(title.trim(), body.trim())
            if (CommandBus.bleTelemetry.value.serviceRunning) {
                BleControlService.reconnect(appContext)
            }
            _toastMessage.value = "Stealth notification updated."
        }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoReconnect(enabled)
        }
    }

    fun setBootAutoStart(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setBootAutoStart(enabled)
        }
    }

    // ===== BLE Service Controls =====

    fun startBleService() {
        BleControlService.start(appContext)
        _toastMessage.value = "BLE background service started."
    }

    fun stopBleService() {
        BleControlService.stop(appContext)
        _toastMessage.value = "BLE background service stopped."
    }

    fun reconnectBle() {
        BleControlService.reconnect(appContext)
        _toastMessage.value = "Scanning for paired ESP32 Service UUID..."
    }

    fun sendLedTest() {
        BleControlService.sendLedTest(appContext)
        _toastMessage.value = "Sent LED_TEST command over BLE."
    }

    fun simulateRemoteCommand(command: String) {
        CommandBus.emitCommand(command, source = "TEST")
        if (!CommandBus.accessibilityActive.value) {
            CommandBus.recordEvent(
                RemoteCommandEvent(
                    command = command,
                    timestampMs = System.currentTimeMillis(),
                    executedSummary = "Queued (Enable Accessibility Service to execute global actions)",
                    source = "TEST",
                    accessibilityActive = false
                )
            )
        }
    }

    fun clearCommandLog() {
        CommandBus.clearEvents()
    }

    // ===== Hardware Builder Config =====

    fun updateConfig(transform: (FirmwareConfig) -> FirmwareConfig) {
        viewModelScope.launch {
            val current = prefsRepo.getFirmwareConfigSnapshot()
            val updated = transform(current)
            prefsRepo.saveFirmwareConfig(updated)
        }
    }

    fun selectBoard(board: Esp32Board) {
        updateConfig { cfg ->
            val sanitizedButtons = cfg.buttons.mapIndexed { idx, btn ->
                val pin = if (btn.gpioPin in board.safeButtonGpios) btn.gpioPin
                else board.safeButtonGpios.getOrElse(idx) { board.safeButtonGpios.first() }
                btn.copy(gpioPin = pin)
            }
            cfg.copy(
                board = board,
                onboardLedPin = board.defaultOnboardLedPin,
                statusLedPin = board.defaultStatusLedPin,
                buttons = sanitizedButtons
            )
        }
    }

    fun addButton() {
        updateConfig { cfg ->
            val usedPins = cfg.buttons.map { it.gpioPin }.toSet()
            val nextPin = cfg.board.safeButtonGpios.firstOrNull { it !in usedPins }
                ?: cfg.board.safeButtonGpios.first()
            val index = cfg.buttons.size + 1
            val newBtn = ButtonMapping(
                id = "btn_${System.currentTimeMillis()}",
                gpioPin = nextPin,
                label = "Button $index",
                bleCommand = "BTN_$index",
                macroAction = MacroActionType.HOME_THEN_BACK,
                delayMs = 300
            )
            cfg.copy(buttons = cfg.buttons + newBtn)
        }
    }

    fun removeButton(id: String) {
        updateConfig { cfg ->
            if (cfg.buttons.size <= 1) cfg else cfg.copy(buttons = cfg.buttons.filterNot { it.id == id })
        }
    }

    fun updateButton(updated: ButtonMapping) {
        updateConfig { cfg ->
            cfg.copy(buttons = cfg.buttons.map { if (it.id == updated.id) updated else it })
        }
    }

    fun regenerateServiceUuid() {
        updateConfig { cfg ->
            cfg.copy(serviceUuid = UUID.randomUUID().toString())
        }
        _toastMessage.value = "Generated new BLE Service UUID."
    }

    fun resetDefaultUuids() {
        updateConfig { cfg ->
            cfg.copy(
                serviceUuid = BleConstants.DEFAULT_SERVICE_UUID,
                charWriteUuid = BleConstants.DEFAULT_WRITE_CHAR_UUID,
                charNotifyUuid = BleConstants.DEFAULT_NOTIFY_CHAR_UUID
            )
        }
    }

    fun generateSketchCode(config: FirmwareConfig): String = Esp32CodeGenerator.generate(config)

    fun exportSketchIntent(config: FirmwareConfig): Intent? {
        return try {
            val dir = File(appContext.cacheDir, "firmware").apply { mkdirs() }
            val file = File(dir, "esp32_remote.ino")
            file.writeText(Esp32CodeGenerator.generate(config))
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "esp32_remote.ino")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (e: Exception) {
            _toastMessage.value = "Export failed: ${e.message}"
            null
        }
    }

    // ===== USB OTG Auto-Detection & Flashing =====

    fun refreshUsbDevices() {
        _usbDevices.value = UsbSerialDetector.scanDevices(usbManager)
    }

    fun requestUsbPermission(chip: UsbChipInfo) {
        val device = usbManager.deviceList[chip.deviceKey] ?: return
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pi = PendingIntent.getBroadcast(appContext, 0, Intent(ACTION_USB_PERMISSION), flags)
        usbManager.requestPermission(device, pi)
    }

    fun setEraseBeforeFlash(enabled: Boolean) {
        _eraseBeforeFlash.value = enabled
    }

    fun loadFirmwareBinary(uri: Uri, displayName: String?) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            if (bytes != null && bytes.isNotEmpty()) {
                _selectedFirmwareBytes.value = bytes
                _selectedFirmwareName.value = displayName ?: "firmware.bin"
                flasher.appendLog("Selected binary: ${displayName ?: "firmware.bin"} (${bytes.size} bytes)")
            } else {
                _toastMessage.value = "Could not read selected .bin file."
            }
        }
    }

    fun eraseConnectedEsp32(chip: UsbChipInfo) {
        val device: UsbDevice = usbManager.deviceList[chip.deviceKey] ?: run {
            _toastMessage.value = "USB device disconnected."
            refreshUsbDevices()
            return
        }
        if (!usbManager.hasPermission(device)) {
            requestUsbPermission(chip)
            return
        }
        viewModelScope.launch {
            val cfg = prefsRepo.getFirmwareConfigSnapshot()
            flasher.eraseFlashOnly(usbManager, device, cfg.baudRate)
        }
    }

    fun flashConnectedEsp32(chip: UsbChipInfo) {
        val device: UsbDevice = usbManager.deviceList[chip.deviceKey] ?: run {
            _toastMessage.value = "USB device disconnected."
            refreshUsbDevices()
            return
        }
        val bytes = _selectedFirmwareBytes.value ?: run {
            _toastMessage.value = "Select a compiled .bin firmware file first."
            return
        }
        if (!usbManager.hasPermission(device)) {
            requestUsbPermission(chip)
            return
        }
        viewModelScope.launch {
            val cfg = prefsRepo.getFirmwareConfigSnapshot()
            val ok = flasher.flashFirmware(
                usbManager = usbManager,
                device = device,
                firmwareBytes = bytes,
                baudRate = cfg.baudRate,
                flashFreqMhz = cfg.flashFreqMhz,
                eraseFirst = _eraseBeforeFlash.value
            )
            if (ok) {
                val detected = flasher.state.value.detectedChip.ifBlank { cfg.board.chipFamily }
                prefsRepo.saveProvisionedDevice(
                    ProvisionedDevice(
                        deviceName = cfg.deviceName,
                        macAddress = "",
                        serviceUuid = cfg.serviceUuid,
                        lastChipType = detected,
                        lastConnectedMs = System.currentTimeMillis()
                    )
                )
                _toastMessage.value = "ESP32 flashed & BLE UUID saved for zero-touch pairing."
            }
        }
    }

    fun clearFlashLogs() {
        flasher.resetLogs()
    }

    companion object {
        private const val ACTION_USB_PERMISSION = "com.example.action.USB_PERMISSION"
    }
}
