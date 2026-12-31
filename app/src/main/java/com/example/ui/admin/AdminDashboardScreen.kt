package com.example.ui.admin

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.CyanSignal
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceLow

private data class AdminNavItem(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val adminNavItems = listOf(
    AdminNavItem("Status", Icons.Rounded.Sensors, Icons.Outlined.Sensors),
    AdminNavItem("Builder", Icons.Rounded.DeveloperBoard, Icons.Outlined.DeveloperBoard),
    AdminNavItem("Flasher", Icons.Rounded.Memory, Icons.Outlined.Memory),
    AdminNavItem("Macros", Icons.Rounded.Bolt, Icons.Outlined.Bolt),
    AdminNavItem("Stealth", Icons.Rounded.Shield, Icons.Outlined.Shield)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    viewModel: AdminViewModel,
    onLockAndExit: () -> Unit
) {
    BackHandler { onLockAndExit() }

    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    val telemetry by viewModel.bleTelemetry.collectAsStateWithLifecycle()
    val accessibilityActive by viewModel.accessibilityActive.collectAsStateWithLifecycle()
    val activeAlias by viewModel.activeAlias.collectAsStateWithLifecycle()
    val coverMode by viewModel.coverMode.collectAsStateWithLifecycle()
    val customHtml by viewModel.customHtml.collectAsStateWithLifecycle()
    val config by viewModel.firmwareConfig.collectAsStateWithLifecycle()
    val provisioned by viewModel.provisionedDevice.collectAsStateWithLifecycle()
    val events by viewModel.commandEvents.collectAsStateWithLifecycle()
    val usbDevices by viewModel.usbDevices.collectAsStateWithLifecycle()
    val flashState by viewModel.flashState.collectAsStateWithLifecycle()
    val selectedFirmwareName by viewModel.selectedFirmwareName.collectAsStateWithLifecycle()
    val selectedFirmwareBytes by viewModel.selectedFirmwareBytes.collectAsStateWithLifecycle()
    val eraseBeforeFlash by viewModel.eraseBeforeFlash.collectAsStateWithLifecycle()
    val launchableApps by viewModel.launchableApps.collectAsStateWithLifecycle()
    val autoReconnect by viewModel.autoReconnect.collectAsStateWithLifecycle()
    val bootAutoStart by viewModel.bootAutoStart.collectAsStateWithLifecycle()
    val notifTitle by viewModel.notifTitle.collectAsStateWithLifecycle()
    val notifBody by viewModel.notifBody.collectAsStateWithLifecycle()
    val pinDigitsPreview by viewModel.pinDigitsPreview.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    var hasBlePermissions by remember {
        mutableStateOf(
            requiredPermissions.all { perm ->
                perm == Manifest.permission.POST_NOTIFICATIONS ||
                    ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasBlePermissions = requiredPermissions.all { perm ->
            perm == Manifest.permission.POST_NOTIFICATIONS || grants[perm] == true ||
                ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
        if (hasBlePermissions) {
            viewModel.showToast("Permissions granted. Ready for zero-touch BLE link.")
        }
    }

    LaunchedEffect(toastMessage) {
        toastMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearToast()
        }
    }

    val generatedCode = remember(config) { viewModel.generateSketchCode(config) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Control Workbench",
                            style = MaterialTheme.typography.titleLarge,
                            color = InkPrimary
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = onLockAndExit,
                            modifier = Modifier.testTag("topbar_lock_button")
                        ) {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = "Lock & Return to Cover",
                                tint = CyanSignal,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = SurfaceLow,
                        titleContentColor = InkPrimary
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = SurfaceLow,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        adminNavItems.forEachIndexed { idx, item ->
                            val selected = selectedTab == idx
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = idx },
                                icon = {
                                    Icon(
                                        if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag("admin_nav_${item.label.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = SurfaceLow,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        adminNavItems.forEachIndexed { idx, item ->
                            val selected = selectedTab == idx
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = idx },
                                icon = {
                                    Icon(
                                        if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) }
                            )
                        }
                    }
                }

                val contentModifier = Modifier
                    .weight(1f)
                    .widthIn(max = 820.dp)

                when (selectedTab) {
                    0 -> OverviewTab(
                        telemetry = telemetry,
                        accessibilityActive = accessibilityActive,
                        activeAlias = activeAlias,
                        config = config,
                        provisioned = provisioned,
                        events = events,
                        hasBlePermissions = hasBlePermissions,
                        onRequestPermissions = { permLauncher.launch(requiredPermissions.toTypedArray()) },
                        onStartService = { viewModel.startBleService() },
                        onStopService = { viewModel.stopBleService() },
                        onReconnect = { viewModel.reconnectBle() },
                        onSendLedTest = { viewModel.sendLedTest() },
                        onTestHomeMacro = { viewModel.simulateRemoteCommand("BTN_HOME") },
                        onClearEvents = { viewModel.clearCommandLog() },
                        modifier = contentModifier
                    )
                    1 -> BuilderWizardTab(
                        config = config,
                        generatedCode = generatedCode,
                        onSelectBoard = { viewModel.selectBoard(it) },
                        onUpdateConfig = { viewModel.updateConfig(it) },
                        onAddButton = { viewModel.addButton() },
                        onRemoveButton = { viewModel.removeButton(it) },
                        onUpdateButton = { viewModel.updateButton(it) },
                        onRegenerateUuid = { viewModel.regenerateServiceUuid() },
                        onCopyFeedback = { viewModel.showToast(it) },
                        onExportSketch = {
                            viewModel.exportSketchIntent(config)?.let { shareIntent ->
                                context.startActivity(Intent.createChooser(shareIntent, "Export esp32_remote.ino"))
                            }
                        },
                        onGoToFlasher = { selectedTab = 2 },
                        modifier = contentModifier
                    )
                    2 -> FlasherTab(
                        config = config,
                        usbDevices = usbDevices,
                        flashState = flashState,
                        selectedFirmwareName = selectedFirmwareName,
                        selectedFirmwareSize = selectedFirmwareBytes?.size ?: 0,
                        eraseBeforeFlash = eraseBeforeFlash,
                        provisioned = provisioned,
                        onRefreshUsb = { viewModel.refreshUsbDevices() },
                        onRequestUsbPermission = { viewModel.requestUsbPermission(it) },
                        onSetEraseBeforeFlash = { viewModel.setEraseBeforeFlash(it) },
                        onUpdateBaudRate = { baud -> viewModel.updateConfig { it.copy(baudRate = baud) } },
                        onUpdateFlashFreq = { freq -> viewModel.updateConfig { it.copy(flashFreqMhz = freq) } },
                        onFirmwarePicked = { uri, name -> viewModel.loadFirmwareBinary(uri, name) },
                        onEraseFlash = { viewModel.eraseConnectedEsp32(it) },
                        onFlashFirmware = { viewModel.flashConnectedEsp32(it) },
                        onClearLogs = { viewModel.clearFlashLogs() },
                        modifier = contentModifier
                    )
                    3 -> MacrosTab(
                        config = config,
                        accessibilityActive = accessibilityActive,
                        launchableApps = launchableApps,
                        onUpdateButton = { viewModel.updateButton(it) },
                        onSimulateCommand = { viewModel.simulateRemoteCommand(it) },
                        modifier = contentModifier
                    )
                    4 -> StealthSettingsTab(
                        activeAlias = activeAlias,
                        coverMode = coverMode,
                        customHtml = customHtml,
                        pinDigitsPreview = pinDigitsPreview,
                        autoReconnect = autoReconnect,
                        bootAutoStart = bootAutoStart,
                        notifTitle = notifTitle,
                        notifBody = notifBody,
                        onSwitchAlias = { viewModel.switchAppAlias(it) },
                        onSetCoverMode = { viewModel.setCoverMode(it) },
                        onSaveCustomHtml = { viewModel.saveCustomHtml(it) },
                        onUpdatePin = { viewModel.updateSecretPin(it) },
                        onUpdateNotification = { t, b -> viewModel.updateStealthNotification(t, b) },
                        onSetAutoReconnect = { viewModel.setAutoReconnect(it) },
                        onSetBootAutoStart = { viewModel.setBootAutoStart(it) },
                        onLockAndExit = onLockAndExit,
                        modifier = contentModifier
                    )
                }
            }
        }
    }
}
