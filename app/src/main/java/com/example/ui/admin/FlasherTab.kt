package com.example.ui.admin

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.UsbOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FirmwareConfig
import com.example.data.FlashStage
import com.example.data.ProvisionedDevice
import com.example.data.UsbChipInfo
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanSignal
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TerminalAmber
import com.example.ui.theme.TerminalBg
import com.example.ui.theme.TerminalGreen
import com.example.ui.theme.TerminalRed
import com.example.usb.FlashState

@Composable
fun FlasherTab(
    config: FirmwareConfig,
    usbDevices: List<UsbChipInfo>,
    flashState: FlashState,
    selectedFirmwareName: String?,
    selectedFirmwareSize: Int,
    eraseBeforeFlash: Boolean,
    provisioned: ProvisionedDevice,
    onRefreshUsb: () -> Unit,
    onRequestUsbPermission: (UsbChipInfo) -> Unit,
    onSetEraseBeforeFlash: (Boolean) -> Unit,
    onUpdateBaudRate: (Int) -> Unit,
    onUpdateFlashFreq: (Int) -> Unit,
    onFirmwarePicked: (android.net.Uri, String?) -> Unit,
    onEraseFlash: (UsbChipInfo) -> Unit,
    onFlashFirmware: (UsbChipInfo) -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var name: String? = null
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = cursor.getString(idx)
                }
            }
            onFirmwarePicked(uri, name)
        }
    }

    val isBusy = flashState.stage in listOf(
        FlashStage.CONNECTING_BOOTLOADER,
        FlashStage.SYNCING,
        FlashStage.DETECTING_CHIP,
        FlashStage.ERASING,
        FlashStage.FLASHING,
        FlashStage.VERIFYING
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Connected USB OTG Devices
        item {
            WorkbenchCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("USB OTG SERIAL BRIDGE", style = MaterialTheme.typography.labelMedium, color = InkMuted)
                    IconButton(
                        onClick = onRefreshUsb,
                        modifier = Modifier.testTag("usb_refresh_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, "Refresh USB devices", tint = CyanSignal, modifier = Modifier.size(20.dp))
                    }
                }

                if (usbDevices.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.UsbOff, null, tint = InkMuted, modifier = Modifier.size(28.dp))
                        Column {
                            Text("No ESP32 USB bridge detected", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Connect a CP2102, CH340/CH9102, FTDI, or ESP32-S3/C3 native USB board via OTG cable, then tap refresh.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                    }
                } else {
                    usbDevices.forEach { chip ->
                        WorkbenchCard(accentBorder = if (chip.hasPermission) EmeraldLive.copy(alpha = 0.5f) else AmberWarn) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.Usb, null, tint = if (chip.hasPermission) EmeraldLive else AmberWarn)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(chip.productLabel, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${chip.driverType.label} · VID:0x${chip.vendorId.toString(16).uppercase()} PID:0x${chip.productId.toString(16).uppercase()}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkMuted
                                    )
                                }
                                StatusPill(
                                    text = if (chip.hasPermission) "READY" else "LOCKED",
                                    color = if (chip.hasPermission) EmeraldLive else AmberWarn
                                )
                            }
                            if (!chip.hasPermission) {
                                Button(
                                    onClick = { onRequestUsbPermission(chip) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Grant USB Permission")
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onEraseFlash(chip) },
                                        enabled = !isBusy,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("usb_erase_button")
                                    ) {
                                        Icon(Icons.Rounded.CleaningServices, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Erase")
                                    }
                                    Button(
                                        onClick = { onFlashFirmware(chip) },
                                        enabled = !isBusy && selectedFirmwareSize > 0,
                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldLive, contentColor = ObsidianBg),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("usb_flash_button")
                                    ) {
                                        Icon(Icons.Rounded.Memory, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Flash")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Flash Parameters & Binary Selector
        item {
            WorkbenchCard {
                SectionHeader("Firmware Binary & Settings")
                OutlinedButton(
                    onClick = { filePicker.launch(arrayOf("*/*")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pick_firmware_bin_button")
                ) {
                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (selectedFirmwareName != null) "$selectedFirmwareName ($selectedFirmwareSize B)"
                        else "Select Compiled .bin Firmware"
                    )
                }

                Text("Baud Rate", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(115200, 921600).forEach { baud ->
                        FilterChip(
                            selected = config.baudRate == baud,
                            onClick = { onUpdateBaudRate(baud) },
                            label = { Text("$baud", fontFamily = JetBrainsMonoFontFamily) }
                        )
                    }
                }

                Text("Flash Frequency", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(40, 80).forEach { freq ->
                        FilterChip(
                            selected = config.flashFreqMhz == freq,
                            onClick = { onUpdateFlashFreq(freq) },
                            label = { Text("${freq}MHz", fontFamily = JetBrainsMonoFontFamily) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Full erase_flash before writing", style = MaterialTheme.typography.titleSmall)
                        Text("Recommended when replacing existing ESP32 firmware", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    Switch(
                        checked = eraseBeforeFlash,
                        onCheckedChange = onSetEraseBeforeFlash
                    )
                }
            }
        }

        // Real-Time Progress & Terminal Output
        item {
            WorkbenchCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = flashState.stage.label.uppercase(),
                        color = when (flashState.stage) {
                            FlashStage.DONE -> EmeraldLive
                            FlashStage.ERROR -> CoralAlert
                            FlashStage.IDLE -> InkMuted
                            else -> CyanSignal
                        }
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${(flashState.progress * 100).toInt()}%",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanSignal
                        )
                        IconButton(onClick = onClearLogs) {
                            Icon(Icons.Rounded.DeleteOutline, "Clear terminal", tint = InkMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { flashState.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = when (flashState.stage) {
                        FlashStage.DONE -> EmeraldLive
                        FlashStage.ERROR -> CoralAlert
                        else -> CyanSignal
                    },
                    trackColor = TerminalBg
                )

                if (flashState.detectedChip.isNotBlank()) {
                    InfoKeyValueRow("Detected Chip", flashState.detectedChip, EmeraldLive)
                }
                InfoKeyValueRow("Saved BLE UUID", provisioned.serviceUuid.take(22) + "…", CyanSignal)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 260.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(TerminalBg)
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (flashState.logs.isEmpty()) {
                        Text(
                            "$ Ready for SLIP bootloader connection.\n$ Select .bin or plug in ESP32 via USB OTG.",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = InkMuted
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            flashState.logs.forEach { line ->
                                val lineColor = when {
                                    line.contains("ERROR", ignoreCase = true) -> TerminalRed
                                    line.contains("Warning", ignoreCase = true) -> TerminalAmber
                                    line.contains("complete", ignoreCase = true) ||
                                        line.contains("detected", ignoreCase = true) ||
                                        line.contains("established", ignoreCase = true) -> TerminalGreen
                                    else -> InkPrimary
                                }
                                Text(
                                    text = line,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = lineColor
                                )
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}
