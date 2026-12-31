package com.example.data

import com.example.ble.BleConstants
import org.json.JSONArray
import org.json.JSONObject

enum class AppAlias(
    val componentClass: String,
    val displayName: String,
    val defaultNotifTitle: String
) {
    CALCULATOR("com.example.CalculatorAlias", "Calculator", "Calculator Service"),
    NOTES("com.example.NotesAlias", "Notes", "Notes Sync Service"),
    CALENDAR("com.example.CalendarAlias", "Calendar", "Calendar Reminder Service");

    companion object {
        fun fromName(value: String?): AppAlias =
            entries.firstOrNull { it.name == value } ?: CALCULATOR
    }
}

enum class CoverMode(val label: String) {
    CALCULATOR("Calculator"),
    CUSTOM_WEB("Custom HTML/JS");

    companion object {
        fun fromName(value: String?): CoverMode =
            entries.firstOrNull { it.name == value } ?: CALCULATOR
    }
}

enum class Esp32Board(
    val boardName: String,
    val chipFamily: String,
    val defaultOnboardLedPin: Int,
    val defaultStatusLedPin: Int,
    val safeButtonGpios: List<Int>,
    val i2cSdaPin: Int,
    val i2cSclPin: Int,
    val flashSizeMb: Int,
    val cpuDesc: String,
    val usbBridgeHint: String
) {
    DEVKIT_V1(
        boardName = "ESP32 DevKit V1",
        chipFamily = "ESP32-D0WDQ6",
        defaultOnboardLedPin = 2,
        defaultStatusLedPin = 4,
        safeButtonGpios = listOf(12, 13, 14, 15, 18, 19, 23, 25, 26, 27, 32, 33),
        i2cSdaPin = 21,
        i2cSclPin = 22,
        flashSizeMb = 4,
        cpuDesc = "Dual-core Xtensa 240MHz",
        usbBridgeHint = "CP2102 / CH340"
    ),
    ESP32_S3(
        boardName = "ESP32-S3 DevKit",
        chipFamily = "ESP32-S3",
        defaultOnboardLedPin = 2,
        defaultStatusLedPin = 4,
        safeButtonGpios = listOf(1, 5, 6, 7, 10, 11, 12, 13, 14, 15, 16, 17, 18, 38, 40, 41),
        i2cSdaPin = 8,
        i2cSclPin = 9,
        flashSizeMb = 8,
        cpuDesc = "Dual-core Xtensa LX7 240MHz",
        usbBridgeHint = "Native USB CDC / CH343"
    ),
    ESP32_C3(
        boardName = "ESP32-C3 SuperMini",
        chipFamily = "ESP32-C3",
        defaultOnboardLedPin = 8,
        defaultStatusLedPin = 4,
        safeButtonGpios = listOf(0, 1, 2, 3, 4, 5, 6, 7, 10, 20, 21),
        i2cSdaPin = 6,
        i2cSclPin = 7,
        flashSizeMb = 4,
        cpuDesc = "Single-core RISC-V 160MHz",
        usbBridgeHint = "Native USB-Serial/JTAG"
    );

    companion object {
        fun fromName(value: String?): Esp32Board =
            entries.firstOrNull { it.name == value } ?: DEVKIT_V1
    }
}

enum class DisplayOption(val label: String, val subtitle: String) {
    NONE("None", "Dual LED status only"),
    OLED_SSD1306_I2C("OLED SSD1306 (I2C)", "128×64 monochrome status screen"),
    TFT_SPI("TFT Display (SPI)", "Color SPI status & telemetry panel");

    companion object {
        fun fromName(value: String?): DisplayOption =
            entries.firstOrNull { it.name == value } ?: NONE
    }
}

enum class ConnectivityMode(val label: String, val subtitle: String) {
    BLE_ONLY("BLE Only (Stealth)", "Lowest power, no Wi-Fi radio, no status bar icon"),
    WIFI_ONLY("Same Wi-Fi", "Local UDP / HTTP control over LAN"),
    DUAL_MODE("Dual Mode (BLE + Wi-Fi)", "Instant BLE priority with LAN web fallback");

    companion object {
        fun fromName(value: String?): ConnectivityMode =
            entries.firstOrNull { it.name == value } ?: BLE_ONLY
    }
}

enum class MacroActionType(val label: String, val shortLabel: String) {
    HOME_ONLY("Home Screen Only", "Home"),
    HOME_THEN_BACK("Home -> Delay -> Back", "Home + Back"),
    HOME_THEN_RECENTS("Home -> Delay -> Recents", "Home + Recents"),
    HOME_THEN_LAUNCH_APP("Home -> Delay -> Launch App", "Home + App"),
    HOME_THEN_NOTIFICATIONS("Home -> Delay -> Notifications", "Home + Shade"),
    HOME_THEN_LOCK_SCREEN("Home -> Delay -> Lock Screen", "Home + Lock"),
    HOME_THEN_GESTURE_SWIPE_UP("Home -> Delay -> Swipe Up Gesture", "Home + Swipe"),
    HOME_THEN_GESTURE_TAP("Home -> Delay -> Tap Coordinate", "Home + Tap");

    companion object {
        fun fromName(value: String?): MacroActionType =
            entries.firstOrNull { it.name == value } ?: HOME_ONLY
    }
}

data class ButtonMapping(
    val id: String,
    val gpioPin: Int,
    val label: String,
    val bleCommand: String,
    val macroAction: MacroActionType = MacroActionType.HOME_ONLY,
    val delayMs: Int = 300,
    val targetPackage: String = "",
    val gestureX: Float = 540f,
    val gestureY: Float = 1400f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("gpioPin", gpioPin)
        put("label", label)
        put("bleCommand", bleCommand)
        put("macroAction", macroAction.name)
        put("delayMs", delayMs)
        put("targetPackage", targetPackage)
        put("gestureX", gestureX.toDouble())
        put("gestureY", gestureY.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): ButtonMapping = ButtonMapping(
            id = obj.optString("id", "btn_${obj.optInt("gpioPin", 12)}"),
            gpioPin = obj.optInt("gpioPin", 12),
            label = obj.optString("label", "Button"),
            bleCommand = obj.optString("bleCommand", "BTN_HOME"),
            macroAction = MacroActionType.fromName(obj.optString("macroAction")),
            delayMs = obj.optInt("delayMs", 300).coerceIn(50, 3000),
            targetPackage = obj.optString("targetPackage", ""),
            gestureX = obj.optDouble("gestureX", 540.0).toFloat(),
            gestureY = obj.optDouble("gestureY", 1400.0).toFloat()
        )
    }
}

data class FirmwareConfig(
    val board: Esp32Board = Esp32Board.DEVKIT_V1,
    val deviceName: String = "ESP32-Utility-Node",
    val onboardLedPin: Int = 2,
    val statusLedPin: Int = 4,
    val buttons: List<ButtonMapping> = defaultButtons(),
    val display: DisplayOption = DisplayOption.NONE,
    val connectivity: ConnectivityMode = ConnectivityMode.BLE_ONLY,
    val wifiSsid: String = "",
    val wifiPassword: String = "",
    val enableWebServer: Boolean = false,
    val serviceUuid: String = BleConstants.DEFAULT_SERVICE_UUID,
    val charWriteUuid: String = BleConstants.DEFAULT_WRITE_CHAR_UUID,
    val charNotifyUuid: String = BleConstants.DEFAULT_NOTIFY_CHAR_UUID,
    val baudRate: Int = 115200,
    val flashFreqMhz: Int = 40
) {
    fun toJsonString(): String {
        val arr = JSONArray()
        buttons.forEach { arr.put(it.toJson()) }
        return JSONObject().apply {
            put("board", board.name)
            put("deviceName", deviceName)
            put("onboardLedPin", onboardLedPin)
            put("statusLedPin", statusLedPin)
            put("buttons", arr)
            put("display", display.name)
            put("connectivity", connectivity.name)
            put("wifiSsid", wifiSsid)
            put("wifiPassword", wifiPassword)
            put("enableWebServer", enableWebServer)
            put("serviceUuid", serviceUuid)
            put("charWriteUuid", charWriteUuid)
            put("charNotifyUuid", charNotifyUuid)
            put("baudRate", baudRate)
            put("flashFreqMhz", flashFreqMhz)
        }.toString()
    }

    companion object {
        fun defaultButtons(): List<ButtonMapping> = listOf(
            ButtonMapping(
                id = "btn_home",
                gpioPin = 13,
                label = "Priority Home",
                bleCommand = "BTN_HOME",
                macroAction = MacroActionType.HOME_THEN_RECENTS,
                delayMs = 300
            ),
            ButtonMapping(
                id = "btn_aux",
                gpioPin = 14,
                label = "Quick Back",
                bleCommand = "BTN_AUX",
                macroAction = MacroActionType.HOME_THEN_BACK,
                delayMs = 250
            ),
            ButtonMapping(
                id = "btn_macro",
                gpioPin = 27,
                label = "Macro Trigger",
                bleCommand = "BTN_MACRO",
                macroAction = MacroActionType.HOME_THEN_NOTIFICATIONS,
                delayMs = 300
            )
        )

        fun fromJsonString(raw: String?): FirmwareConfig {
            if (raw.isNullOrBlank()) return FirmwareConfig()
            return try {
                val obj = JSONObject(raw)
                val arr = obj.optJSONArray("buttons")
                val btns = mutableListOf<ButtonMapping>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        btns.add(ButtonMapping.fromJson(arr.getJSONObject(i)))
                    }
                }
                FirmwareConfig(
                    board = Esp32Board.fromName(obj.optString("board")),
                    deviceName = obj.optString("deviceName", "ESP32-Utility-Node"),
                    onboardLedPin = obj.optInt("onboardLedPin", 2),
                    statusLedPin = obj.optInt("statusLedPin", 4),
                    buttons = if (btns.isEmpty()) defaultButtons() else btns,
                    display = DisplayOption.fromName(obj.optString("display")),
                    connectivity = ConnectivityMode.fromName(obj.optString("connectivity")),
                    wifiSsid = obj.optString("wifiSsid", ""),
                    wifiPassword = obj.optString("wifiPassword", ""),
                    enableWebServer = obj.optBoolean("enableWebServer", false),
                    serviceUuid = obj.optString("serviceUuid", BleConstants.DEFAULT_SERVICE_UUID),
                    charWriteUuid = obj.optString("charWriteUuid", BleConstants.DEFAULT_WRITE_CHAR_UUID),
                    charNotifyUuid = obj.optString("charNotifyUuid", BleConstants.DEFAULT_NOTIFY_CHAR_UUID),
                    baudRate = obj.optInt("baudRate", 115200),
                    flashFreqMhz = obj.optInt("flashFreqMhz", 40)
                )
            } catch (_: Exception) {
                FirmwareConfig()
            }
        }
    }
}

data class ProvisionedDevice(
    val deviceName: String = "",
    val macAddress: String = "",
    val serviceUuid: String = BleConstants.DEFAULT_SERVICE_UUID,
    val lastChipType: String = "",
    val lastConnectedMs: Long = 0L
)

enum class BleConnectionState(val label: String) {
    DISCONNECTED("Disconnected"),
    SCANNING("Scanning"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    BLUETOOTH_OFF("Bluetooth Off"),
    MISSING_PERMISSION("Permission Required")
}

data class RemoteCommandEvent(
    val command: String,
    val timestampMs: Long,
    val executedSummary: String,
    val source: String = "BLE",
    val accessibilityActive: Boolean = false
)

enum class UsbDriverType(val label: String) {
    CP210X("Silicon Labs CP210x"),
    CH34X("WCH CH340/CH9102"),
    FTDI("FTDI FT232/FT2232"),
    CDC_ACM("ESP32 Native USB CDC/JTAG")
}

data class UsbChipInfo(
    val deviceKey: String,
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val driverType: UsbDriverType,
    val productLabel: String,
    val hasPermission: Boolean
)

enum class FlashStage(val label: String) {
    IDLE("Ready"),
    DETECTING("Detecting USB device"),
    CONNECTING_BOOTLOADER("Entering bootloader"),
    SYNCING("Syncing SLIP protocol"),
    DETECTING_CHIP("Reading chip ID"),
    ERASING("Erasing flash"),
    FLASHING("Writing firmware"),
    VERIFYING("Restarting ESP32"),
    DONE("Complete"),
    ERROR("Error")
}

data class LaunchableApp(
    val label: String,
    val packageName: String
)

data class CalcHistoryEntry(
    val expression: String,
    val result: String,
    val timestampMs: Long
)
