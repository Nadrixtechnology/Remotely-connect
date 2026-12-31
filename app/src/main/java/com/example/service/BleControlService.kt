package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.ble.BleConstants
import com.example.ble.BleGattManager
import com.example.data.AppPreferencesRepository
import com.example.data.ProvisionedDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Persistent foreground service keeping zero-touch BLE auto-reconnect alive
 * with a low-priority notification disguised to match the active app alias.
 */
class BleControlService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefsRepo: AppPreferencesRepository
    private lateinit var bleManager: BleGattManager
    private var currentTitle: String = "Calculator Service"
    private var currentBody: String = "Ready in background"

    override fun onCreate() {
        super.onCreate()
        prefsRepo = AppPreferencesRepository(this)
        bleManager = BleGattManager(
            context = this,
            onCommandReceived = { cmd ->
                CommandBus.emitCommand(cmd, source = "BLE")
            },
            onDeviceConnected = { name, mac, uuid ->
                scope.launch {
                    val prev = prefsRepo.getProvisionedDeviceSnapshot()
                    prefsRepo.saveProvisionedDevice(
                        ProvisionedDevice(
                            deviceName = name,
                            macAddress = mac,
                            serviceUuid = uuid,
                            lastChipType = prev.lastChipType,
                            lastConnectedMs = System.currentTimeMillis()
                        )
                    )
                    updateNotificationText("Connected")
                }
            }
        )
        createNotificationChannel()
        observeTelemetryForNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                bleManager.disconnect(byUser = true)
                CommandBus.updateTelemetry { it.copy(serviceRunning = false) }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RECONNECT -> {
                scope.launch { startWithSavedConfig() }
            }
            ACTION_SEND_LED_TEST -> {
                scope.launch {
                    bleManager.sendWritePayload(BleConstants.CMD_LED_TEST)
                }
            }
            else -> {
                promoteToForeground()
                CommandBus.updateTelemetry { it.copy(serviceRunning = true) }
                scope.launch { startWithSavedConfig() }
            }
        }
        return START_STICKY
    }

    private suspend fun startWithSavedConfig() {
        val alias = prefsRepo.getActiveAliasSnapshot()
        val titleOverride = prefsRepo.notifTitleFlow.first()
        val bodyOverride = prefsRepo.notifBodyFlow.first()
        currentTitle = titleOverride.ifBlank { alias.defaultNotifTitle }
        currentBody = bodyOverride.ifBlank { getString(R.string.notif_default_text_idle) }
        updateNotificationText(currentBody)

        val config = prefsRepo.getFirmwareConfigSnapshot()
        val autoReconnect = prefsRepo.getAutoReconnectSnapshot()
        bleManager.configureUuids(
            serviceUuid = config.serviceUuid,
            writeUuid = config.charWriteUuid,
            notifyUuid = config.charNotifyUuid
        )
        bleManager.setAutoReconnect(autoReconnect)
        bleManager.startZeroTouchScan()
    }

    private fun promoteToForeground() {
        val notification = buildNotification(currentTitle, currentBody)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun observeTelemetryForNotification() {
        scope.launch {
            CommandBus.bleTelemetry.collect { telemetry ->
                if (telemetry.serviceRunning) {
                    val statusText = when (telemetry.state) {
                        com.example.data.BleConnectionState.CONNECTED -> currentBody.ifBlank { "Active" }
                        com.example.data.BleConnectionState.SCANNING -> "Standing by"
                        com.example.data.BleConnectionState.CONNECTING -> "Syncing"
                        else -> currentBody.ifBlank { "Ready in background" }
                    }
                    updateNotificationText(statusText)
                }
            }
        }
    }

    private fun updateNotificationText(body: String) {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(NOTIFICATION_ID, buildNotification(currentTitle, body))
    }

    private fun buildNotification(title: String, body: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, getString(R.string.notif_channel_id))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                getString(R.string.notif_channel_id),
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            mgr.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        bleManager.disconnect(byUser = true)
        CommandBus.updateTelemetry { it.copy(serviceRunning = false) }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.example.action.BLE_START"
        const val ACTION_STOP = "com.example.action.BLE_STOP"
        const val ACTION_RECONNECT = "com.example.action.BLE_RECONNECT"
        const val ACTION_SEND_LED_TEST = "com.example.action.BLE_LED_TEST"
        private const val NOTIFICATION_ID = 4107

        fun start(context: Context) {
            val intent = Intent(context, BleControlService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun reconnect(context: Context) {
            val intent = Intent(context, BleControlService::class.java).apply { action = ACTION_RECONNECT }
            context.startService(intent)
        }

        fun sendLedTest(context: Context) {
            val intent = Intent(context, BleControlService::class.java).apply { action = ACTION_SEND_LED_TEST }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BleControlService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }
}
