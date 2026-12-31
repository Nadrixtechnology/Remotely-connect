package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ButtonMapping
import com.example.data.ConnectivityMode
import com.example.data.DisplayOption
import com.example.data.Esp32Board
import com.example.data.FirmwareConfig
import com.example.ui.theme.CyanSignal
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SurfaceHigh
import com.example.ui.theme.TerminalBg
import com.example.ui.theme.TerminalCodeText

private val wizardSteps = listOf("1. Board", "2. Pins", "3. Radio", "4. Web", "5. Code")

@Composable
fun BuilderWizardTab(
    config: FirmwareConfig,
    generatedCode: String,
    onSelectBoard: (Esp32Board) -> Unit,
    onUpdateConfig: ((FirmwareConfig) -> FirmwareConfig) -> Unit,
    onAddButton: () -> Unit,
    onRemoveButton: (String) -> Unit,
    onUpdateButton: (ButtonMapping) -> Unit,
    onRegenerateUuid: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    onExportSketch: () -> Unit,
    onGoToFlasher: () -> Unit,
    modifier: Modifier = Modifier
) {
    var currentStep by remember { mutableIntStateOf(0) }
    val clipboard = LocalClipboardManager.current

    Column(modifier = modifier.fillMaxSize()) {
        // Step Indicator Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            wizardSteps.forEachIndexed { index, title ->
                FilterChip(
                    selected = currentStep == index,
                    onClick = { currentStep = index },
                    label = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    modifier = Modifier.testTag("builder_step_$index")
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (currentStep) {
                0 -> {
                    item {
                        SectionHeader("Step 1 · Select Target Board", config.board.chipFamily)
                    }
                    items(Esp32Board.entries.size) { idx ->
                        val board = Esp32Board.entries[idx]
                        val selected = config.board == board
                        WorkbenchCard(
                            accentBorder = if (selected) CyanSignal else null,
                            modifier = Modifier.clickable { onSelectBoard(board) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.DeveloperBoard,
                                        null,
                                        tint = if (selected) CyanSignal else InkMuted,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(board.boardName, style = MaterialTheme.typography.titleMedium)
                                        Text(board.cpuDesc, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                                    }
                                }
                                if (selected) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = CyanSignal)
                                }
                            }
                            InfoKeyValueRow("Default LEDs", "Onboard GPIO ${board.defaultOnboardLedPin} · Ext GPIO ${board.defaultStatusLedPin}")
                            InfoKeyValueRow("Flash / USB", "${board.flashSizeMb} MB · ${board.usbBridgeHint}")
                        }
                    }
                    item {
                        WorkbenchCard {
                            OutlinedTextField(
                                value = config.deviceName,
                                onValueChange = { name -> onUpdateConfig { it.copy(deviceName = name) } },
                                label = { Text("Advertised BLE Device Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                1 -> {
                    item {
                        SectionHeader("Step 2 · Push Buttons & Display", "${config.buttons.size} Buttons")
                    }
                    item {
                        WorkbenchCard {
                            Text("Dual Status LED Pins", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PinSelector(
                                    label = "Onboard LED",
                                    selectedPin = config.onboardLedPin,
                                    options = listOf(2, 8, 13, 15, 21, 38, 48),
                                    onSelect = { p -> onUpdateConfig { it.copy(onboardLedPin = p) } },
                                    modifier = Modifier.weight(1f)
                                )
                                PinSelector(
                                    label = "External Status",
                                    selectedPin = config.statusLedPin,
                                    options = config.board.safeButtonGpios + listOf(4, 5, 16, 17),
                                    onSelect = { p -> onUpdateConfig { it.copy(statusLedPin = p) } },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    items(config.buttons.size) { i ->
                        val btn = config.buttons[i]
                        WorkbenchCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Button ${i + 1}", style = MaterialTheme.typography.titleSmall)
                                if (config.buttons.size > 1) {
                                    IconButton(onClick = { onRemoveButton(btn.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, "Remove button", tint = InkMuted)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = btn.label,
                                    onValueChange = { onUpdateButton(btn.copy(label = it)) },
                                    label = { Text("Label") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                PinSelector(
                                    label = "GPIO",
                                    selectedPin = btn.gpioPin,
                                    options = config.board.safeButtonGpios,
                                    onSelect = { pin -> onUpdateButton(btn.copy(gpioPin = pin)) },
                                    modifier = Modifier.width(104.dp)
                                )
                            }
                            OutlinedTextField(
                                value = btn.bleCommand,
                                onValueChange = { onUpdateButton(btn.copy(bleCommand = it.uppercase().replace(" ", "_"))) },
                                label = { Text("BLE Notify Command") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = onAddButton,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("builder_add_button")
                        ) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Push Button")
                        }
                    }
                    item {
                        WorkbenchCard {
                            Text("Optional Display", style = MaterialTheme.typography.titleSmall)
                            DisplayOption.entries.forEach { opt ->
                                val selected = config.display == opt
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onUpdateConfig { it.copy(display = opt) } },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) SurfaceHigh else TerminalBg,
                                    border = BorderStroke(1.dp, if (selected) CyanSignal else HairlineBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(opt.label, style = MaterialTheme.typography.titleSmall)
                                            Text(opt.subtitle, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                                        }
                                        if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = CyanSignal)
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    item {
                        SectionHeader("Step 3 · Connectivity & UUIDs", config.connectivity.label)
                    }
                    item {
                        WorkbenchCard {
                            ConnectivityMode.entries.forEach { mode ->
                                val selected = config.connectivity == mode
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onUpdateConfig { it.copy(connectivity = mode) } },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) SurfaceHigh else TerminalBg,
                                    border = BorderStroke(1.dp, if (selected) CyanSignal else HairlineBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(mode.label, style = MaterialTheme.typography.titleSmall)
                                            Text(mode.subtitle, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                                        }
                                        if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = CyanSignal)
                                    }
                                }
                            }
                        }
                    }
                    if (config.connectivity != ConnectivityMode.BLE_ONLY || config.enableWebServer) {
                        item {
                            WorkbenchCard {
                                Text("Wi-Fi Station Credentials", style = MaterialTheme.typography.titleSmall)
                                OutlinedTextField(
                                    value = config.wifiSsid,
                                    onValueChange = { s -> onUpdateConfig { it.copy(wifiSsid = s) } },
                                    label = { Text("Wi-Fi SSID") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = config.wifiPassword,
                                    onValueChange = { p -> onUpdateConfig { it.copy(wifiPassword = p) } },
                                    label = { Text("Wi-Fi Password") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    item {
                        WorkbenchCard {
                            Text("Unique BLE Service UUID", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = config.serviceUuid,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanSignal
                            )
                            OutlinedButton(
                                onClick = onRegenerateUuid,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Rotate Service UUID")
                            }
                        }
                    }
                }

                3 -> {
                    item {
                        SectionHeader("Step 4 · Embedded HTTP Web Server", if (config.enableWebServer) "ON" else "OFF")
                    }
                    item {
                        WorkbenchCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Enable Local Web Control UI", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Hosts a lightweight HTTP control page on port 80 (AP fallback if Wi-Fi unavailable).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkMuted
                                    )
                                }
                                Switch(
                                    checked = config.enableWebServer,
                                    onCheckedChange = { enabled -> onUpdateConfig { it.copy(enableWebServer = enabled) } },
                                    modifier = Modifier.testTag("builder_webserver_switch")
                                )
                            }
                            if (config.enableWebServer) {
                                InfoKeyValueRow("Control UI", "http://<esp32-ip>/", CyanSignal)
                                InfoKeyValueRow("Trigger Endpoint", "GET /cmd?c=BTN_HOME", EmeraldLive)
                                InfoKeyValueRow("Status JSON", "GET /status", InkPrimary)
                            }
                        }
                    }
                }

                4 -> {
                    item {
                        SectionHeader("Step 5 · Generated Arduino C++ (.ino)", "${generatedCode.lines().size} lines")
                    }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(generatedCode))
                                    onCopyFeedback("Arduino C++ sketch copied to clipboard.")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("builder_copy_code_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy")
                            }
                            OutlinedButton(
                                onClick = onExportSketch,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("builder_export_ino_button")
                            ) {
                                Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export .ino")
                            }
                        }
                    }
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(TerminalBg)
                                .horizontalScroll(rememberScrollState())
                                .padding(14.dp)
                        ) {
                            Text(
                                text = generatedCode,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = TerminalCodeText,
                                modifier = Modifier.testTag("builder_code_preview")
                            )
                        }
                    }
                    item {
                        Button(
                            onClick = onGoToFlasher,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("builder_open_flasher_button")
                        ) {
                            Icon(Icons.Rounded.Usb, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Proceed to USB OTG Flasher")
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(10.dp)) }
        }

        // Wizard Next/Back Footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { if (currentStep > 0) currentStep -= 1 },
                enabled = currentStep > 0,
                modifier = Modifier.weight(1f)
            ) {
                Text("Previous")
            }
            Button(
                onClick = {
                    if (currentStep < 4) currentStep += 1 else onGoToFlasher()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (currentStep < 4) "Next Step" else "Open Flasher")
            }
        }
    }
}

@Composable
private fun PinSelector(
    label: String,
    selectedPin: Int,
    options: List<Int>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
        ) {
            Text(
                text = "$label: $selectedPin",
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = InkPrimary
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.distinct().sorted().forEach { pin ->
                DropdownMenuItem(
                    text = { Text("GPIO $pin", fontFamily = JetBrainsMonoFontFamily) },
                    onClick = {
                        expanded = false
                        onSelect(pin)
                    }
                )
            }
        }
    }
}
