package com.example

import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CoverMode
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.calculator.CalculatorScreen
import com.example.ui.calculator.CustomWebCoverScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private val adminViewModel: AdminViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleUsbIntent(intent)

        setContent {
            MyApplicationTheme {
                val coverMode by adminViewModel.coverMode.collectAsStateWithLifecycle()
                val customHtml by adminViewModel.customHtml.collectAsStateWithLifecycle()
                var unlocked by rememberSaveable { mutableStateOf(false) }

                Crossfade(
                    targetState = unlocked,
                    animationSpec = tween(260),
                    label = "stealth_transition"
                ) { isAdmin ->
                    if (isAdmin) {
                        AdminDashboardScreen(
                            viewModel = adminViewModel,
                            onLockAndExit = { unlocked = false }
                        )
                    } else {
                        when (coverMode) {
                            CoverMode.CALCULATOR -> CalculatorScreen(
                                pinMatcher = { seq -> adminViewModel.matchesPin(seq) },
                                onSecretUnlock = { unlocked = true }
                            )
                            CoverMode.CUSTOM_WEB -> CustomWebCoverScreen(
                                htmlContent = customHtml,
                                pinMatcher = { seq -> adminViewModel.matchesPin(seq) },
                                onSecretUnlock = { unlocked = true }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            adminViewModel.refreshUsbDevices()
        }
    }
}
