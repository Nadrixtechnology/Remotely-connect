package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import com.example.data.AppPreferencesRepository
import com.example.data.ButtonMapping
import com.example.data.MacroActionType
import com.example.data.RemoteCommandEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Top-priority system execution engine driven by BLE remote button notifications.
 * Enforces Home-first macro sequencing:
 *   1. Executes GLOBAL_ACTION_HOME immediately regardless of foreground app.
 *   2. Waits configured delay (e.g., 300ms).
 *   3. Executes mapped follow-up action (Back, Recents, Lock Screen, Notifications,
 *      Launch Target App, or Custom Gesture).
 */
class RemoteControlAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var prefsRepo: AppPreferencesRepository

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefsRepo = AppPreferencesRepository(this)
        CommandBus.setAccessibilityActive(true)

        scope.launch {
            CommandBus.incomingCommands.collect { (command, source) ->
                handleIncomingCommand(command, source)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Event window inspection intentionally disabled for privacy and minimal overhead.
    }

    override fun onInterrupt() {
        // No continuous speech/feedback streams to cancel.
    }

    private suspend fun handleIncomingCommand(command: String, source: String) {
        val config = prefsRepo.getFirmwareConfigSnapshot()
        val mapping = config.buttons.firstOrNull {
            it.bleCommand.equals(command, ignoreCase = true)
        } ?: if (command.equals("BTN_HOME", ignoreCase = true)) {
            ButtonMapping(
                id = "default_home",
                gpioPin = 13,
                label = "Priority Home",
                bleCommand = "BTN_HOME",
                macroAction = MacroActionType.HOME_ONLY,
                delayMs = 300
            )
        } else {
            CommandBus.recordEvent(
                RemoteCommandEvent(
                    command = command,
                    timestampMs = System.currentTimeMillis(),
                    executedSummary = "Unmapped command received",
                    source = source,
                    accessibilityActive = true
                )
            )
            return
        }

        // Step 1: Always force device to Android Home Screen first
        val homeOk = performGlobalAction(GLOBAL_ACTION_HOME)
        var summary = if (homeOk) "GLOBAL_ACTION_HOME" else "HOME failed"

        // Step 2: Configurable delay before follow-up priority action
        if (mapping.macroAction != MacroActionType.HOME_ONLY) {
            delay(mapping.delayMs.toLong().coerceIn(50L, 3000L))
            val followUp = executeFollowUp(mapping)
            summary = "HOME -> ${mapping.delayMs}ms -> $followUp"
        }

        CommandBus.recordEvent(
            RemoteCommandEvent(
                command = command,
                timestampMs = System.currentTimeMillis(),
                executedSummary = summary,
                source = source,
                accessibilityActive = true
            )
        )
    }

    private fun executeFollowUp(mapping: ButtonMapping): String {
        return when (mapping.macroAction) {
            MacroActionType.HOME_ONLY -> "Done"
            MacroActionType.HOME_THEN_BACK -> {
                if (performGlobalAction(GLOBAL_ACTION_BACK)) "GLOBAL_ACTION_BACK" else "BACK failed"
            }
            MacroActionType.HOME_THEN_RECENTS -> {
                if (performGlobalAction(GLOBAL_ACTION_RECENTS)) "GLOBAL_ACTION_RECENTS" else "RECENTS failed"
            }
            MacroActionType.HOME_THEN_NOTIFICATIONS -> {
                if (performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)) "GLOBAL_ACTION_NOTIFICATIONS" else "NOTIFICATIONS failed"
            }
            MacroActionType.HOME_THEN_LOCK_SCREEN -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    if (performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)) "GLOBAL_ACTION_LOCK_SCREEN" else "LOCK failed"
                } else {
                    "LOCK requires API 28+"
                }
            }
            MacroActionType.HOME_THEN_LAUNCH_APP -> {
                val pkg = mapping.targetPackage.trim()
                if (pkg.isEmpty()) {
                    "No target package configured"
                } else {
                    val launchIntent = packageManager.getLaunchIntentForPackage(pkg)?.apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    }
                    if (launchIntent != null) {
                        startActivity(launchIntent)
                        "Launched $pkg"
                    } else {
                        "Package not found: $pkg"
                    }
                }
            }
            MacroActionType.HOME_THEN_GESTURE_SWIPE_UP -> {
                val x = mapping.gestureX.coerceAtLeast(10f)
                val startY = mapping.gestureY.coerceAtLeast(300f)
                val path = Path().apply {
                    moveTo(x, startY)
                    lineTo(x, (startY - 600f).coerceAtLeast(50f))
                }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0, 220))
                    .build()
                if (dispatchGesture(gesture, null, null)) "SwipeUp(${x.toInt()})" else "Swipe failed"
            }
            MacroActionType.HOME_THEN_GESTURE_TAP -> {
                val x = mapping.gestureX.coerceAtLeast(10f)
                val y = mapping.gestureY.coerceAtLeast(10f)
                val path = Path().apply { moveTo(x, y) }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
                    .build()
                if (dispatchGesture(gesture, null, null)) "Tap(${x.toInt()}, ${y.toInt()})" else "Tap failed"
            }
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        CommandBus.setAccessibilityActive(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        CommandBus.setAccessibilityActive(false)
        scope.cancel()
        super.onDestroy()
    }
}
