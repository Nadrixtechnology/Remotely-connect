package com.example.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

object AliasManager {

    /**
     * Dynamically toggles <activity-alias> entries via PackageManager so the launcher icon
     * and visible app label change at runtime without killing the running task.
     */
    fun switchAlias(context: Context, target: AppAlias) {
        val pm = context.packageManager
        val packageName = context.packageName
        AppAlias.entries.forEach { alias ->
            val state = if (alias == target) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            pm.setComponentEnabledSetting(
                ComponentName(packageName, alias.componentClass),
                state,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    /**
     * Reads the currently enabled <activity-alias> directly from PackageManager.
     */
    fun getCurrentlyEnabledAlias(context: Context): AppAlias {
        val pm = context.packageManager
        val packageName = context.packageName
        return AppAlias.entries.firstOrNull { alias ->
            val state = pm.getComponentEnabledSetting(ComponentName(packageName, alias.componentClass))
            when (state) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias == AppAlias.CALCULATOR
                else -> false
            }
        } ?: AppAlias.CALCULATOR
    }

    /**
     * Queries launchable installed apps using the scoped <queries> intent filter (no QUERY_ALL_PACKAGES).
     */
    fun queryLaunchableApps(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return pm.queryIntentActivities(intent, 0)
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm).toString().ifBlank { pkg }
                LaunchableApp(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }
}
