package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ble.BleConstants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "utility_node_prefs")

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val ACTIVE_ALIAS = stringPreferencesKey("active_alias")
        val COVER_MODE = stringPreferencesKey("cover_mode")
        val CUSTOM_HTML = stringPreferencesKey("custom_html")
        val FIRMWARE_CONFIG_JSON = stringPreferencesKey("firmware_config_json")
        val PROVISIONED_NAME = stringPreferencesKey("provisioned_name")
        val PROVISIONED_MAC = stringPreferencesKey("provisioned_mac")
        val PROVISIONED_SERVICE_UUID = stringPreferencesKey("provisioned_service_uuid")
        val PROVISIONED_CHIP = stringPreferencesKey("provisioned_chip")
        val PROVISIONED_LAST_MS = longPreferencesKey("provisioned_last_ms")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val BOOT_AUTO_START = booleanPreferencesKey("boot_auto_start")
        val NOTIF_TITLE_OVERRIDE = stringPreferencesKey("notif_title_override")
        val NOTIF_BODY_OVERRIDE = stringPreferencesKey("notif_body_override")
    }

    val activeAliasFlow: Flow<AppAlias> = context.appDataStore.data.map {
        AppAlias.fromName(it[Keys.ACTIVE_ALIAS])
    }

    val coverModeFlow: Flow<CoverMode> = context.appDataStore.data.map {
        CoverMode.fromName(it[Keys.COVER_MODE])
    }

    val customHtmlFlow: Flow<String> = context.appDataStore.data.map {
        it[Keys.CUSTOM_HTML] ?: DEFAULT_CUSTOM_HTML
    }

    val firmwareConfigFlow: Flow<FirmwareConfig> = context.appDataStore.data.map {
        FirmwareConfig.fromJsonString(it[Keys.FIRMWARE_CONFIG_JSON])
    }

    val provisionedDeviceFlow: Flow<ProvisionedDevice> = context.appDataStore.data.map {
        ProvisionedDevice(
            deviceName = it[Keys.PROVISIONED_NAME] ?: "",
            macAddress = it[Keys.PROVISIONED_MAC] ?: "",
            serviceUuid = it[Keys.PROVISIONED_SERVICE_UUID] ?: BleConstants.DEFAULT_SERVICE_UUID,
            lastChipType = it[Keys.PROVISIONED_CHIP] ?: "",
            lastConnectedMs = it[Keys.PROVISIONED_LAST_MS] ?: 0L
        )
    }

    val autoReconnectFlow: Flow<Boolean> = context.appDataStore.data.map {
        it[Keys.AUTO_RECONNECT] ?: true
    }

    val bootAutoStartFlow: Flow<Boolean> = context.appDataStore.data.map {
        it[Keys.BOOT_AUTO_START] ?: false
    }

    val notifTitleFlow: Flow<String> = context.appDataStore.data.map {
        it[Keys.NOTIF_TITLE_OVERRIDE] ?: ""
    }

    val notifBodyFlow: Flow<String> = context.appDataStore.data.map {
        it[Keys.NOTIF_BODY_OVERRIDE] ?: "Ready in background"
    }

    suspend fun setActiveAlias(alias: AppAlias) {
        context.appDataStore.edit { it[Keys.ACTIVE_ALIAS] = alias.name }
    }

    suspend fun setCoverMode(mode: CoverMode) {
        context.appDataStore.edit { it[Keys.COVER_MODE] = mode.name }
    }

    suspend fun setCustomHtml(html: String) {
        context.appDataStore.edit { it[Keys.CUSTOM_HTML] = html }
    }

    suspend fun saveFirmwareConfig(config: FirmwareConfig) {
        context.appDataStore.edit {
            it[Keys.FIRMWARE_CONFIG_JSON] = config.toJsonString()
            it[Keys.PROVISIONED_SERVICE_UUID] = config.serviceUuid
        }
    }

    suspend fun saveProvisionedDevice(device: ProvisionedDevice) {
        context.appDataStore.edit {
            it[Keys.PROVISIONED_NAME] = device.deviceName
            it[Keys.PROVISIONED_MAC] = device.macAddress
            it[Keys.PROVISIONED_SERVICE_UUID] = device.serviceUuid
            it[Keys.PROVISIONED_CHIP] = device.lastChipType
            it[Keys.PROVISIONED_LAST_MS] = device.lastConnectedMs
        }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.appDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setBootAutoStart(enabled: Boolean) {
        context.appDataStore.edit { it[Keys.BOOT_AUTO_START] = enabled }
    }

    suspend fun setStealthNotification(title: String, body: String) {
        context.appDataStore.edit {
            it[Keys.NOTIF_TITLE_OVERRIDE] = title
            it[Keys.NOTIF_BODY_OVERRIDE] = body
        }
    }

    suspend fun getFirmwareConfigSnapshot(): FirmwareConfig = firmwareConfigFlow.first()
    suspend fun getProvisionedDeviceSnapshot(): ProvisionedDevice = provisionedDeviceFlow.first()
    suspend fun getActiveAliasSnapshot(): AppAlias = activeAliasFlow.first()
    suspend fun getAutoReconnectSnapshot(): Boolean = autoReconnectFlow.first()
    suspend fun getBootAutoStartSnapshot(): Boolean = bootAutoStartFlow.first()

    companion object {
        const val DEFAULT_CUSTOM_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1.0">
<style>
  * { box-sizing: border-box; font-family: -apple-system, sans-serif; }
  body { margin: 0; background: #0e1014; color: #f3f6fa; display: flex; flex-direction: column; min-height: 100vh; padding: 28px 20px; }
  h1 { font-size: 22px; margin: 0 0 6px; font-weight: 600; }
  p { color: #8c98a9; font-size: 13px; margin: 0 0 24px; }
  .card { background: #181d26; border: 1px solid #283242; border-radius: 16px; padding: 18px; margin-bottom: 14px; }
  input, button { width: 100%; border-radius: 12px; border: 1px solid #283242; padding: 14px; font-size: 16px; }
  input { background: #0f131a; color: #f3f6fa; margin-bottom: 10px; }
  button { background: #ff7a29; color: #0b0e13; font-weight: 600; border: none; }
  .out { margin-top: 12px; font-size: 24px; font-weight: 600; color: #22d3ee; }
</style>
</head>
<body>
  <h1>Unit Converter</h1>
  <p>Quick metric &amp; temperature utility</p>
  <div class="card">
    <input id="c" type="number" placeholder="Celsius (°C)" value="24" />
    <button onclick="conv()">Convert to Fahrenheit</button>
    <div id="out" class="out">75.2 °F</div>
  </div>
  <div class="card">
    <input id="km" type="number" placeholder="Kilometers" value="10" />
    <button onclick="convDist()">Convert to Miles</button>
    <div id="dout" class="out">6.21 mi</div>
  </div>
  <script>
    function conv() {
      const c = parseFloat(document.getElementById('c').value || 0);
      document.getElementById('out').innerText = ((c * 9/5) + 32).toFixed(1) + ' °F';
    }
    function convDist() {
      const k = parseFloat(document.getElementById('km').value || 0);
      document.getElementById('dout').innerText = (k * 0.621371).toFixed(2) + ' mi';
    }
  </script>
</body>
</html>"""
    }
}
