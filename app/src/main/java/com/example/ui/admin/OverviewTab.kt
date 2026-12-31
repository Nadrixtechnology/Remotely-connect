package com.example.ui.admin

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppAlias
import com.example.data.BleConnectionState
import com.example.data.FirmwareConfig
import com.example.data.ProvisionedDevice
import com.example.data.RemoteCommandEvent
import com.example.service.BleTelemetry
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSignal
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SubtleDivider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OverviewTab(
    telemetry: BleTelemetry,
    accessibilityActive: Boolean,
    activeAlias: AppAlias,
    config: FirmwareConfig,
    provisioned: ProvisionedDevice,
    events: List<RemoteCommandEvent>,
    hasBlePermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onReconnect: () -> Unit,
    onSendLedTest: () -> Unit,
    onTestHomeMacro: () -> Unit,
    onClearEvents: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    val bleAccent = when (telemetry.state) {
        BleConnectionState.CONNECTED -> EmeraldLive
        BleConnectionState.SCANNING, BleConnectionState.CONNECTING -> CyanSignal
        BleConnectionState.BLUETOOTH_OFF, BleConnectionState.MISSING_PERMISSION -> AmberWarn
        BleConnectionState.DISCONNECTED -> InkMuted
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!hasBlePermissions) {
            item {
                WorkbenchCard(accentBorder = AmberWarn) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Security, null, tint = AmberWarn, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Runtime Permissions Needed",
                            style = MaterialTheme.typography.titleSmall,
                            color = AmberWarn
                        )
                    }
                    Text(
                        "Grant Bluetooth Scan/Connect and Notification permissions to enable zero-touch BLE stealth auto-reconnect.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkPrimary
                    )
                    Button(
                        onClick = onRequestPermissions,
                        colors = ButtonDefaults.buttonColors(containerColor = AmberWarn, contentColor = ObsidianBg),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("grant_ble_permissions_button")
                    ) {
                        Text("Grant Permissions")
                    }
                }
            }
        }

        // BLE Stealth Connection & Dual-LED Mirror
        item {
            WorkbenchCard(accentBorder = if (telemetry.state == BleConnectionState.CONNECTED) EmeraldLive.copy(alpha = 0.6f) else null) {
                SectionHeader(
                    title = "Stealth BLE Link",
                    badge = telemetry.state.label.uppercase(),
                    badgeColor = bleAccent
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (telemetry.state == BleConnectionState.SCANNING) Icons.Rounded.BluetoothSearching else Icons.Rounded.Bluetooth,
                        contentDescription = null,
                        tint = bleAccent,
                        modifier = Modifier.size(30.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = telemetry.deviceName.ifBlank { provisioned.deviceName.ifBlank { config.deviceName } },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "UUID ${config.serviceUuid.take(18)}…",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                    if (telemetry.state == BleConnectionState.CONNECTED) {
                        StatusPill("${telemetry.rssi} dBm", EmeraldLive)
                    }
                }

                DualLedMirrorIndicator(
                    solidOn = telemetry.ledSolidOn,
                    isAdvertising = telemetry.state == BleConnectionState.SCANNING || telemetry.state == BleConnectionState.DISCONNECTED,
                    onboardPin = config.onboardLedPin,
                    statusPin = config.statusLedPin
                )

                InfoKeyValueRow("Transport Mode", "TRANSPORT_LE (No BT status icon)", CyanSignal)
                InfoKeyValueRow("Active Alias", activeAlias.displayName, InkPrimary)
                InfoKeyValueRow("Last Packet", telemetry.lastPacket.ifBlank { "—" }, InkPrimary)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!telemetry.serviceRunning) {
                        Button(
                            onClick = onStartService,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ble_start_service_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start Service")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onStopService,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ble_stop_service_button")
                        ) {
                            Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop")
                        }
                        Button(
                            onClick = onReconnect,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ble_reconnect_button")
                        ) {
                            Text("Rescan")
                        }
                    }
                }
                if (telemetry.state == BleConnectionState.CONNECTED) {
                    OutlinedButton(
                        onClick = onSendLedTest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ble_led_test_button")
                    ) {
                        Icon(Icons.Rounded.Lightbulb, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pulse Dual-LED Test")
                    }
                }
            }
        }

        // Priority Accessibility Engine Card
        item {
            WorkbenchCard(accentBorder = if (accessibilityActive) EmeraldLive.copy(alpha = 0.5f) else AmberWarn.copy(alpha = 0.5f)) {
                SectionHeader(
                    title = "Priority Action Engine",
                    badge = if (accessibilityActive) "ACTIVE" else "DISABLED",
                    badgeColor = if (accessibilityActive) EmeraldLive else CoralAlert
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.AccessibilityNew,
                        contentDescription = null,
                        tint = if (accessibilityActive) EmeraldLive else AmberWarn,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = if (accessibilityActive) {
                            "RemoteControlAccessibilityService is ready to intercept BTN_HOME and run Home-first macros with top system priority."
                        } else {
                            "Enable 'Utility Shortcut Service' in Android Accessibility Settings to execute Home-first macros across any foreground app."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = InkPrimary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_accessibility_settings_button")
                    ) {
                        Text("Settings")
                    }
                    Button(
                        onClick = onTestHomeMacro,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("simulate_btn_home_button")
                    ) {
                        Icon(Icons.Rounded.FlashOn, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test BTN_HOME")
                    }
                }
            }
        }

        // Event Log
        item {
            WorkbenchCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "REMOTE COMMAND LOG",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkMuted
                    )
                    if (events.isNotEmpty()) {
                        IconButton(onClick = onClearEvents) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Clear log",
                                tint = InkMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (events.isEmpty()) {
                    Text(
                        "No remote events received yet. Trigger a hardware button or tap Test BTN_HOME.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                } else {
                    events.take(12).forEachIndexed { idx, event ->
                        if (idx > 0) HorizontalDivider(color = SubtleDivider)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${event.command}  •  ${event.source}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyanSignal
                                )
                                Text(
                                    text = event.executedSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkPrimary
                                )
                            }
                            Text(
                                text = timeFmt.format(Date(event.timestampMs)),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}
