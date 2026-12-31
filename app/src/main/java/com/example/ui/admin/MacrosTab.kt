package com.example.ui.admin

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ButtonMapping
import com.example.data.FirmwareConfig
import com.example.data.LaunchableApp
import com.example.data.MacroActionType
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CyanSignal
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun MacrosTab(
    config: FirmwareConfig,
    accessibilityActive: Boolean,
    launchableApps: List<LaunchableApp>,
    onUpdateButton: (ButtonMapping) -> Unit,
    onSimulateCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            WorkbenchCard(accentBorder = if (accessibilityActive) EmeraldLive.copy(alpha = 0.5f) else AmberWarn) {
                SectionHeader(
                    title = "Home-First Priority Sequence",
                    badge = if (accessibilityActive) "READY" else "OFF",
                    badgeColor = if (accessibilityActive) EmeraldLive else AmberWarn
                )
                Text(
                    "When any button command arrives over BLE Notify, RemoteControlAccessibilityService executes GLOBAL_ACTION_HOME first, waits the configured delay, and then triggers the mapped follow-up action.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkPrimary
                )
                if (!accessibilityActive) {
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.AccessibilityNew, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Enable Accessibility Service")
                    }
                }
            }
        }

        items(config.buttons, key = { it.id }) { btn ->
            MacroMappingCard(
                button = btn,
                launchableApps = launchableApps,
                onUpdate = onUpdateButton,
                onTest = { onSimulateCommand(btn.bleCommand) }
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun MacroMappingCard(
    button: ButtonMapping,
    launchableApps: List<LaunchableApp>,
    onUpdate: (ButtonMapping) -> Unit,
    onTest: () -> Unit
) {
    var actionMenuExpanded by remember { mutableStateOf(false) }
    var appMenuExpanded by remember { mutableStateOf(false) }

    WorkbenchCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(button.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${button.bleCommand} · GPIO ${button.gpioPin}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanSignal
                )
            }
            StatusPill(button.macroAction.shortLabel, EmeraldLive)
        }

        // Follow-up action dropdown
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { actionMenuExpanded = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Action: ${button.macroAction.label}")
            }
            DropdownMenu(
                expanded = actionMenuExpanded,
                onDismissRequest = { actionMenuExpanded = false }
            ) {
                MacroActionType.entries.forEach { type ->
                    DropdownMenuItem(
                        text = { Text(type.label) },
                        onClick = {
                            actionMenuExpanded = false
                            onUpdate(button.copy(macroAction = type))
                        }
                    )
                }
            }
        }

        // Delay Slider
        if (button.macroAction != MacroActionType.HOME_ONLY) {
            Column {
                InfoKeyValueRow("Post-Home Delay", "${button.delayMs} ms", CyanSignal)
                Slider(
                    value = button.delayMs.toFloat(),
                    onValueChange = { value ->
                        val snapped = ((value / 50f).toInt() * 50).coerceIn(100, 1500)
                        onUpdate(button.copy(delayMs = snapped))
                    },
                    valueRange = 100f..1500f
                )
            }
        }

        // Target app picker for Launch App macro
        if (button.macroAction == MacroActionType.HOME_THEN_LAUNCH_APP) {
            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { appMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Apps, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    val selectedLabel = launchableApps.firstOrNull { it.packageName == button.targetPackage }?.label
                        ?: button.targetPackage.ifBlank { "Select Target App" }
                    Text(selectedLabel)
                }
                DropdownMenu(
                    expanded = appMenuExpanded,
                    onDismissRequest = { appMenuExpanded = false }
                ) {
                    if (launchableApps.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No launchable apps found") },
                            onClick = { appMenuExpanded = false }
                        )
                    } else {
                        launchableApps.forEach { app ->
                            DropdownMenuItem(
                                text = { Text("${app.label} (${app.packageName})") },
                                onClick = {
                                    appMenuExpanded = false
                                    onUpdate(button.copy(targetPackage = app.packageName))
                                }
                            )
                        }
                    }
                }
            }
        }

        // Custom gesture coordinates
        if (button.macroAction == MacroActionType.HOME_THEN_GESTURE_SWIPE_UP ||
            button.macroAction == MacroActionType.HOME_THEN_GESTURE_TAP
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = button.gestureX.toInt().toString(),
                    onValueChange = { raw ->
                        raw.toFloatOrNull()?.let { onUpdate(button.copy(gestureX = it)) }
                    },
                    label = { Text("X (px)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = button.gestureY.toInt().toString(),
                    onValueChange = { raw ->
                        raw.toFloatOrNull()?.let { onUpdate(button.copy(gestureY = it)) }
                    },
                    label = { Text("Y (px)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Button(
            onClick = onTest,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("macro_test_${button.bleCommand.lowercase()}")
        ) {
            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Test ${button.bleCommand} Macro")
        }
    }
}
