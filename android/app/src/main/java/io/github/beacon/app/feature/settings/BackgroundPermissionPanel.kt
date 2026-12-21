package io.github.beacon.app.feature.settings

import android.app.ActivityManager
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.beacon.app.R
import io.github.beacon.app.ui.components.*

@Composable
fun BackgroundPermissionPanel() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var restricted by remember { mutableStateOf<Boolean?>(null) }
    var exempt by remember { mutableStateOf<Boolean?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    fun refresh() {
        restricted =
            runCatching {
                context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted
            }
                .getOrNull()
        exempt =
            runCatching {
                context
                    .getSystemService(PowerManager::class.java)
                    ?.isIgnoringBatteryOptimizations(context.packageName)
            }
                .getOrNull()
    }
    fun openSettings(intent: Intent) {
        unavailable = false
        try {
            context.startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            unavailable = true
        } catch (_: SecurityException) {
            unavailable = true
        }
    }
    fun appDetails() =
        openSettings(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            )
        )
    DisposableEffect(owner, context) {
        refresh()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(BeaconUiMetrics.SettingsGroupGap),
    ) {
        SettingsGroup(if (restricted == true || exempt == false) "建议检查" else "后台权限") {
            SettingsRow(stringResource(R.string.background_system_restriction),
                stringResource(when (restricted) {
                    true -> R.string.background_restricted
                    false -> R.string.background_not_restricted
                    null -> R.string.background_unknown
                }), io.github.beacon.app.ui.icons.BeaconIcons.Diagnostics,
                iconTint = MaterialTheme.colorScheme.onSurface, external = true, onClick = { appDetails() })
            SettingsRow(stringResource(R.string.background_battery_optimization),
                stringResource(when (exempt) {
                    true -> R.string.background_exempt
                    false -> R.string.background_optimized
                    null -> R.string.background_unknown
                }), io.github.beacon.app.ui.icons.BeaconIcons.PowerSaving,
                iconTint = MaterialTheme.colorScheme.onSurface, external = true,
                onClick = { openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) })
        }
        SettingsGroup("需在系统中确认") {
            SettingsRow(stringResource(R.string.background_autostart_title),
                stringResource(R.string.settings_background_autostart_hint), io.github.beacon.app.ui.icons.BeaconIcons.BackgroundTasks,
                iconTint = MaterialTheme.colorScheme.onSurface, external = true, onClick = { appDetails() })
        }
        SettingsOperationFeedback(stringResource(R.string.settings_background_permissions_title),
            if (unavailable) stringResource(R.string.background_settings_unavailable) else "", failed = true)
    }
}
