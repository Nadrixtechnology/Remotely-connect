package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AppAlias
import com.example.data.AppPreferencesRepository
import com.example.data.CoverMode
import com.example.ui.theme.CyanSignal
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.InkMuted
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SurfaceHigh
import com.example.ui.theme.SurfaceMid
import com.example.ui.theme.TerminalBg

@Composable
fun StealthSettingsTab(
    activeAlias: AppAlias,
    coverMode: CoverMode,
    customHtml: String,
    pinDigitsPreview: String,
    autoReconnect: Boolean,
    bootAutoStart: Boolean,
    notifTitle: String,
    notifBody: String,
    onSwitchAlias: (AppAlias) -> Unit,
    onSetCoverMode: (CoverMode) -> Unit,
    onSaveCustomHtml: (String) -> Unit,
    onUpdatePin: (String) -> Boolean,
    onUpdateNotification: (String, String) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetBootAutoStart: (Boolean) -> Unit,
    onLockAndExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingAlias by remember { mutableStateOf<AppAlias?>(null) }
    var htmlDraft by remember { mutableStateOf(customHtml) }
    var pinDraft by remember { mutableStateOf("") }
    var notifTitleDraft by remember { mutableStateOf(notifTitle) }
    var notifBodyDraft by remember { mutableStateOf(notifBody) }

    LaunchedEffect(customHtml) { htmlDraft = customHtml }
    LaunchedEffect(notifTitle) { notifTitleDraft = notifTitle }
    LaunchedEffect(notifBody) { notifBodyDraft = notifBody }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Dynamic Launcher Alias Switcher
        item {
            WorkbenchCard {
                SectionHeader("Dynamic App Identity", activeAlias.displayName)
                Text(
                    "Switches the enabled Android <activity-alias> at runtime so the home screen name and icon update seamlessly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppAlias.entries.forEach { alias ->
                        val selected = activeAlias == alias
                        val iconRes = when (alias) {
                            AppAlias.CALCULATOR -> R.drawable.ic_calc_foreground_1798524857700
                            AppAlias.NOTES -> R.drawable.ic_alias_notes_fg
                            AppAlias.CALENDAR -> R.drawable.ic_alias_calendar_fg
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { if (!selected) pendingAlias = alias }
                                .testTag("alias_card_${alias.name.lowercase()}"),
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) SurfaceHigh else TerminalBg,
                            border = BorderStroke(1.dp, if (selected) CyanSignal else HairlineBorder)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val iconBg = when (alias) {
                                    AppAlias.CALCULATOR -> Color(0xFF141C1F)
                                    AppAlias.NOTES -> Color(0xFF102A2E)
                                    AppAlias.CALENDAR -> Color(0xFF1E1B33)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(iconBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(iconRes),
                                        contentDescription = alias.displayName,
                                        modifier = Modifier.size(if (alias == AppAlias.CALCULATOR) 44.dp else 48.dp)
                                    )
                                }
                                Text(alias.displayName, style = MaterialTheme.typography.labelLarge)
                                if (selected) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = CyanSignal, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Cover UI Mode & Custom HTML/CSS/JS Editor
        item {
            WorkbenchCard {
                SectionHeader("Disguised Cover UI", coverMode.label)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CoverMode.entries.forEach { mode ->
                        FilterChip(
                            selected = coverMode == mode,
                            onClick = { onSetCoverMode(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("cover_mode_${mode.name.lowercase()}")
                        )
                    }
                }
                if (coverMode == CoverMode.CUSTOM_WEB) {
                    Text(
                        "Rendered in a sandboxed offline WebView (local file access blocked). Tap the top-right corner 5 times to open the passcode dialog.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                    OutlinedTextField(
                        value = htmlDraft,
                        onValueChange = { htmlDraft = it },
                        label = { Text("Custom HTML / CSS / JS") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp
                        ),
                        minLines = 6,
                        maxLines = 12,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_html_editor")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { htmlDraft = AppPreferencesRepository.DEFAULT_CUSTOM_HTML },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Template")
                        }
                        Button(
                            onClick = { onSaveCustomHtml(htmlDraft) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_custom_html_button")
                        ) {
                            Icon(Icons.Rounded.Save, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save UI")
                        }
                    }
                }
            }
        }

        // Secret Passcode (EncryptedSharedPreferences)
        item {
            WorkbenchCard {
                SectionHeader("Secret Unlock Passcode", "ENCRYPTED")
                InfoKeyValueRow("Current sequence", "${pinDigitsPreview}=", CyanSignal)
                OutlinedTextField(
                    value = pinDraft,
                    onValueChange = { input -> pinDraft = input.filter { it.isDigit() }.take(12) },
                    label = { Text("New 4–12 digit PIN (followed by =)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_pin_input")
                )
                Button(
                    onClick = {
                        if (onUpdatePin(pinDraft)) {
                            pinDraft = ""
                        }
                    },
                    enabled = pinDraft.length >= 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_pin_button")
                ) {
                    Text("Update Encrypted PIN")
                }
            }
        }

        // Stealth Foreground Notification & Background Automation
        item {
            WorkbenchCard {
                SectionHeader("Stealth Background Service")
                OutlinedTextField(
                    value = notifTitleDraft,
                    onValueChange = { notifTitleDraft = it },
                    label = { Text("Notification Title (blank = match alias)") },
                    placeholder = { Text(activeAlias.defaultNotifTitle) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notifBodyDraft,
                    onValueChange = { notifBodyDraft = it },
                    label = { Text("Notification Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { onUpdateNotification(notifTitleDraft, notifBodyDraft) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Apply Notification Identity")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Zero-Touch Auto-Reconnect", style = MaterialTheme.typography.titleSmall)
                        Text("Automatically reconnect when ESP32 powers on", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    Switch(checked = autoReconnect, onCheckedChange = onSetAutoReconnect)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Start Service on Device Boot", style = MaterialTheme.typography.titleSmall)
                        Text("Resume BLE standby silently after reboot", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    Switch(checked = bootAutoStart, onCheckedChange = onSetBootAutoStart)
                }
            }
        }

        item {
            Button(
                onClick = onLockAndExit,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stealth_lock_exit_button")
            ) {
                Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Lock & Return to Disguised Cover")
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    pendingAlias?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingAlias = null },
            containerColor = SurfaceMid,
            title = { Text("Switch Launcher Identity?") },
            text = {
                Text(
                    "Change home screen name and icon to '${target.displayName}'. Some Android launchers take a few seconds to refresh the icon."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSwitchAlias(target)
                        pendingAlias = null
                    }
                ) {
                    Text("Switch")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAlias = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
